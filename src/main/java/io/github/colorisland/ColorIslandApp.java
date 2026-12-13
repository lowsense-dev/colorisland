package io.github.colorisland;

import android.app.Application;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import io.github.libxposed.service.XposedService;
import io.github.libxposed.service.XposedServiceHelper;
import java.lang.ref.WeakReference;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class ColorIslandApp extends Application implements XposedServiceHelper.OnServiceListener {
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private volatile XposedService service;
    private volatile int status = R.string.framework_missing;
    private WeakReference<Runnable> statusListener = new WeakReference<>(null);
    private SharedPreferences prefs;
    private final Runnable syncTask = () -> worker.execute(this::syncNow);
    private final SharedPreferences.OnSharedPreferenceChangeListener prefsListener = (p, key) -> sync();

    @Override public void onCreate() {
        super.onCreate();
        prefs = getSharedPreferences(Settings.LOCAL_FILE, MODE_PRIVATE);
        prefs.registerOnSharedPreferenceChangeListener(prefsListener);
        XposedServiceHelper.registerListener(this);
    }

    SharedPreferences prefs() { return prefs; }
    int status() { return status; }

    void observe(Runnable listener) {
        statusListener = new WeakReference<>(listener);
    }

    void sync() {
        main.removeCallbacks(syncTask);
        main.postDelayed(syncTask, 50);
    }

    private void updateStatus(int value) {
        status = value;
        main.post(() -> {
            Runnable listener = statusListener.get();
            if (listener != null) listener.run();
        });
    }

    private void syncNow() {
        XposedService connected = service;
        if (connected == null) {
            updateStatus(R.string.framework_missing);
            return;
        }
        updateStatus(R.string.syncing);
        try {
            if (!Settings.read(prefs, true).writeRemote(connected.getRemotePreferences(Settings.REMOTE_GROUP))) {
                throw new IllegalStateException("Remote preferences commit failed");
            }
            if (service == connected) updateStatus(R.string.ready);
        } catch (RuntimeException e) {
            Log.e("ColorIsland", "Settings sync failed", e);
            if (service == connected) updateStatus(R.string.sync_error);
        }
    }

    @Override public void onServiceBind(XposedService connected) {
        service = connected;
        sync();
    }

    @Override public void onServiceDied(XposedService connected) {
        if (service == connected) {
            service = null;
            updateStatus(R.string.framework_missing);
        }
    }
}
