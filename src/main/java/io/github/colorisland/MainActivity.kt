package io.github.colorisland

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.nio.charset.StandardCharsets
import java.util.concurrent.Executors

class MainActivity : ComponentActivity() {
    private val app get() = application as ColorIslandApp
    private val worker = Executors.newSingleThreadExecutor()
    internal var moduleStatus by mutableIntStateOf(R.string.framework_missing)
    internal var message by mutableStateOf<String?>(null)
    internal var pendingBackup by mutableStateOf<Map<String, Any>?>(null)
    private var pendingNotification: (() -> Unit)? = null
    private val statusChanged = Runnable { moduleStatus = app.status() }

    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val action = pendingNotification
        pendingNotification = null
        if (granted) action?.invoke() else message = getString(R.string.permission_denied)
    }
    private val exportFile = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) worker.execute {
            runCatching {
                val data = SettingsBackup.export(app.prefs())
                requireNotNull(contentResolver.openOutputStream(uri, "wt")).bufferedWriter().use { it.write(data) }
            }.onSuccess { runOnUiThread { message = local("Настройки сохранены", "Settings exported") } }
                .onFailure { error -> runOnUiThread { message = error.message ?: "Export failed" } }
        }
    }
    private val importFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) worker.execute {
            runCatching {
                val bytes = requireNotNull(contentResolver.openInputStream(uri)).use { it.readNBytes(SettingsBackup.MAX_BYTES + 1) }
                require(bytes.size <= SettingsBackup.MAX_BYTES) { "Backup is too large" }
                SettingsBackup.parse(String(bytes, StandardCharsets.UTF_8))
            }.onSuccess { values -> runOnUiThread { pendingBackup = values } }
                .onFailure { error -> runOnUiThread { message = error.message ?: "Invalid backup" } }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { ColorIslandUi(this, app.prefs()) }
    }

    override fun onResume() {
        super.onResume()
        app.observe(statusChanged)
        statusChanged.run()
        app.sync()
    }

    override fun onPause() {
        app.observe(null)
        super.onPause()
    }

    override fun onDestroy() {
        worker.shutdown()
        super.onDestroy()
    }

    internal fun syncSettings() = app.sync()
    internal fun exportSettings() = exportFile.launch("ColorIsland-settings.json")
    internal fun importSettings() = importFile.launch(arrayOf("application/json", "text/plain"))

    internal fun restoreSettings() {
        val values = pendingBackup ?: return
        runCatching { SettingsBackup.restore(app.prefs(), values) }
            .onSuccess { message = local("Настройки восстановлены", "Settings restored") }
            .onFailure { message = it.message }
        pendingBackup = null
    }

    internal fun notificationAccess(action: () -> Unit = {}) {
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) action()
        else {
            pendingNotification = action
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    internal fun demo(kind: Int = 0) = notificationAccess {
        val prefs = app.prefs()
        val selected = Settings.read(prefs, true).packages.toMutableSet().apply { add(packageName) }
        prefs.edit().putStringSet(Settings.PREFIX + Settings.PACKAGES, selected)
            .putBoolean(Settings.PREFIX + Settings.ENABLED, true).apply()
        when (kind) {
            0 -> DemoReceiver.start(this)
            1 -> DemoReceiver.message(this)
            2 -> android.widget.Toast.makeText(this, local("Скопировано в буфер обмена", "Copied to clipboard"), android.widget.Toast.LENGTH_SHORT).show()
            3 -> {
                prefs.edit().putBoolean(Settings.PREFIX + Settings.CHARGING, true).apply()
                EventReceiver.post(this, "charging", getString(R.string.event_charging), "68%", 15000)
            }
        }
    }

    internal fun copyDiagnostics() {
        val settings = Settings.read(app.prefs(), true)
        val data = "ColorIsland ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})\n" +
            "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}\nAndroid ${android.os.Build.VERSION.RELEASE} / API ${android.os.Build.VERSION.SDK_INT}\n" +
            "${android.os.Build.DISPLAY}\nFramework: ${getString(moduleStatus)}\n" +
            "Enabled: ${settings.enabled}; apps: ${settings.packages.size}; mode: ${settings.mode}\n" +
            "Scope: com.android.systemui\nNative hooks: inspect SystemUI / LSPosed log, tag ColorIsland"
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("ColorIsland diagnostics", data))
        message = local("Диагностика скопирована", "Diagnostics copied")
    }

    internal fun openNotificationSettings(pkg: String = packageName) {
        runCatching { startActivity(Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, pkg)) }
            .onFailure { message = it.message }
    }

    private fun local(ru: String, en: String) = if (resources.configuration.locales[0].language == "ru") ru else en
}
