package com.liquidglass.launcher

import android.app.KeyguardManager
import android.content.Intent
import android.os.Looper
import android.provider.MediaStore
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.liquidglass.launcher.data.notifications.LockVisibility
import com.liquidglass.launcher.data.notifications.NotificationButton
import com.liquidglass.launcher.data.notifications.RawNotification
import com.liquidglass.launcher.lock.LockScreenActivity
import com.liquidglass.launcher.model.LauncherSettings
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.random.Random

/** Random touches on the lock screen of a locked phone: it stays alive, and stays up for as long as the phone is locked. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w393dp-h868dp-440dpi")
class LockMonkeyTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<LauncherApplication>()

    private fun step(times: Int = 4) = repeat(times) {
        rule.mainClock.advanceTimeBy(100)
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun run(seed: Int) {
        val random = Random(seed)
        shadowOf(app.getSystemService(KeyguardManager::class.java)).setKeyguardLocked(true)
        runBlocking { app.container.preferences.saveSettings(LauncherSettings(lockScreenEnabled = true)) }
        val buttons = listOf(NotificationButton(0, "Okundu", takesText = false, needsUnlock = false), NotificationButton(1, "Yanıtla", takesText = true, needsUnlock = true))
        app.container.notificationHub.publish(
            (1..7).map { RawNotification("k$it", "com.example.app${it % 3}", "Uygulama ${it % 3}", "Başlık $it", "Uzun bir metin ".repeat(it * 3), it.toLong(), null, false, false, false, true, LockVisibility.PUBLIC, null, null, if (it % 2 == 0) buttons else emptyList()) },
            emptyMap(),
        )
        rule.mainClock.autoAdvance = false
        var scenario = ActivityScenario.launch<LockScreenActivity>(Intent(app, LockScreenActivity::class.java))
        try {
            step(12)
            repeat(100) { n ->
                val from = Offset(random.nextFloat() * 1070, random.nextFloat() * 2380)
                val by = Offset(random.nextFloat() * 1070, random.nextFloat() * 2380) - from
                when (random.nextInt(8)) {
                    in 0..3 -> rule.onRoot().performTouchInput { down(from); up() }
                    4 -> { rule.onRoot().performTouchInput { down(from) }; step(8); rule.onRoot().performTouchInput { up() } }
                    5, 6 -> rule.onRoot().performTouchInput { down(from); repeat(6) { advanceEventTime(16); moveBy(by / 6f) }; up() }
                    else -> scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
                }
                step()
                if (scenario.state == Lifecycle.State.DESTROYED) {
                    val opened = shadowOf(app).nextStartedActivity?.action
                    assertEquals("seed $seed, step $n: gone while the phone is locked", MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE, opened)
                    scenario = ActivityScenario.launch(Intent(app, LockScreenActivity::class.java))
                    step(12)
                }
            }
        } finally {
            scenario.close()
        }
    }

    @Test fun first() = run(1)
    @Test fun second() = run(2)
    @Test fun third() = run(3)
}
