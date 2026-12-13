package io.github.colorisland;

import static org.junit.Assert.*;
import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import java.util.Set;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 36, application = Application.class)
public final class SettingsBackupTest {
    @Test public void backupRoundTripPreservesRulesPackagesAndMirrorsAllSettings() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        SharedPreferences source = context.getSharedPreferences("backup", 0);
        source.edit().clear().putStringSet(Settings.PREFIX + Settings.PACKAGES, Set.of("example.download", "android"))
                .putInt(Settings.PREFIX + Settings.TEXT_SCALE, 115)
                .putString(Settings.PREFIX + Settings.RULES, "{\"example.download\":{\"mode\":0,\"text\":\"{progress}\"}}")
                .putBoolean(Settings.PREFIX + Settings.BLUETOOTH, true).commit();
        SharedPreferences restored = context.getSharedPreferences("restored", 0);
        SettingsBackup.restore(restored, SettingsBackup.parse(SettingsBackup.export(source)));
        Settings settings = Settings.read(restored, true);
        assertEquals(Set.of("example.download", "android"), settings.packages);
        assertEquals(115, settings.textScale);
        assertTrue(settings.bluetooth);
        assertEquals(0, settings.rule("example.download").getInt("mode"));
        SharedPreferences remote = context.getSharedPreferences("remote", 0);
        assertTrue(settings.writeRemote(remote));
        assertEquals(Settings.DEFAULTS.size(), remote.getAll().size());
        assertEquals(115, Settings.read(remote, false).textScale);
    }

    @Test public void invalidBackupsCannotChangeSettings() throws Exception {
        JSONObject root = new JSONObject().put("format", "ColorIsland").put("version", 1);
        JSONObject values = new JSONObject().put(Settings.TEXT_SCALE, 900);
        root.put("settings", values);
        assertThrows(org.json.JSONException.class, () -> SettingsBackup.parse(root.toString()));
        values.remove(Settings.TEXT_SCALE);
        values.put(Settings.ENABLED, "yes");
        assertThrows(org.json.JSONException.class, () -> SettingsBackup.parse(root.toString()));
        values.remove(Settings.ENABLED);
        values.put(Settings.RULES, "{\"example.app\":{\"mode\":99}}");
        assertThrows(org.json.JSONException.class, () -> SettingsBackup.parse(root.toString()));
        assertThrows(org.json.JSONException.class, () -> SettingsBackup.parse("x".repeat(SettingsBackup.MAX_BYTES + 1)));
    }
}
