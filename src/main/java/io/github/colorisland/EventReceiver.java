package io.github.colorisland;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.util.Log;

public final class EventReceiver extends BroadcastReceiver {
    static final String EVENT = "io.github.colorisland.event";
    private static final String CHANNEL = "colorisland-events";

    @Override public void onReceive(Context context, Intent intent) {
        if (!EVENT.equals(intent.getAction())) return;
        String kind = intent.getStringExtra("kind");
        Settings settings = Settings.read(context.getSharedPreferences(Settings.LOCAL_FILE, Context.MODE_PRIVATE), true);
        if (!settings.enabled) return;
        String title;
        String text = intent.getStringExtra("text");
        switch (kind == null ? "" : kind) {
            case "toast" -> {
                String pkg = intent.getStringExtra("package");
                if (!settings.toasts || pkg == null || !settings.packages.contains(pkg)) return;
                try { title = context.getPackageManager().getApplicationLabel(context.getPackageManager()
                        .getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0))).toString(); }
                catch (PackageManager.NameNotFoundException e) { return; }
            }
            case "charging" -> {
                if (!settings.charging) return;
                title = context.getString(R.string.event_charging);
            }
            case "bluetooth" -> {
                if (!settings.bluetooth) return;
                title = context.getString(R.string.event_bluetooth);
            }
            default -> { return; }
        }
        if (text == null || text.isBlank()) return;
        post(context, kind, title, text.substring(0, Math.min(text.length(), 500)), settings.duration * 1000L);
    }

    static void post(Context context, String kind, String title, String text, long duration) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(CHANNEL,
                context.getString(R.string.event_channel), NotificationManager.IMPORTANCE_DEFAULT));
        Bundle extras = new Bundle();
        extras.putString(EVENT, kind);
        PendingIntent open = PendingIntent.getActivity(context, 17002, new Intent(context, MainActivity.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification notification = new Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_island).setContentTitle(title).setContentText(text)
                .setContentIntent(open).setShowWhen(false).setOnlyAlertOnce(true)
                .setTimeoutAfter(Math.max(5000, Math.min(120000, duration))).addExtras(extras).build();
        try { manager.notify(17002, notification); }
        catch (SecurityException e) { Log.w("ColorIsland", "Event notification permission denied", e); }
    }
}
