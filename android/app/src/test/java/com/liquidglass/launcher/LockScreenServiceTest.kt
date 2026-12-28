package com.liquidglass.launcher

import android.content.Intent
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.liquidglass.launcher.lock.LockLaunchResult
import com.liquidglass.launcher.lock.LockScreenActivity
import com.liquidglass.launcher.lock.LockScreenController
import com.liquidglass.launcher.lock.LockScreenService
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSettings
import java.time.Duration

/** SCREEN_OFF → the service asks for the lock activity; a dropped start is reported as BLOCKED. */
@RunWith(RobolectricTestRunner::class)
class LockScreenServiceTest {

    /** Turns the setting on the way the user does and waits for the app to react. */
    private fun enableViaSettings(app: LauncherApplication, controller: LockScreenController) {
        Thread {
            kotlinx.coroutines.runBlocking { app.container.preferences.updateSettings { it.copy(lockScreenEnabled = true) } }
        }.start()
        val deadline = System.currentTimeMillis() + 20_000
        while (!controller.enabled && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
            Thread.sleep(20)
        }
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("setting never reached the controller", controller.enabled)
    }

    private fun scenario() {
        val app = ApplicationProvider.getApplicationContext<LauncherApplication>()
        val controller = app.container.lockScreenController
        ShadowSettings.setCanDrawOverlays(true)
        enableViaSettings(app, controller)

        val service = Robolectric.buildService(LockScreenService::class.java).create().startCommand(0, 1).get()
        assertNotNull(service)
        assertTrue("service should report running", controller.status.value.serviceRunning)

        shadowOf(app).clearNextStartedActivities()
        app.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
        shadowOf(Looper.getMainLooper()).idle()
        val started = shadowOf(app).nextStartedActivity
        assertNotNull("lock activity was not requested on SCREEN_OFF: ${controller.status.value} enabled=${controller.enabled}", started)
        assertEquals(LockScreenActivity::class.java.name, started.component?.className)

        // The activity never came up (Robolectric does not launch it): reported as blocked.
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4))
        assertEquals(LockLaunchResult.BLOCKED, controller.status.value.lastResult)

        controller.onLockScreenShown()
        assertEquals(LockLaunchResult.SHOWN, controller.status.value.lastResult)
        assertTrue(controller.shownSinceScreenOff())

        ShadowSettings.setCanDrawOverlays(false)
        controller.tryShowFromBackground()
        assertEquals(LockLaunchResult.NO_OVERLAY, controller.status.value.lastResult)
    }

    @Test @Config(sdk = [35]) fun screenOff_api35() = scenario()
    @Test @Config(sdk = [31]) fun screenOff_api31() = scenario()
    @Test @Config(sdk = [28]) fun screenOff_api28() = scenario()

    /** Android brings the service back after ending the launcher, before the settings are read. */
    @Test @Config(sdk = [35]) fun aRestartedServiceWaitsForTheSettings() {
        val fresh = LockScreenController(ApplicationProvider.getApplicationContext())
        fun set(value: Boolean) {
            // Finishes on the main thread, which is this one.
            val job = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined).launch { fresh.setEnabled(value) }
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue(job.isCompleted)
        }
        assertFalse("not read yet", fresh.isKnownOff)
        set(true)
        assertFalse(fresh.isKnownOff)
        set(false)
        assertTrue(fresh.isKnownOff)
    }
}
