package io.github.colorisland;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

public final class DemoReceiver extends BroadcastReceiver {
    private static final String CHANNEL = "colorisland-test";
    private static final int ID = 17001;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static Runnable update;
    private static boolean paused;

    static void start(Context context) {
        Context app = context.getApplicationContext();
        stop(app);
        NotificationManager manager = app.getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(CHANNEL,
                app.getString(R.string.demo_channel), NotificationManager.IMPORTANCE_DEFAULT));
        PendingIntent open = PendingIntent.getActivity(app, ID, new Intent(app, MainActivity.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        PendingIntent cancel = PendingIntent.getBroadcast(app, ID, new Intent(app, DemoReceiver.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        PendingIntent pause = PendingIntent.getBroadcast(app, ID + 1,
                new Intent(app, DemoReceiver.class).setAction("pause"),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        paused = false;
        update = new Runnable() {
            private int step;
            @Override public void run() {
                if (step > 20) { stop(app); return; }
                int progress = step * 5;
                if (!paused) step++;
                Notification notification = new Notification.Builder(app, CHANNEL)
                        .setSmallIcon(R.drawable.ic_download).setContentTitle(app.getString(R.string.demo_title))
                        .setContentText(paused ? app.getString(R.string.paused) : app.getString(R.string.demo_text, progress))
                        .setContentIntent(open).setProgress(100, progress, false).setOngoing(true)
                        .setOnlyAlertOnce(true).setShowWhen(false).setTimeoutAfter(25000)
                        .addAction(new Notification.Action.Builder(null, app.getString(paused ? R.string.resume : R.string.pause), pause).build())
                        .addAction(new Notification.Action.Builder(null, app.getString(R.string.cancel), cancel).build())
                        .build();
                try {
                    manager.notify(ID, notification);
                    MAIN.postDelayed(this, 1000);
                } catch (SecurityException e) {
                    Log.e("ColorIsland", "Test notification permission denied", e);
                    stop(app);
                }
            }
        };
        MAIN.postDelayed(update, 1000);
    }

    private static void stop(Context context) {
        if (update != null) MAIN.removeCallbacks(update);
        update = null;
        paused = false;
        context.getSystemService(NotificationManager.class).cancel(ID);
    }

    static void message(Context context) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(CHANNEL, context.getString(R.string.demo_channel), NotificationManager.IMPORTANCE_DEFAULT));
        PendingIntent open = PendingIntent.getActivity(context, ID, new Intent(context, MainActivity.class), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        manager.notify(ID + 1, new Notification.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_island)
                .setContentTitle(context.getString(R.string.message_title)).setContentText(context.getString(R.string.message_text))
                .setContentIntent(open).setShowWhen(false).setOngoing(true).setTimeoutAfter(15000).build());
    }

    @Override public void onReceive(Context context, Intent intent) {
        if ("pause".equals(intent.getAction()) && update != null) paused = !paused;
        else stop(context);
    }
}
