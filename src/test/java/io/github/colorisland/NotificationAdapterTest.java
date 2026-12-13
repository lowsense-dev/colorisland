package io.github.colorisland;

import static org.junit.Assert.*;
import android.app.Application;
import android.app.Notification;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.drawable.Icon;
import android.os.UserHandle;
import android.service.notification.StatusBarNotification;
import java.util.Set;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 36, application = Application.class)
public final class NotificationAdapterTest {
    private Context context;
    private SharedPreferences prefs;

    @Before public void setup() {
        context = RuntimeEnvironment.getApplication();
        prefs = context.getSharedPreferences("adapter-test", Context.MODE_PRIVATE);
        prefs.edit().clear().putStringSet(Settings.PACKAGES, Set.of("example.download"))
                .putBoolean(Settings.ENABLED, true).putInt(Settings.MODE, 1).commit();
    }

    @Test public void progressCardPreservesIdentityActionsAndOriginal() throws Exception {
        PendingIntent open = PendingIntent.getActivity(context, 1, new Intent("example.OPEN"), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent cancel = PendingIntent.getBroadcast(context, 2, new Intent("example.CANCEL"), PendingIntent.FLAG_IMMUTABLE);
        Notification original = builder().setContentTitle("Download").setContentText("Half done")
                .setShowWhen(false).setContentIntent(open).setProgress(100, 150, false)
                .addAction(new Notification.Action.Builder((Icon) null, "Cancel", cancel).build()).build();
        original.extras.putString(NotificationAdapter.OPTIONS, "{\"showHostMap\":[8,16,4],\"lockScreenShowHostMap\":[16]}");
        StatusBarNotification source = sbn(original);
        source.setOverrideGroupKey("downloads");
        NotificationAdapter.prepare(source, settings());
        assertTrue(NotificationAdapter.eligible(source, settings()));
        StatusBarNotification result = NotificationAdapter.adapt(context, source, settings());
        Notification card = result.getNotification();
        assertNotSame(original, card);
        assertEquals(source.getKey(), result.getKey());
        assertEquals(source.getGroupKey(), result.getGroupKey());
        assertEquals(source.getUser(), result.getUser());
        assertEquals(source.getPostTime(), result.getPostTime());
        assertEquals(open, card.contentIntent);
        assertEquals(cancel, card.actions[0].actionIntent);
        assertEquals("Download", card.extras.getCharSequence(Notification.EXTRA_TITLE));
        assertEquals("Half done", card.extras.getCharSequence(Notification.EXTRA_TEXT));
        assertFalse(card.extras.getBoolean(Notification.EXTRA_SHOW_WHEN));
        Notification.ProgressStyle style = (Notification.ProgressStyle) Notification.Builder.recoverBuilder(context, card).getStyle();
        assertEquals(100, style.getProgressMax());
        assertEquals(100, style.getProgress());
        assertEquals(R.drawable.ic_progress_dot, style.getProgressTrackerIcon().getResId());
        assertNotNull(style.getProgressTrackerIcon().loadDrawable(context));
        assertEquals(0, new JSONObject(card.extras.getString(NotificationAdapter.OPTIONS)).getJSONArray("lockScreenShowHostMap").length());
        assertEquals(150, original.extras.getInt(Notification.EXTRA_PROGRESS));
        assertNotEquals(Notification.ProgressStyle.class.getName(), original.extras.getString(Notification.EXTRA_TEMPLATE));
        assertEquals(1, new JSONObject(original.extras.getString(NotificationAdapter.OPTIONS)).getJSONArray("lockScreenShowHostMap").length());
    }

    @Test public void indeterminateAndNativeStylesRemainValid() throws Exception {
        Notification n = builder().setProgress(0, 0, true).build();
        Notification card = NotificationAdapter.adapt(context, sbn(n), settings()).getNotification();
        Notification.ProgressStyle style = (Notification.ProgressStyle) Notification.Builder.recoverBuilder(context, card).getStyle();
        assertTrue(style.isProgressIndeterminate());
        Notification nativeCard = builder().setStyle(new Notification.ProgressStyle()
                .addProgressSegment(new Notification.ProgressStyle.Segment(200)).setProgress(70)).build();
        Notification unchanged = NotificationAdapter.adapt(context, sbn(nativeCard), settings()).getNotification();
        Notification.ProgressStyle preserved = (Notification.ProgressStyle) Notification.Builder.recoverBuilder(context, unchanged).getStyle();
        assertEquals(70, preserved.getProgress());
        assertEquals(200, preserved.getProgressMax());
    }

    @Test public void disablingCleansOnlyOurMarkerAndKeepsNativeCards() {
        StatusBarNotification source = sbn(builder().setProgress(100, 20, false).build());
        NotificationAdapter.prepare(source, settings());
        assertEquals(NotificationAdapter.WAKE_CONFIG, source.getNotification().extras.getString(NotificationAdapter.APP_CONFIG));
        prefs.edit().putBoolean(Settings.ENABLED, false).commit();
        NotificationAdapter.prepare(source, settings());
        assertFalse(source.getNotification().extras.containsKey(NotificationAdapter.APP_CONFIG));
        prefs.edit().putBoolean(Settings.ENABLED, true).commit();
        source.getNotification().extras.putString(NotificationAdapter.APP_CONFIG, "{\"vendor\":true}");
        NotificationAdapter.prepare(source, settings());
        assertFalse(NotificationAdapter.eligible(source, settings()));
        assertEquals("{\"vendor\":true}", source.getNotification().extras.getString(NotificationAdapter.APP_CONFIG));
        StatusBarNotification summary = sbn(builder().setGroup("group").setGroupSummary(true).setProgress(100, 20, false).build());
        assertFalse(NotificationAdapter.eligible(summary, settings()));
        StatusBarNotification call = sbn(builder().setCategory(Notification.CATEGORY_CALL).setProgress(100, 20, false).build());
        assertFalse(NotificationAdapter.eligible(call, settings()));
    }

    @Test public void lockscreenAndConversionPreferencesApplyToCopy() throws Exception {
        prefs.edit().putBoolean(Settings.LOCKSCREEN, true).putBoolean(Settings.PROGRESS, false).commit();
        Notification n = builder().setProgress(100, 50, false).build();
        n.extras.putString(NotificationAdapter.OPTIONS, "{\"lockScreenShowHostMap\":[16]}");
        Notification card = NotificationAdapter.adapt(context, sbn(n), settings()).getNotification();
        assertNotEquals(Notification.ProgressStyle.class.getName(), card.extras.getString(Notification.EXTRA_TEMPLATE));
        assertEquals(1, new JSONObject(card.extras.getString(NotificationAdapter.OPTIONS)).getJSONArray("lockScreenShowHostMap").length());
    }

    @Test public void appRulesFilterChannelsAndWordsAndOverrideGlobalMode() throws Exception {
        StatusBarNotification source = sbn(builder().setContentTitle("Private backup").setContentText("Uploading").setOngoing(false).build());
        prefs.edit().putString(Settings.RULES, "{\"example.download\":{\"mode\":2}}")
                .putInt(Settings.DURATION, 120).commit();
        source = new StatusBarNotification("example.download", "example.download", 12, "task", 10123, 321, 0,
                source.getNotification(), UserHandle.getUserHandleForUid(10123), System.currentTimeMillis());
        assertTrue(NotificationAdapter.eligible(source, settings()));
        prefs.edit().putString(Settings.RULES, "{\"example.download\":{\"mode\":2,\"channels\":\"other\\ndownloads\"}}").commit();
        assertFalse(NotificationAdapter.eligible(source, settings()));
        prefs.edit().putString(Settings.RULES, "{\"example.download\":{\"mode\":2,\"keywords\":\"PRIVATE\"}}").commit();
        assertFalse(NotificationAdapter.eligible(source, settings()));
        prefs.edit().putString(Settings.RULES, "{\"example.download\":{\"mode\":2}}")
                .putString(Settings.KEYWORDS, "unrelated\nuploading").commit();
        assertFalse(NotificationAdapter.eligible(source, settings()));
        assertFalse(NotificationAdapter.quiet(12 * 60, 22 * 60, 7 * 60));
        assertTrue(NotificationAdapter.quiet(23 * 60, 22 * 60, 7 * 60));
        assertTrue(NotificationAdapter.quiet(6 * 60, 22 * 60, 7 * 60));
        assertFalse(NotificationAdapter.quiet(7 * 60, 22 * 60, 7 * 60));
    }

    @Test public void templatesActionsColorAndSurfaceOptionsModifyOnlyTheCard() throws Exception {
        prefs.edit().putString(Settings.RULES, "{\"example.download\":{\"title\":\"{title} — {progress}\",\"text\":\"From {app}: {text}\",\"actions\":false,\"color\":-15115825}}")
                .putInt(Settings.SURFACES, 1).commit();
        PendingIntent cancel = PendingIntent.getBroadcast(context, 2, new Intent("example.CANCEL"), PendingIntent.FLAG_IMMUTABLE);
        Notification original = builder().setContentTitle("Backup").setContentText("Uploading").setProgress(100, 50, false)
                .addAction(new Notification.Action.Builder((Icon) null, "Cancel", cancel).build()).build();
        Notification card = NotificationAdapter.adapt(context, sbn(original), settings()).getNotification();
        assertEquals("Backup — 50%", card.extras.getCharSequence(Notification.EXTRA_TITLE));
        assertEquals("From example.download: Uploading", card.extras.getCharSequence(Notification.EXTRA_TEXT));
        assertNull(card.actions);
        assertEquals(-15115825, card.color);
        assertTrue(card.extras.getBoolean(Notification.EXTRA_COLORIZED));
        assertEquals("[8]", new JSONObject(card.extras.getString(NotificationAdapter.OPTIONS)).getJSONArray("showHostMap").toString());
        prefs.edit().putInt(Settings.SURFACES, 2).commit();
        Notification capsuleAndCard = NotificationAdapter.adapt(context, sbn(original), settings()).getNotification();
        assertEquals("[8,16]", new JSONObject(capsuleAndCard.extras.getString(NotificationAdapter.OPTIONS)).getJSONArray("showHostMap").toString());
        assertEquals("Backup", original.extras.getCharSequence(Notification.EXTRA_TITLE));
        assertEquals(cancel, original.actions[0].actionIntent);
        prefs.edit().putInt(Settings.TEMPLATE, 2).commit();
        Notification compact = NotificationAdapter.adapt(context, sbn(original), settings()).getNotification();
        assertEquals("", compact.extras.getCharSequence(Notification.EXTRA_TEXT));
        assertNull(compact.extras.getString(Notification.EXTRA_TEMPLATE));
    }

    private Settings settings() { return Settings.read(prefs, false); }
    private Notification.Builder builder() {
        return new Notification.Builder(context, "downloads").setSmallIcon(android.R.drawable.stat_sys_download).setOngoing(true);
    }
    private StatusBarNotification sbn(Notification notification) {
        return new StatusBarNotification("example.download", "example.download", 12, "task", 10123, 321, 0,
                notification, UserHandle.getUserHandleForUid(10123), 1000);
    }
}
