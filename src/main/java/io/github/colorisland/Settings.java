package io.github.colorisland;

import android.content.SharedPreferences;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.json.JSONException;
import org.json.JSONObject;

final class Settings {
    static final String LOCAL_FILE = "FlutterSharedPreferences";
    static final String PREFIX = "flutter.";
    static final String REMOTE_GROUP = "colorisland";
    static final String ENABLED = "pref_enabled";
    static final String PACKAGES = "pref_packages";
    static final String MODE = "pref_mode";
    static final String LOCKSCREEN = "pref_lockscreen";
    static final String PROGRESS = "pref_progress";
    static final String DEMO_PACKAGE = "io.github.colorisland";
    static final String RULES = "pref_rules";
    static final String TEMPLATE = "pref_template";
    static final String ACTIONS = "pref_actions";
    static final String PERCENT = "pref_percent";
    static final String SURFACES = "pref_surfaces";
    static final String COLOR = "pref_color";
    static final String CAPSULE_COLOR = "pref_capsule_color";
    static final String TEXT_SCALE = "pref_text_scale";
    static final String BLUR = "pref_blur";
    static final String KEYWORDS = "pref_keywords";
    static final String QUIET = "pref_quiet";
    static final String QUIET_START = "pref_quiet_start";
    static final String QUIET_END = "pref_quiet_end";
    static final String DURATION = "pref_duration";
    static final String TOASTS = "pref_toasts";
    static final String CHARGING = "pref_charging";
    static final String BLUETOOTH = "pref_bluetooth";
    static final String THEME = "pref_theme";
    static final Map<String, Object> DEFAULTS = Map.ofEntries(
            Map.entry(ENABLED, true), Map.entry(PACKAGES, Set.of(DEMO_PACKAGE)),
            Map.entry(MODE, 1), Map.entry(LOCKSCREEN, false), Map.entry(PROGRESS, true),
            Map.entry(RULES, "{}"), Map.entry(TEMPLATE, 0), Map.entry(ACTIONS, true),
            Map.entry(PERCENT, false), Map.entry(SURFACES, 0), Map.entry(COLOR, 0),
            Map.entry(CAPSULE_COLOR, 0), Map.entry(TEXT_SCALE, 100), Map.entry(BLUR, -1),
            Map.entry(KEYWORDS, ""), Map.entry(QUIET, false), Map.entry(QUIET_START, 1320),
            Map.entry(QUIET_END, 420), Map.entry(DURATION, 15), Map.entry(TOASTS, false),
            Map.entry(CHARGING, false), Map.entry(BLUETOOTH, false), Map.entry(THEME, 0));

    final boolean enabled;
    final Set<String> packages;
    final int mode;
    final boolean lockscreen;
    final boolean progress;
    final boolean actions;
    final boolean percent;
    final int template;
    final int surfaces;
    final int color;
    final int capsuleColor;
    final int textScale;
    final int blur;
    final int duration;
    final String keywords;
    final boolean quiet;
    final int quietStart;
    final int quietEnd;
    final boolean toasts;
    final boolean charging;
    final boolean bluetooth;
    final JSONObject rules;
    private final Map<String, Object> values = new LinkedHashMap<>();

    private Settings(SharedPreferences prefs, String prefix) {
        Map<String, ?> stored = prefs.getAll();
        DEFAULTS.forEach((key, fallback) -> {
            Object value = stored.get(prefix + key);
            if (value == null || !sameType(fallback, value)) value = fallback;
            if (value instanceof Set<?> set) value = Set.copyOf(set);
            values.put(key, value);
        });
        enabled = bool(ENABLED);
        @SuppressWarnings("unchecked") Set<String> selected = (Set<String>) values.get(PACKAGES);
        packages = selected;
        mode = number(MODE, 0, 2);
        lockscreen = bool(LOCKSCREEN);
        progress = bool(PROGRESS);
        actions = bool(ACTIONS);
        percent = bool(PERCENT);
        template = number(TEMPLATE, 0, 2);
        surfaces = number(SURFACES, 0, 2);
        color = (int) values.get(COLOR);
        capsuleColor = (int) values.get(CAPSULE_COLOR);
        textScale = number(TEXT_SCALE, 80, 130);
        blur = number(BLUR, -1, 540);
        duration = number(DURATION, 5, 120);
        keywords = (String) values.get(KEYWORDS);
        quiet = bool(QUIET);
        quietStart = number(QUIET_START, 0, 1439);
        quietEnd = number(QUIET_END, 0, 1439);
        toasts = bool(TOASTS);
        charging = bool(CHARGING);
        bluetooth = bool(BLUETOOTH);
        JSONObject parsed;
        try { parsed = new JSONObject((String) values.get(RULES)); }
        catch (JSONException e) { parsed = new JSONObject(); }
        rules = parsed;
    }

    static Settings read(SharedPreferences prefs, boolean local) {
        return new Settings(prefs, local ? PREFIX : "");
    }

    boolean allows(String pkg, boolean ongoing, boolean hasProgress, boolean summary) {
        int appMode = rule(pkg).optInt("mode", -1);
        return Policy.allows(enabled, packages.contains(pkg), appMode < 0 ? mode : appMode,
                ongoing, hasProgress, summary);
    }

    JSONObject rule(String pkg) {
        JSONObject rule = rules.optJSONObject(pkg);
        return rule == null ? new JSONObject() : rule;
    }

    private boolean bool(String key) { return (boolean) values.get(key); }
    private int number(String key, int min, int max) {
        return Math.max(min, Math.min(max, (int) values.get(key)));
    }

    static boolean sameType(Object fallback, Object value) {
        return fallback instanceof Set<?> ? value instanceof Set<?> set
                && set.stream().allMatch(item -> item instanceof String)
                : fallback.getClass().isInstance(value);
    }

    boolean writeRemote(SharedPreferences prefs) {
        SharedPreferences.Editor editor = prefs.edit();
        values.forEach((key, value) -> put(editor, key, value));
        return editor.commit();
    }

    @SuppressWarnings("unchecked")
    static SharedPreferences.Editor put(SharedPreferences.Editor editor, String key, Object value) {
        if (value instanceof Boolean b) editor.putBoolean(key, b);
        else if (value instanceof Integer i) editor.putInt(key, i);
        else if (value instanceof String s) editor.putString(key, s);
        else if (value instanceof Set<?>) editor.putStringSet(key, (Set<String>) value);
        return editor;
    }
}
