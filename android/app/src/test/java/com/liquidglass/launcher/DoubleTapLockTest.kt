package com.liquidglass.launcher

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.MotionEvent
import android.view.View
import androidx.compose.ui.geometry.Offset
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.liquidglass.launcher.lock.ScreenLockService
import com.liquidglass.launcher.model.DoubleTapAction
import com.liquidglass.launcher.model.HomeItem
import com.liquidglass.launcher.model.MotionLevel
import com.liquidglass.launcher.ui.components.DoubleTapDetector
import com.liquidglass.launcher.ui.screens.home.HomeViewModel
import com.liquidglass.launcher.ui.screens.home.Overlay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import java.time.Duration

/** Taps the real home screen and checks when the phone is locked, and that nothing else changes. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class DoubleTapLockTest {

    private val app get() = ApplicationProvider.getApplicationContext<LauncherApplication>()

    /** Lets [ms] pass on both clocks: gesture timeouts run on the real one, frames on Robolectric's. */
    private fun pump(ms: Long) {
        val looper = shadowOf(Looper.getMainLooper())
        val realStart = System.nanoTime()
        val start = SystemClock.uptimeMillis()
        while (true) {
            val passed = (System.nanoTime() - realStart) / 1_000_000
            val target = start + minOf(passed, ms)
            var atOnce = 0
            while (true) {
                val next = looper.nextScheduledTaskTime.toMillis()
                if (next == 0L || next > target) break
                val clock = SystemClock.uptimeMillis()
                looper.runOneTask()
                atOnce = if (SystemClock.uptimeMillis() == clock) atOnce + 1 else 0
                if (atOnce > 100) break
            }
            val now = SystemClock.uptimeMillis()
            if (now < target) org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofMillis(target - now))
            if (passed >= ms) return
            Thread.sleep(4)
        }
    }

    private inner class Home(val activity: MainActivity, val vm: HomeViewModel) {
        /** Lets a sheet come or go; it takes touches until the next layout. */
        fun settle() {
            pump(400)
            activity.window.decorView.apply {
                measure(View.MeasureSpec.makeMeasureSpec(1233, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2673, View.MeasureSpec.EXACTLY))
                layout(0, 0, 1233, 2673)
            }
            pump(200)
        }

        private fun send(action: Int, down: Long, now: Long, x: Float, y: Float) {
            val event = MotionEvent.obtain(down, now, action, x, y, 0)
            activity.window.decorView.dispatchTouchEvent(event)
            event.recycle()
        }

        /** Taps [gaps] ms apart. The events carry their own times, so a busy test machine does not slow the finger. */
        fun taps(vararg gaps: Long, x: Float = 600f, y: Float = 1500f) {
            var now = SystemClock.uptimeMillis()
            for (gap in longArrayOf(0, *gaps)) {
                now += gap
                send(MotionEvent.ACTION_DOWN, now, now, x, y)
                send(MotionEvent.ACTION_UP, now, now + 30, x, y)
                now += 30
            }
            // The next touch has to be later than these.
            pump(now - SystemClock.uptimeMillis() + 100)
        }

        fun doubleTap(x: Float = 600f, y: Float = 1500f) = taps(80, x = x, y = y)

        fun longPress(x: Float = 600f, y: Float = 1500f) {
            val down = SystemClock.uptimeMillis()
            send(MotionEvent.ACTION_DOWN, down, down, x, y)
            pump(900)
            send(MotionEvent.ACTION_UP, down, SystemClock.uptimeMillis(), x, y)
        }
    }

    private fun run(body: Home.() -> Unit) {
        org.robolectric.shadows.ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        val packages = shadowOf(app.packageManager)
        for (pkg in listOf("com.whatsapp", "com.example.notes")) {
            val component = ComponentName(pkg, "$pkg.Main")
            packages.addActivityIfNotPresent(component)
            packages.addIntentFilterForActivity(component, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
        }
        runBlocking { app.container.appRepository.refreshAll() }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var activity: MainActivity
            scenario.onActivity { activity = it }
            val vm = ViewModelProvider(activity, HomeViewModel.factory(app.container))[HomeViewModel::class.java]
            val deadline = System.currentTimeMillis() + 30_000
            while (!vm.uiState.value.isReady) {
                assertTrue("the home screen never arrived", System.currentTimeMillis() < deadline)
                pump(40)
            }
            // Settings outlive a test.
            vm.updateSettings { it.copy(motionLevel = MotionLevel.REDUCED).withDoubleTap(DoubleTapAction.NONE) }
            pump(400)
            Home(activity, vm).apply { settle() }.body()
            vm.onHomePressed(alreadyOnHome = true)
            pump(300)
        }
    }

    private var running: ServiceController<ScreenLockService>? = null

    /** The connected service is static and would lock for the next test too. */
    @After fun disconnect() {
        running?.destroy()
    }

    /** What Android does once the user turns the service on. */
    private fun allow(): ServiceController<ScreenLockService> {
        Settings.Secure.putString(
            app.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            "com.other/.Reader:" + ComponentName(app, ScreenLockService::class.java).flattenToString(),
        )
        val service = Robolectric.buildService(ScreenLockService::class.java).create().also { running = it }
        ReflectionHelpers.callInstanceMethod<Unit>(service.get(), "onServiceConnected")
        return service
    }

    private fun locks(service: ServiceController<ScreenLockService>): Int =
        shadowOf(service.get()).globalActionsPerformed.count { it == AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN }

    @Test fun locksOnlyWhenTurnedOnAndOnlyOnEmptySpace() = run {
        val service = allow()
        assertTrue(vm.lockPermissions.value.screenLock)
        doubleTap()
        assertEquals("off by default", 0, locks(service))

        vm.setDoubleTap(DoubleTapAction.LOCK)
        assertEquals("nothing to explain once it is allowed", Overlay.None, vm.uiState.value.overlay)
        pump(400)
        taps(600)
        assertEquals("two slow taps are not a double tap", 0, locks(service))
        doubleTap()
        assertEquals(1, locks(service))
        assertFalse(vm.uiState.value.isJiggleMode)
        pump(400)

        // A tap followed by a long press is still the way into edit mode, and a double tap there only leaves it.
        taps()
        longPress()
        assertTrue(vm.uiState.value.isJiggleMode)
        pump(60)
        doubleTap()
        assertFalse(vm.uiState.value.isJiggleMode)
        pump(400)
        assertEquals(1, locks(service))

        // On an icon the taps belong to the icon.
        vm.addToHome(vm.uiState.value.allApps.first { it.packageName == "com.whatsapp" }.key)
        pump(500)
        val icon = vm.uiState.value.layout.pages.first().items.first { it is HomeItem.App }
        doubleTap(42f + 287f * (icon.x + 0.5f), 36f + 360f * (icon.y + 0.5f))
        assertEquals("com.whatsapp", shadowOf(activity).nextStartedActivity?.component?.packageName)
        assertEquals(1, locks(service))
    }

    @Test fun withoutTheAccessItExplainsAndBreaksNothing() = run {
        vm.openSettings()
        vm.setDoubleTap(DoubleTapAction.LOCK)
        assertEquals(Overlay.ScreenLockAccess(fromSettings = true), vm.uiState.value.overlay)
        vm.onBack()
        assertEquals("back to where the switch is", Overlay.Settings, vm.uiState.value.overlay)
        vm.dismissOverlay()
        settle()

        doubleTap()
        assertEquals(Overlay.ScreenLockAccess(fromSettings = false), vm.uiState.value.overlay)
        vm.openScreenLockAccess()
        settle()
        assertEquals(Overlay.None, vm.uiState.value.overlay)
        assertEquals(Settings.ACTION_ACCESSIBILITY_SETTINGS, shadowOf(activity).nextStartedActivity.action)

        // Turned on, then off again in the system's settings.
        val service = allow()
        doubleTap()
        assertEquals(1, locks(service))
        service.destroy()
        Settings.Secure.putString(app.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, "")
        app.container.lockScreenController.refreshPermissions()
        assertFalse(vm.lockPermissions.value.screenLock)
        settle()
        doubleTap()
        assertEquals(Overlay.ScreenLockAccess(fromSettings = false), vm.uiState.value.overlay)
    }

    @Test fun aDoubleTapCanLightTheTorchOrOpenTini() {
        val camera = app.getSystemService(android.hardware.camera2.CameraManager::class.java)
        val back = org.robolectric.shadows.ShadowCameraCharacteristics.newCameraCharacteristics()
        shadowOf(back).set(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE, true)
        shadowOf(camera).addCamera("0", back)
        run {
            vm.setDoubleTap(DoubleTapAction.TORCH)
            pump(400)
            doubleTap()
            pump(500)
            assertTrue(shadowOf(camera).getTorchMode("0"))
            doubleTap()
            pump(500)
            assertFalse(shadowOf(camera).getTorchMode("0"))

            vm.setDoubleTap(DoubleTapAction.TINI)
            pump(400)
            doubleTap()
            assertEquals(Overlay.Assistant, vm.uiState.value.overlay)
        }
    }

    @Test @Config(sdk = [27]) fun isAbsentBeforeAndroid9() = run {
        vm.setDoubleTap(DoubleTapAction.LOCK)
        vm.dismissOverlay()
        settle()
        doubleTap()
        assertEquals(Overlay.None, vm.uiState.value.overlay)
        assertNull(shadowOf(activity).nextStartedActivity)
        assertFalse(app.resources.getBoolean(R.bool.screen_lock_supported))
    }

    @Test fun pairsTapsByTimeAndPlace() {
        val taps = DoubleTapDetector(timeoutMs = 300, slopPx = 100f)
        val here = Offset(500f, 500f)
        assertFalse(taps.tap(0, 50, here))
        assertTrue(taps.tap(200, 250, here + Offset(40f, 0f)))
        assertFalse("a third tap starts over", taps.tap(400, 450, here))
        assertFalse("too late", taps.tap(800, 850, here))
        assertFalse("too far", taps.tap(1_000, 1_050, here + Offset(0f, 101f)))
        taps.reset()
        assertFalse(taps.tap(1_100, 1_150, here))
    }
}
