package io.github.colorisland;

import android.Manifest;
import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.os.BatteryManager;
import android.util.Log;
import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.function.Supplier;

final class EventHooks {
    private final XposedModule module;
    private final Supplier<Settings> settings;
    private boolean registered;
    private Boolean plugged;
    private long lastToast;

    EventHooks(XposedModule module, Supplier<Settings> settings) { this.module = module; this.settings = settings; }

    void installToast(ClassLoader loader) {
        try {
            Class<?> toast = Class.forName("com.android.systemui.toast.ToastUI", false, loader);
            Field context = toast.getField("mContext");
            for (Method method : toast.getDeclaredMethods()) {
                if (!method.getName().equals("showToast") || method.getParameterCount() != 8) continue;
                module.hook(method).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                    Object result = chain.proceed();
                    try {
                        Settings snapshot = settings.get();
                        String pkg = (String) chain.getArg(1);
                        CharSequence text = (CharSequence) chain.getArg(3);
                        long now = android.os.SystemClock.elapsedRealtime();
                        if (snapshot.enabled && snapshot.toasts && snapshot.packages.contains(pkg)
                                && !Settings.DEMO_PACKAGE.equals(pkg) && text != null && now - lastToast > 1000) {
                            lastToast = now;
                            send((Context) context.get(chain.getThisObject()), "toast", pkg, text.toString());
                        }
                    } catch (ReflectiveOperationException | RuntimeException e) { report("Toast event unavailable", e); }
                    return result;
                });
            }
        } catch (ReflectiveOperationException | RuntimeException e) { report("Toast hook unavailable", e); }
    }

    void register(Context context) {
        if (registered) return;
        IntentFilter filter = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
        filter.addAction(BluetoothDevice.ACTION_ACL_CONNECTED);
        filter.addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED);
        try {
            context.getApplicationContext().registerReceiver(new BroadcastReceiver() {
                // Runs in SystemUI, whose Bluetooth permission is checked before reading the name.
                @android.annotation.SuppressLint("MissingPermission")
                @Override public void onReceive(Context host, Intent intent) {
                    try {
                        Settings snapshot = settings.get();
                        if (Intent.ACTION_BATTERY_CHANGED.equals(intent.getAction())) {
                            boolean current = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
                            boolean changed = plugged != null && current != plugged;
                            plugged = current;
                            if (changed && current && snapshot.enabled && snapshot.charging) {
                                int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, 0);
                                int scale = Math.max(1, intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100));
                                send(host, "charging", "", level * 100 / scale + "%");
                            }
                        } else if (snapshot.enabled && snapshot.bluetooth) {
                            BluetoothDevice device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice.class);
                            String name = "Bluetooth";
                            if (device != null && host.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                                    == PackageManager.PERMISSION_GRANTED) {
                                try { name = device.getName(); }
                                catch (SecurityException e) { report("Bluetooth device name unavailable", e); }
                            }
                            boolean connected = BluetoothDevice.ACTION_ACL_CONNECTED.equals(intent.getAction());
                            boolean ru = host.getResources().getConfiguration().getLocales().get(0).getLanguage().equals("ru");
                            send(host, "bluetooth", "", (name == null ? "Bluetooth" : name) + " · "
                                    + (ru ? (connected ? "Подключено" : "Отключено") : (connected ? "Connected" : "Disconnected")));
                        }
                    } catch (RuntimeException e) { report("Could not forward device event", e); }
                }
            }, filter, Context.RECEIVER_EXPORTED);
            registered = true;
        } catch (RuntimeException e) { report("Device events unavailable", e); }
    }

    private void send(Context context, String kind, String pkg, String text) {
        context.sendBroadcast(new Intent(EventReceiver.EVENT)
                .setComponent(new ComponentName(Settings.DEMO_PACKAGE, Settings.DEMO_PACKAGE + ".EventReceiver"))
                .putExtra("kind", kind).putExtra("package", pkg)
                .putExtra("text", text.substring(0, Math.min(text.length(), 500))));
    }

    private void report(String message, Throwable error) { module.log(Log.WARN, "ColorIsland", message, error); }
}
