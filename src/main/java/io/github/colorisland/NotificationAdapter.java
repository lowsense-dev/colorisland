package io.github.colorisland;

import android.app.Notification;
import android.content.Context;
import android.graphics.drawable.Icon;
import android.os.Bundle;
import android.service.notification.StatusBarNotification;
import java.time.LocalTime;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

final class NotificationAdapter {
    static final String APP_CONFIG = "oplusLiveAlertAppConfig";
    static final String OPTIONS = "oplusLiveAlertOptions";
    static final String WAKE_CONFIG = "{\"colorIsland\":1}";

    static boolean eligible(StatusBarNotification sbn, Settings settings) {
        Notification n = sbn.getNotification();
        Bundle extras = n.extras;
        if (extras == null || n.getSmallIcon() == null) return false;
        if (extras.containsKey("oplus.livealert.card") || extras.containsKey("oplus.mediaData")) return false;
        String nativeConfig = extras.getString(APP_CONFIG);
        if (nativeConfig != null && !WAKE_CONFIG.equals(nativeConfig)) return false;
        if (Notification.CATEGORY_CALL.equals(n.category) || extras.containsKey(Notification.EXTRA_MEDIA_SESSION)) return false;
        boolean hasProgress = extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE)
                || extras.getInt(Notification.EXTRA_PROGRESS_MAX) > 0;
        JSONObject rule = settings.rule(sbn.getPackageName());
        if (containsLine(rule.optString("channels"), n.getChannelId(), true)) return false;
        String content = String.valueOf(extras.getCharSequence(Notification.EXTRA_TITLE, ""))
                + "\n" + extras.getCharSequence(Notification.EXTRA_TEXT, "");
        if (containsLine(settings.keywords, content, false)
                || containsLine(rule.optString("keywords"), content, false)) return false;
        LocalTime now = LocalTime.now();
        if (settings.quiet && quiet(now.getHour() * 60 + now.getMinute(), settings.quietStart, settings.quietEnd)) return false;
        if (!sbn.isOngoing() && !hasProgress
                && System.currentTimeMillis() - sbn.getPostTime() > settings.duration * 1000L) return false;
        if (Settings.DEMO_PACKAGE.equals(sbn.getPackageName()) && extras.containsKey(EventReceiver.EVENT)) {
            String kind = extras.getString(EventReceiver.EVENT, "");
            return settings.enabled && switch (kind) {
                case "toast" -> settings.toasts;
                case "charging" -> settings.charging;
                case "bluetooth" -> settings.bluetooth;
                default -> false;
            };
        }
        return settings.allows(sbn.getPackageName(), sbn.isOngoing(), hasProgress,
                (n.flags & Notification.FLAG_GROUP_SUMMARY) != 0);
    }

    static void prepare(StatusBarNotification sbn, Settings settings) {
        Bundle extras = sbn.getNotification().extras;
        if (extras == null) return;
        if (eligible(sbn, settings)) {
            if (!extras.containsKey(APP_CONFIG)) extras.putString(APP_CONFIG, WAKE_CONFIG);
        } else if (WAKE_CONFIG.equals(extras.getString(APP_CONFIG))) {
            extras.remove(APP_CONFIG);
        }
    }

    static StatusBarNotification adapt(Context context, StatusBarNotification source, Settings settings)
            throws JSONException {
        StatusBarNotification result = source.clone();
        Notification copy = result.getNotification();
        Bundle extras = copy.extras;
        JSONObject rule = settings.rule(source.getPackageName());
        int template = rule.optInt("template", -1);
        if (template < 0) template = settings.template;
        if (settings.progress && template == 0 && !Notification.ProgressStyle.class.getName().equals(extras.getString(Notification.EXTRA_TEMPLATE))) {
            int max = extras.getInt(Notification.EXTRA_PROGRESS_MAX);
            boolean indeterminate = extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE);
            if (max > 0 || indeterminate) {
                Notification.ProgressStyle style = new Notification.ProgressStyle()
                        .setStyledByProgress(false).setProgressIndeterminate(indeterminate);
                if (max > 0) {
                    Notification.ProgressStyle.Segment segment = new Notification.ProgressStyle.Segment(max);
                    int color = rule.optInt("color", settings.color);
                    if (color != 0) segment.setColor(color);
                    style.addProgressSegment(segment)
                            .setProgressTrackerIcon(Icon.createWithResource(Settings.DEMO_PACKAGE, R.drawable.ic_progress_dot))
                            .setProgress(Policy.progress(extras.getInt(Notification.EXTRA_PROGRESS), max));
                }
                Bundle styleExtras = new Notification.Builder(context).setStyle(style).build().extras;
                styleExtras.keySet().removeIf(key -> !key.equals(Notification.EXTRA_TEMPLATE)
                        && !key.startsWith("android.progress") && !key.equals("android.styledByProgress"));
                extras.putAll(styleExtras);
            }
        }
        if (template != 0) extras.remove(Notification.EXTRA_TEMPLATE);
        String title = extras.getCharSequence(Notification.EXTRA_TITLE, "").toString();
        String text = extras.getCharSequence(Notification.EXTRA_TEXT, "").toString();
        int max = extras.getInt(Notification.EXTRA_PROGRESS_MAX);
        String percentage = max > 0 ? Policy.progress(extras.getInt(Notification.EXTRA_PROGRESS), max) * 100L / max + "%" : "";
        String titleFormat = rule.optString("title");
        String textFormat = rule.optString("text");
        if (!titleFormat.isEmpty()) extras.putCharSequence(Notification.EXTRA_TITLE,
                format(titleFormat, title, text, source.getPackageName(), percentage));
        if (!textFormat.isEmpty()) extras.putCharSequence(Notification.EXTRA_TEXT,
                format(textFormat, title, text, source.getPackageName(), percentage));
        else if (settings.percent && !percentage.isEmpty()) extras.putCharSequence(Notification.EXTRA_TEXT, text + " · " + percentage);
        if (template == 2) extras.putCharSequence(Notification.EXTRA_TEXT, "");
        if (!rule.optBoolean("actions", settings.actions)) copy.actions = null;
        int color = rule.optInt("color", settings.color);
        if (color != 0) {
            copy.color = color;
            extras.putBoolean(Notification.EXTRA_COLORIZED, true);
        }
        JSONObject options = new JSONObject(extras.getString(OPTIONS, "{}"));
        if (!rule.optBoolean("lockscreen", settings.lockscreen)) options.put("lockScreenShowHostMap", new JSONArray());
        if (settings.surfaces == 1) options.put("showHostMap", new JSONArray().put(8));
        else if (settings.surfaces == 2) options.put("showHostMap", new JSONArray().put(8).put(16));
        extras.putString(OPTIONS, options.toString());
        return result;
    }

    static boolean quiet(int minute, int start, int end) {
        return start < end ? minute >= start && minute < end : start > end && (minute >= start || minute < end);
    }

    static boolean containsLine(String lines, String text, boolean exact) {
        if (lines == null || lines.isBlank() || text == null) return false;
        String candidate = text.toLowerCase(Locale.ROOT);
        for (String line : lines.split("\\n")) {
            String word = line.trim().toLowerCase(Locale.ROOT);
            if (!word.isEmpty() && (exact ? candidate.equals(word) : candidate.contains(word))) return true;
        }
        return false;
    }

    private static String format(String pattern, String title, String text, String pkg, String percent) {
        return pattern.replace("{title}", title).replace("{text}", text)
                .replace("{app}", pkg).replace("{progress}", percent);
    }
}
