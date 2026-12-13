package io.github.colorisland;

import android.graphics.ColorFilter;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.util.Log;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Supplier;

final class VisualHooks {
    private static final String ROOT = "com.oplus.systemui.plugins.seedling.";
    private final XposedModule module;
    private final Supplier<Settings> settings;
    private final Set<ClassLoader> loaders = Collections.newSetFromMap(new WeakHashMap<>());
    private final WeakHashMap<View, ColorFilter> capsuleFilters = new WeakHashMap<>();
    private final WeakHashMap<TextView, Float> textSizes = new WeakHashMap<>();
    private final Set<View> backgrounds = Collections.newSetFromMap(new WeakHashMap<>());

    VisualHooks(XposedModule module, Supplier<Settings> settings) {
        this.module = module;
        this.settings = settings;
    }

    synchronized void install(ClassLoader loader) {
        if (loaders.contains(loader)) return;
        loaders.add(loader);
        installCapsule(loader);
        installCard(loader);
        installBlur(loader);
    }

    private void installCapsule(ClassLoader loader) {
        try {
            Class<?> capsule = Class.forName(ROOT + "capsule.ui.view.CapsuleView", false, loader);
            after(capsule.getDeclaredMethod("onAttachedToWindow"), view -> {
                if (!capsuleFilters.containsKey(view)) capsuleFilters.put(view,
                        view.getBackground() == null ? null : view.getBackground().getColorFilter());
                tint(view);
                scale(view);
            });
            after(capsule.getDeclaredMethod("onMeasure", int.class, int.class), view -> { tint(view); scale(view); });
        } catch (ReflectiveOperationException | RuntimeException e) { report("Capsule appearance unavailable", e); }
    }

    private void installCard(ClassLoader loader) {
        try {
            Class<?> card = Class.forName(ROOT + "card.ui.view.CardView", false, loader);
            after(card.getDeclaredMethod("onAttachedToWindow"), this::scale);
            for (Method method : card.getDeclaredMethods()) {
                if (method.getName().equals("h") && method.getParameterCount() == 1) after(method, this::scale);
            }
        } catch (ReflectiveOperationException | RuntimeException e) { report("Card typography unavailable", e); }
    }

    private void installBlur(ClassLoader loader) {
        try {
            Class<?> background = Class.forName(ROOT + "card.ui.view.CardBackgroundView", false, loader);
            Method follow = background.getDeclaredMethod("setBlurRadiusFollowAlpha", float.class);
            module.hook(follow).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                Object result = chain.proceed();
                try {
                    View view = (View) chain.getThisObject();
                    backgrounds.add(view);
                    Settings snapshot = settings.get();
                    if (snapshot.enabled && snapshot.blur >= 0) setBlur(view, snapshot.blur, (float) chain.getArg(0));
                } catch (ReflectiveOperationException | RuntimeException e) { report("Could not apply blur", e); }
                return result;
            });
        } catch (ReflectiveOperationException | RuntimeException e) { report("Native blur unavailable", e); }
    }

    private void after(Method method, java.util.function.Consumer<View> change) {
        module.hook(method).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
            Object result = chain.proceed();
            try { change.accept((View) chain.getThisObject()); }
            catch (RuntimeException e) { report("Could not apply appearance", e); }
            return result;
        });
    }

    void refresh() {
        for (View view : capsuleFilters.keySet().toArray(View[]::new)) tint(view);
        for (TextView text : textSizes.keySet().toArray(TextView[]::new)) resize(text);
        for (View view : backgrounds.toArray(View[]::new)) {
            try { view.getClass().getMethod("setBlurRadiusFollowAlpha", float.class).invoke(view, view.getAlpha()); }
            catch (ReflectiveOperationException | RuntimeException e) { report("Could not refresh blur", e); }
        }
    }

    private void tint(View view) {
        if (view.getBackground() == null || !capsuleFilters.containsKey(view)) return;
        Settings snapshot = settings.get();
        ColorFilter filter = snapshot.enabled && snapshot.capsuleColor != 0
                ? new PorterDuffColorFilter(snapshot.capsuleColor, PorterDuff.Mode.SRC_IN) : capsuleFilters.get(view);
        view.getBackground().setColorFilter(filter);
        view.invalidate();
    }

    private void scale(View view) {
        if (view instanceof TextView text) {
            textSizes.putIfAbsent(text, text.getTextSize());
            resize(text);
        } else if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) scale(group.getChildAt(i));
        }
    }

    private void resize(TextView text) {
        Settings snapshot = settings.get();
        float target = textSizes.get(text) * (snapshot.enabled ? snapshot.textScale / 100f : 1f);
        if (Math.abs(text.getTextSize() - target) > .1f) text.setTextSize(TypedValue.COMPLEX_UNIT_PX, target);
    }

    private void setBlur(View view, int radius, float alpha) throws ReflectiveOperationException {
        for (Field field : view.getClass().getDeclaredFields()) {
            if (!field.getType().getName().equals("com.oplus.view.ViewRootManager")) continue;
            field.setAccessible(true);
            Object manager = field.get(view);
            if (manager != null) manager.getClass().getMethod("setBlurRadius", int.class)
                    .invoke(manager, Math.round(radius * Math.max(0f, Math.min(1f, alpha))));
        }
    }

    private void report(String message, Throwable error) { module.log(Log.WARN, "ColorIsland", message, error); }
}
