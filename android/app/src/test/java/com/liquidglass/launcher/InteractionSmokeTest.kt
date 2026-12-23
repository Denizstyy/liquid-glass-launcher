package com.liquidglass.launcher

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.liquidglass.launcher.model.BuiltInWidgetType
import com.liquidglass.launcher.model.GridPreset
import com.liquidglass.launcher.model.GlassThemeMode
import com.liquidglass.launcher.model.BackdropSource
import com.liquidglass.launcher.ui.screens.home.HomeViewModel
import com.liquidglass.launcher.ui.screens.home.Overlay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** Drives every major surface of the launcher on several API levels and renders each one. */
@RunWith(RobolectricTestRunner::class)
class InteractionSmokeTest {

    private fun installFakeApps() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val spm = shadowOf(app.packageManager)
        listOf("com.whatsapp", "com.spotify.music", "com.google.android.calendar", "com.example.game", "com.example.notes")
            .forEachIndexed { i, pkg ->
                val component = ComponentName(pkg, "$pkg.Main")
                spm.addActivityIfNotPresent(component)
                spm.addIntentFilterForActivity(
                    component,
                    IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) },
                )
                spm.getInternalMutablePackageInfo(pkg)?.applicationInfo?.let { it.nonLocalizedLabel = "Uygulama $i" }
            }
    }

    /**
     * Advances fake time task-by-task. idleFor() never returns while an infinite animation
     * (edit-mode wobble) keeps re-posting frames, so time is stepped manually here.
     */
    private fun pump(times: Int = 15) {
        val looper = shadowOf(Looper.getMainLooper())
        val target = android.os.SystemClock.uptimeMillis() + times * 40L
        var guard = 0
        while (guard++ < 20_000) {
            val next = looper.nextScheduledTaskTime.toMillis()
            if (next == 0L || next > target) break
            looper.runOneTask()
        }
        val now = android.os.SystemClock.uptimeMillis()
        if (now < target) org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofMillis(target - now))
    }

    private fun render(activity: MainActivity) {
        val v = activity.window.decorView
        v.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2340, View.MeasureSpec.EXACTLY),
        )
        v.layout(0, 0, 1080, 2340)
        v.draw(Canvas(Bitmap.createBitmap(1080, 2340, Bitmap.Config.ARGB_8888)))
    }

    private fun run() {
        // Real-device-like 60 Hz frames so infinite animations (jiggle) advance time.
        org.robolectric.shadows.ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        installFakeApps()
        // The application (and its first app scan) starts before the fake apps exist; rescan
        // the way a package-change broadcast would.
        val launcherApp = ApplicationProvider.getApplicationContext<LauncherApplication>()
        kotlinx.coroutines.runBlocking { launcherApp.container.appRepository.refreshAll() }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            pump(40)
            lateinit var vm: HomeViewModel
            scenario.onActivity { activity ->
                val container = (activity.application as LauncherApplication).container
                vm = ViewModelProvider(activity, HomeViewModel.factory(container))[HomeViewModel::class.java]
                render(activity)
            }
            val steps: List<Pair<String, () -> Unit>> = listOf(
                // Rich motion keeps endless decorative animations (floating ✦, shimmer, typing
                // dots) running on the search and assistant screens, and Robolectric's looper
                // never goes idle while they run. Those screens are stepped with reduced motion,
                // which keeps them still; rich motion is switched on again for the rest.
                "motionReduced" to { vm.updateSettings { it.copy(motionLevel = com.liquidglass.launcher.model.MotionLevel.REDUCED) } },
                "search" to { vm.openSearch(); vm.onQueryChange("uyg") },
                "searchActions" to { vm.uiState.value.allApps.firstOrNull()?.let(vm::showAppActions) },
                "searchActionsBack" to { vm.dismissOverlay() },
                "searchAddToHome" to {
                    vm.uiState.value.allApps.firstOrNull()?.let { app ->
                        vm.showAppActions(app)
                        vm.addToHome(app.key)
                        check(app.key in com.liquidglass.launcher.ui.screens.home.LayoutEngine.keysOnHome(vm.uiState.value.layout))
                    }
                },
                "searchAgain" to { vm.openSearch(); vm.onQueryChange("uyg") },
                "searchEmpty" to { vm.onQueryChange("zzzz") },
                "askAssistant" to { vm.askAssistantFromSearch() },
                "assistantDownload" to { vm.assistant.downloadModel() },
                "assistantCancelDownload" to { vm.assistant.cancelDownload() },
                "assistantBack" to { vm.onBack() },
                "assistantAgain" to { vm.openAssistant("selam") },
                "assistantClose" to { vm.assistant.close() },
                "search2" to { vm.openSearch(); vm.onQueryChange("zzzz") },
                "closeSearch" to { vm.closeSearch() },
                "motionRich" to { vm.updateSettings { it.copy(motionLevel = com.liquidglass.launcher.model.MotionLevel.RICH) } },
                "settings" to { vm.openSettings() },
                "gridChange" to { vm.updateSettings { it.copy(gridPreset = GridPreset.GRID_5X6, iconScale = 1.15f, showLabels = false) } },
                "lightTheme" to { vm.updateSettings { it.copy(themeMode = GlassThemeMode.LIGHT_GLASS, backdropSource = BackdropSource.LIQUID_AURORA) } },
                "closeSettings" to { vm.dismissOverlay() },
                "widgetPicker" to { vm.openWidgetPicker() },
                "addClock" to { vm.addBuiltInWidget(BuiltInWidgetType.CLOCK_DATE, 2, 2) },
                "addBattery" to { vm.addBuiltInWidget(BuiltInWidgetType.BATTERY_SEARCH, 4, 2) },
                // Edit mode is entered and left within one frame: its endless wobble animation is
                // far too slow to step under Robolectric's software renderer.
                "jiggle" to { vm.enterJiggle(); vm.onBack() },
                "resetConfirm" to { vm.requestReset() },
                "reset" to { vm.resetLayout() },
                "home" to { vm.onHomePressed(alreadyOnHome = true) },
            )
            for ((name, action) in steps) {
                try {
                    scenario.onActivity { action() }
                    pump()
                    scenario.onActivity { render(it) }
                    pump(5)
                } catch (t: Throwable) {
                    throw AssertionError("Crashed at step '$name'", t)
                }
            }
            // Swipe through pages up to the App Library and back.
            scenario.onActivity { activity ->
                val pages = vm.uiState.value.layout.pages.size.coerceAtLeast(1)
                activity.dispatchHomeScroll(pages)
            }
            pump(20)
            scenario.onActivity { render(it) }
            pump(5)
            assertEquals(Overlay.None, vm.uiState.value.overlay)
            val deadline = System.currentTimeMillis() + 30_000
            while (vm.uiState.value.allApps.isEmpty() && System.currentTimeMillis() < deadline) { Thread.sleep(50); pump(2) }
            assertTrue("installed apps never reached the UI (ready=${vm.uiState.value.isReady})", vm.uiState.value.allApps.isNotEmpty())
        }
    }

    private fun MainActivity.dispatchHomeScroll(pages: Int) {
        val root = window.decorView
        val w = 1080f
        val h = 2340f
        repeat(pages) {
            val t = android.os.SystemClock.uptimeMillis()
            val down = android.view.MotionEvent.obtain(t, t, android.view.MotionEvent.ACTION_DOWN, w * 0.9f, h * 0.5f, 0)
            root.dispatchTouchEvent(down)
            for (s in 1..10) {
                val mv = android.view.MotionEvent.obtain(t, t + s * 16, android.view.MotionEvent.ACTION_MOVE, w * (0.9f - 0.08f * s), h * 0.5f, 0)
                root.dispatchTouchEvent(mv)
            }
            root.dispatchTouchEvent(android.view.MotionEvent.obtain(t, t + 200, android.view.MotionEvent.ACTION_UP, w * 0.1f, h * 0.5f, 0))
            pump(15)
        }
    }

    @Test @Config(sdk = [35]) fun surfaces_api35() = run()
    @Test @Config(sdk = [33]) fun surfaces_api33() = run()
    @Test @Config(sdk = [31]) fun surfaces_api31() = run()
    @Test @Config(sdk = [28]) fun surfaces_api28() = run()
}
