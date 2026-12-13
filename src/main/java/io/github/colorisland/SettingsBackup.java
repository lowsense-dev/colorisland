package io.github.colorisland;

import android.content.SharedPreferences;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

final class SettingsBackup {
    static final int MAX_BYTES = 196608;

    static String export(SharedPreferences prefs) throws JSONException {
        JSONObject values = new JSONObject();
        for (var entry : Settings.DEFAULTS.entrySet()) {
            Object value = prefs.getAll().getOrDefault(Settings.PREFIX + entry.getKey(), null);
            if (value == null) value = entry.getValue();
            values.put(entry.getKey(), value instanceof java.util.Set<?> set ? new JSONArray(set) : value);
        }
        return new JSONObject().put("format", "ColorIsland").put("version", 1)
                .put("settings", values).toString(2);
    }

    static Map<String, Object> parse(String data) throws JSONException {
        if (data.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > MAX_BYTES) fail("Backup is too large");
        JSONObject root = new JSONObject(data);
        if (!"ColorIsland".equals(root.optString("format")) || root.optInt("version") != 1) fail("Unsupported backup");
        JSONObject values = root.getJSONObject("settings");
        Map<String, Object> result = new LinkedHashMap<>();
        for (var keys = values.keys(); keys.hasNext();) {
            String key = keys.next();
            Object expected = Settings.DEFAULTS.get(key);
            if (expected == null) fail("Unknown setting: " + key);
            Object value = values.get(key);
            if (expected instanceof java.util.Set<?>) {
                if (!(value instanceof JSONArray array) || array.length() > 2000) fail("Invalid application list");
                JSONArray array = (JSONArray) value;
                HashSet<String> selected = new HashSet<>();
                for (int i = 0; i < array.length(); i++) {
                    String pkg = array.getString(i);
                    validatePackage(pkg);
                    selected.add(pkg);
                }
                value = selected;
            }
            if (!Settings.sameType(expected, value)) fail("Invalid type: " + key);
            if (value instanceof Integer number) validateNumber(key, number);
            if (value instanceof String text) {
                if (text.length() > (key.equals(Settings.RULES) ? 48000 : 2048)) fail("Setting is too long: " + key);
                if (key.equals(Settings.RULES)) validateRules(new JSONObject(text));
            }
            result.put(key, value);
        }
        return result;
    }

    static void restore(SharedPreferences prefs, Map<String, Object> values) {
        SharedPreferences.Editor editor = prefs.edit();
        Settings.DEFAULTS.forEach((key, fallback) -> Settings.put(editor, Settings.PREFIX + key, values.getOrDefault(key, fallback)));
        if (!editor.commit()) throw new IllegalStateException("Could not save settings");
    }

    private static void validateNumber(String key, int n) throws JSONException {
        if (key.equals(Settings.COLOR) || key.equals(Settings.CAPSULE_COLOR)) return;
        int min = 0, max = 2;
        if (key.equals(Settings.TEXT_SCALE)) { min = 80; max = 130; }
        else if (key.equals(Settings.BLUR)) { min = -1; max = 540; }
        else if (key.equals(Settings.DURATION)) { min = 5; max = 120; }
        else if (key.equals(Settings.QUIET_START) || key.equals(Settings.QUIET_END)) max = 1439;
        if (n < min || n > max) fail("Out of range: " + key);
    }

    static void validateRules(JSONObject rules) throws JSONException {
        if (rules.length() > 300 || rules.toString().length() > 48000) fail("Too many application rules");
        for (var packages = rules.keys(); packages.hasNext();) {
            String pkg = packages.next();
            validatePackage(pkg);
            JSONObject rule = rules.getJSONObject(pkg);
            for (var keys = rule.keys(); keys.hasNext();) {
                String key = keys.next();
                Object value = rule.get(key);
                switch (key) {
                    case "mode", "template" -> { if (!(value instanceof Integer i) || i < -1 || i > 2) fail("Invalid rule mode"); }
                    case "actions", "lockscreen" -> { if (!(value instanceof Boolean)) fail("Invalid rule toggle"); }
                    case "color" -> { if (!(value instanceof Integer)) fail("Invalid rule color"); }
                    case "title", "text", "channels", "keywords" -> {
                        if (!(value instanceof String s) || s.length() > 2048) fail("Invalid rule text");
                    }
                    default -> fail("Unknown rule: " + key);
                }
            }
        }
    }

    private static void validatePackage(String pkg) throws JSONException {
        if (!pkg.matches("[A-Za-z_][A-Za-z0-9_]*(\\.[A-Za-z_][A-Za-z0-9_]*)*") || pkg.length() > 255) fail("Invalid package name");
    }

    private static void fail(String message) throws JSONException { throw new JSONException(message); }
}
