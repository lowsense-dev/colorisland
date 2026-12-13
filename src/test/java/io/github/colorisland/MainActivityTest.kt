package io.github.colorisland

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.graphics.Bitmap
import android.os.Looper
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h892dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MainActivityTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun settingsDemoPauseResumeAndCancel() {
        val app = compose.activity.application as ColorIslandApp
        compose.runOnIdle {
            app.prefs().edit().clear().putBoolean(Settings.PREFIX + Settings.ENABLED, false).commit()
            Shadows.shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        }
        compose.onNodeWithTag("module-status").assertExists()
        compose.onNodeWithTag("demo-progress").performScrollTo().performClick()
        compose.runOnIdle {
            assertTrue(Settings.read(app.prefs(), true).enabled)
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
            val manager = app.getSystemService(NotificationManager::class.java)
            val notification = manager.activeNotifications.single().notification
            val before = notification.extras.getInt(Notification.EXTRA_PROGRESS)
            notification.actions[0].actionIntent.send()
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(3))
            val paused = manager.activeNotifications.single().notification
            val pausedAt = paused.extras.getInt(Notification.EXTRA_PROGRESS)
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
            assertEquals(pausedAt, manager.activeNotifications.single().notification.extras.getInt(Notification.EXTRA_PROGRESS))
            assertTrue(pausedAt >= before)
            paused.actions[0].actionIntent.send()
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(3))
            assertTrue(manager.activeNotifications.single().notification.extras.getInt(Notification.EXTRA_PROGRESS) > pausedAt)
            manager.activeNotifications.single().notification.actions[1].actionIntent.send()
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
            assertTrue(manager.activeNotifications.isEmpty())
        }
    }

    @Test @Config(qualifiers = "ru-rRU-w412dp-h892dp-xhdpi")
    fun navigationAppearanceAndScreenshots() {
        val app = compose.activity.application as ColorIslandApp
        compose.runOnIdle { app.prefs().edit().clear().putInt(Settings.PREFIX + Settings.THEME, 1).commit() }
        screenshot("overview-light")
        compose.onNodeWithTag("nav-2").performClick()
        compose.onNodeWithTag("island-preview").assertExists()
        screenshot("appearance-light")
        compose.runOnIdle { app.prefs().edit().putInt(Settings.PREFIX + Settings.THEME, 2).commit() }
        screenshot("appearance-dark")
        compose.onNodeWithTag("nav-1").performClick()
        compose.onNodeWithTag("app-search").performTextInput("colorisland")
        compose.waitForIdle()
        compose.onNodeWithTag("app-search").assertTextContains("colorisland")
        compose.waitUntil(5000) { compose.onAllNodesWithTag("app-${Settings.DEMO_PACKAGE}").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("app-${Settings.DEMO_PACKAGE}").performClick()
        compose.onNodeWithTag("app-enabled").assertExists()
        compose.onNodeWithText("Режим").performClick()
        compose.onNodeWithText("Все уведомления").performClick()
        compose.runOnIdle { assertEquals(2, Settings.read(app.prefs(), true).rule(Settings.DEMO_PACKAGE).getInt("mode")) }
        compose.onNodeWithTag("app-back").performClick()
        compose.onNodeWithTag("nav-3").performClick()
        compose.onNodeWithText("Тихие часы").assertExists()
    }

    private fun screenshot(name: String) {
        compose.waitForIdle()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val file = File("build/outputs/screenshots/$name.png")
        requireNotNull(file.parentFile).mkdirs()
        file.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        assertTrue(bitmap.width > 400 && bitmap.height > 800)
    }
}
