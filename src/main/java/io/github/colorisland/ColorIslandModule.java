package io.github.colorisland;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.service.notification.StatusBarNotification;
import android.util.Log;
import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;
import java.lang.ref.WeakReference;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import java.util.Map;

public final class ColorIslandModule extends XposedModule {
    private static final String REPOSITORY = "com.oplus.systemui.statusbar.notification.livealert.data.repository.OplusLiveAlertNotificationsRepository";
    private static final String PLUGIN_FILTER = "com.oplus.systemui.statusbar.notification.livealert.data.repository.OplusLiveAlertFilterByPlugin";
    private static final String ENTRY = "com.android.systemui.statusbar.notification.collection.NotificationEntry";
    private static final String MODEL = "com.oplus.systemui.statusbar.notification.livealert.data.model.SbnModel";
    private WeakReference<Object> repository = new WeakReference<>(null);
    private SharedPreferences preferences;
    private volatile Settings settings;
    private Handler main;
    private Method getSbn;
    private Method reInit;
    private Field contextField;
    private VisualHooks visuals;
    private EventHooks events;
    private final Map<String, Long> deadlines = new HashMap<>();
    private final Runnable expiryTask = this::expire;
    private final Runnable refreshTask = () -> { refresh(); scheduleExpiry(); };
    private final SharedPreferences.OnSharedPreferenceChangeListener listener = (prefs, key) -> {
        try {
            settings = Settings.read(prefs, false);
            main.removeCallbacks(refreshTask);
            main.postDelayed(refreshTask, 100);
        } catch (RuntimeException e) {
            report("Could not read settings", e);
        }
    };

    @Override public void onPackageLoaded(PackageLoadedParam param) {
        if (!"com.android.systemui".equals(param.getPackageName())) return;
        List<XposedInterface.HookHandle> installed = new ArrayList<>();
        try {
            ClassLoader loader = param.getDefaultClassLoader();
            Class<?> repoClass = Class.forName(REPOSITORY, false, loader);
            Class<?> entryClass = Class.forName(ENTRY, false, loader);
            Class<?> filterClass = Class.forName(PLUGIN_FILTER, false, loader);
            Class<?> modelClass = Class.forName(MODEL, false, loader);
            getSbn = entryClass.getMethod("getSbn");
            reInit = repoClass.getMethod("reInitLiveAlert");
            contextField = repoClass.getDeclaredField("context");
            contextField.setAccessible(true);
            Constructor<?> modelConstructor = modelClass.getConstructor(StatusBarNotification.class, int.class);
            Method modelSbn = modelClass.getMethod("getSbn");
            Method modelFlag = modelClass.getMethod("getEntryFlag");
            Method filterNotification = repoClass.getMethod("filterNotificationEntry", entryClass, String.class);
            Method filterEntry = filterClass.getMethod("filterEntry", entryClass);
            Method entryToLiveAlert = repoClass.getMethod("entryToLiveAlert", entryClass, int.class, int.class, boolean.class);
            main = new Handler(Looper.getMainLooper());
            preferences = getRemotePreferences(Settings.REMOTE_GROUP);
            settings = Settings.read(preferences, false);
            visuals = new VisualHooks(this, () -> settings);
            events = new EventHooks(this, () -> settings);
            events.installToast(loader);
            installPluginListener(loader);

            for (Constructor<?> constructor : repoClass.getDeclaredConstructors()) {
                installed.add(hook(constructor).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                    Object result = chain.proceed();
                    repository = new WeakReference<>(chain.getThisObject());
                    main.post(this::scheduleExpiry);
                    try { events.register((Context) contextField.get(chain.getThisObject())); }
                    catch (ReflectiveOperationException | RuntimeException e) { report("Could not register device events", e); }
                    return result;
                }));
            }
            installed.add(hook(filterNotification)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                        try {
                            StatusBarNotification sbn = (StatusBarNotification) getSbn.invoke(chain.getArg(0));
                            NotificationAdapter.prepare(sbn, settings);
                        } catch (ReflectiveOperationException | RuntimeException e) {
                            report("Could not prepare notification", e);
                        }
                        return chain.proceed();
                    }));
            installed.add(hook(filterEntry)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                        boolean allowed = false;
                        try {
                            StatusBarNotification sbn = (StatusBarNotification) getSbn.invoke(chain.getArg(0));
                            Settings snapshot = settings;
                            NotificationAdapter.prepare(sbn, snapshot);
                            allowed = NotificationAdapter.eligible(sbn, snapshot);
                            if (allowed && !sbn.isOngoing()
                                    && !sbn.getNotification().extras.getBoolean(android.app.Notification.EXTRA_PROGRESS_INDETERMINATE)
                                    && sbn.getNotification().extras.getInt(android.app.Notification.EXTRA_PROGRESS_MAX) <= 0) {
                                long deadline = sbn.getPostTime() + snapshot.duration * 1000L;
                                main.post(() -> {
                                    if (deadlines.size() > 500) deadlines.clear();
                                    deadlines.put(sbn.getKey(), deadline);
                                    scheduleExpiry();
                                });
                            }
                        } catch (ReflectiveOperationException | RuntimeException e) {
                            report("Could not evaluate notification", e);
                        }
                        Object result = chain.proceed();
                        return allowed ? 7 : result;
                    }));
            installed.add(hook(entryToLiveAlert)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                        Object result = chain.proceed();
                        try {
                            StatusBarNotification sbn = (StatusBarNotification) modelSbn.invoke(result);
                            Settings snapshot = settings;
                            if (NotificationAdapter.eligible(sbn, snapshot)) {
                                Context context = (Context) contextField.get(chain.getThisObject());
                                StatusBarNotification adapted = NotificationAdapter.adapt(context, sbn, snapshot);
                                return modelConstructor.newInstance(adapted, modelFlag.invoke(result));
                            }
                        } catch (Exception e) {
                            report("Could not build Fluid Cloud card", e);
                        }
                        return result;
                    }));
            preferences.registerOnSharedPreferenceChangeListener(listener);
            log(Log.INFO, "ColorIsland", "ColorOS Fluid Cloud hooks installed (API 102)");
        } catch (ReflectiveOperationException | RuntimeException e) {
            for (XposedInterface.HookHandle handle : installed) handle.unhook();
            report("Unsupported ColorOS SystemUI; native notification handling retained", e);
        }
    }

    private void refresh() {
        if (visuals != null) visuals.refresh();
        Object target = repository.get();
        if (target == null) return;
        try {
            reInit.invoke(target);
        } catch (ReflectiveOperationException | RuntimeException e) {
            report("Could not refresh Fluid Cloud", e);
        }
    }

    private void installPluginListener(ClassLoader loader) {
        try {
            Class<?> manager = Class.forName("com.oplus.systemui.statusbar.seeding.SeedlingPluginManager", false, loader);
            for (Method method : manager.getDeclaredMethods()) {
                if (!method.getName().equals("onPluginConnected") || method.getParameterCount() != 2) continue;
                hook(method).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                    try {
                        Context plugin = (Context) chain.getArg(1);
                        visuals.install(plugin.getClassLoader());
                    } catch (RuntimeException e) { report("Could not load appearance hooks", e); }
                    return chain.proceed();
                });
            }
        } catch (ReflectiveOperationException | RuntimeException e) { report("Plugin appearance hooks unavailable", e); }
    }

    private void scheduleExpiry() {
        long now = System.currentTimeMillis();
        deadlines.values().removeIf(deadline -> deadline <= now);
        main.removeCallbacks(expiryTask);
        long next = deadlines.values().stream().mapToLong(Long::longValue).min().orElse(Long.MAX_VALUE);
        // Quiet hours must also re-evaluate existing ongoing notifications at the boundary.
        if (settings.quiet) {
            java.time.ZonedDateTime time = java.time.ZonedDateTime.now();
            for (int minute : new int[]{settings.quietStart, settings.quietEnd}) {
                java.time.ZonedDateTime boundary = time.withHour(minute / 60).withMinute(minute % 60).withSecond(0).withNano(0);
                if (!boundary.isAfter(time)) boundary = boundary.plusDays(1);
                next = Math.min(next, boundary.toInstant().toEpochMilli());
            }
        }
        if (next != Long.MAX_VALUE) main.postDelayed(expiryTask, Math.max(1, next - now + 1));
    }

    private void expire() { refresh(); scheduleExpiry(); }

    private void report(String message, Throwable error) {
        log(Log.ERROR, "ColorIsland", message, error);
    }
}
