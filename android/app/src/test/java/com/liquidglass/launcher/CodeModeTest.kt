package com.liquidglass.launcher

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.liquidglass.code.CodeGroup
import com.liquidglass.launcher.model.BackdropSource
import com.liquidglass.launcher.model.GlassThemeMode
import com.liquidglass.launcher.model.HomeItem
import com.liquidglass.launcher.model.LauncherSettings
import com.liquidglass.launcher.model.MotionLevel
import com.liquidglass.launcher.ui.screens.home.HomeViewModel
import com.liquidglass.launcher.ui.screens.home.Overlay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.Duration

/** Holds the real home screen with real touch events and checks what opens, and what comes back. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class CodeModeTest {

    private val width = 1233
    private val height = 2673

    /** Just under the clock card at the top of the home screen. */
    private val belowClock = 760

    // Where things are on the 411 x 891 dp screen, in pixels.
    private val exitX = 1110f
    private val exitY = 100f

    private fun installFakeApps() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val spm = shadowOf(app.packageManager)
        val apps = mapOf(
            "com.whatsapp" to "WhatsApp", "com.google.android.calendar" to "Takvim", "com.example.notes" to "Notlar",
            "com.termux" to "Termux", "com.github.android" to "GitHub", "com.beemdevelopment.aegis" to "Aegis",
            "com.x8bit.bitwarden" to "Bitwarden", "com.wireguard.android" to "WireGuard", "org.connectbot" to "ConnectBot",
        )
        for ((pkg, label) in apps) {
            val component = ComponentName(pkg, "$pkg.Main")
            spm.addActivityIfNotPresent(component)
            spm.addIntentFilterForActivity(component, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
            spm.getInternalMutablePackageInfo(pkg)?.applicationInfo?.nonLocalizedLabel = label
        }
    }

    /**
     * Lets [ms] pass on both clocks: gesture timeouts run on the real one, frames and animations on
     * Robolectric's, which is moved along with it.
     */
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
                // Tasks that keep posting themselves for "now" would hold the clock still for ever.
                atOnce = if (SystemClock.uptimeMillis() == clock) atOnce + 1 else 0
                if (atOnce > 100) break
            }
            val now = SystemClock.uptimeMillis()
            if (now < target) org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofMillis(target - now))
            if (passed >= ms) return
            Thread.sleep(4)
        }
    }

    private fun minute() = System.currentTimeMillis() / 60_000

    private fun layOut(activity: MainActivity) = activity.window.decorView.apply {
        measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
        layout(0, 0, width, height)
    }

    private fun picture(activity: MainActivity, name: String) {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        layOut(activity).draw(Canvas(bitmap))
        val out = File("build/screenshots").apply { mkdirs() }
        File(out, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private inner class Finger(val activity: MainActivity) {
        private var downAt = 0L
        fun send(action: Int, x: Float, y: Float) {
            if (action == MotionEvent.ACTION_DOWN) downAt = SystemClock.uptimeMillis()
            val event = MotionEvent.obtain(downAt, SystemClock.uptimeMillis(), action, x, y, 0)
            activity.window.decorView.dispatchTouchEvent(event)
            event.recycle()
        }

        fun hold(x: Float, y: Float, ms: Long, release: Boolean = true) {
            send(MotionEvent.ACTION_DOWN, x, y)
            pump(ms)
            if (release) send(MotionEvent.ACTION_UP, x, y)
            pump(100)
        }
    }

    private fun run(body: (MainActivity, HomeViewModel, Finger) -> Unit) {
        org.robolectric.shadows.ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        installFakeApps()
        val app = ApplicationProvider.getApplicationContext<LauncherApplication>()
        runBlocking { app.container.appRepository.refreshAll() }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            // The test runs on the main thread. Later on it talks to the activity directly, because
            // onActivity first waits for the looper to go idle, which edit mode's wobble never lets it.
            lateinit var activity: MainActivity
            scenario.onActivity { activity = it }
            val vm = ViewModelProvider(activity, HomeViewModel.factory(app.container))[HomeViewModel::class.java]
            waitFor("the home screen") { vm.uiState.value.isReady && vm.uiState.value.codeTools.count > 0 }
            // Endless decorations are slow to step here; the opening circle has its own test below.
            vm.updateSettings { it.copy(motionLevel = MotionLevel.REDUCED) }
            pump(400)
            layOut(activity)
            pump(200)
            body(activity, vm, Finger(activity))
            // Closing the activity waits for idle too.
            vm.updateSettings { it.copy(motionLevel = MotionLevel.REDUCED) }
            vm.onHomePressed(alreadyOnHome = true)
            pump(300)
        }
    }

    private fun waitFor(what: String, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 30_000
        while (!condition()) {
            assertTrue("$what never arrived", System.currentTimeMillis() < deadline)
            pump(40)
        }
    }

    @Test @Config(sdk = [28]) fun holdingForThreeSecondsOpensTheModeAndLeavingRestoresEverything() = run { activity, vm, finger ->
        val app = ApplicationProvider.getApplicationContext<LauncherApplication>()
        val before = vm.uiState.value
        val startMinute = minute()
        picture(activity, "android-code-before")

        // Empty space in the lower half of the page.
        finger.hold(600f, 1500f, 1_600)
        assertFalse("a shorter press is edit mode's, not this one", vm.uiState.value.isCodeMode)
        assertTrue(vm.uiState.value.isJiggleMode)
        vm.onBack()
        pump(300)

        finger.send(MotionEvent.ACTION_DOWN, 600f, 1500f)
        pump(2_000)
        picture(activity, "android-code-ring")
        pump(1_300)
        val open = vm.uiState.value
        assertTrue("three seconds open the mode", open.isCodeMode)
        assertFalse("edit mode, started on the way, is over", open.isJiggleMode)
        assertEquals(before.layout, open.layout)
        assertEquals("only the flag changed", before.settings.copy(codeMode = true), open.settings)
        waitFor("the code backdrop") { vm.codeWallpaper.value != null }
        assertNotNull(vm.codeWallpaper.value?.images?.sharp)
        finger.send(MotionEvent.ACTION_UP, 600f, 1500f)
        pump(600)
        assertNull("the release presses nothing", shadowOf(app).nextStartedActivity)
        assertTrue(vm.uiState.value.isCodeMode)
        picture(activity, "android-code-mode")

        assertEquals(listOf(CodeGroup.SECURITY, CodeGroup.NETWORK, CodeGroup.TERMINAL, CodeGroup.CODE), open.codeTools.sections.map { it.group })
        assertEquals(listOf("Aegis", "Bitwarden"), open.codeTools.sections.first().apps.map { it.label })
        assertFalse(open.codeTools.suggestions.any { it.name == "Termux" })

        // The flag is saved, so opening one of the tools and coming back finds the mode still on.
        pump(400)
        waitFor("the saved flag") { runBlocking { app.container.preferences.settings.first() }.codeMode }
        vm.onHomePressed(alreadyOnHome = true)
        vm.openSearch()
        pump(400)
        picture(activity, "android-code-search")
        vm.onBack()
        pump(300)
        assertTrue(vm.uiState.value.isCodeMode)

        // "Çık", top right.
        finger.hold(exitX, exitY, 40)
        pump(700)
        val after = vm.uiState.value
        assertFalse("the button leaves the mode", after.isCodeMode)
        assertEquals(before.settings, after.settings)
        assertEquals(before.layout, after.layout)
        assertEquals(Overlay.None, after.overlay)
        assertEquals(before.isJiggleMode, after.isJiggleMode)
        assertNull("its backdrop is freed", vm.codeWallpaper.value)
        picture(activity, "android-code-after")
        // The clock at the top moves on when a minute ends in between; everything below it must match.
        val pictures = listOf("before", "after").map { BitmapFactory.decodeFile("build/screenshots/android-code-$it.png") }
        val top = if (minute() == startMinute) 0 else belowClock
        val (was, now) = pictures.map { p -> IntArray(width * (height - top)).also { p.getPixels(it, 0, width, 0, top, width, height - top) } }
        assertTrue("the home screen looks as it did", was.contentEquals(now))
    }

    @Test @Config(sdk = [35]) fun holdingAnIconPutsItBackWhereItWas() = run { _, vm, finger ->
        val whatsApp = vm.uiState.value.allApps.first { it.packageName == "com.whatsapp" }
        vm.addToHome(whatsApp.key)
        pump(400)
        val before = vm.uiState.value
        val icon = before.layout.pages.first().items.first { it is HomeItem.App }
        val x = 42f + 287f * (icon.x + 0.5f)
        val y = 36f + 360f * (icon.y + 0.5f)

        // A long press lifts the icon; nothing changes until the finger moves or lets go.
        finger.send(MotionEvent.ACTION_DOWN, x, y)
        pump(1_500)
        assertFalse(vm.uiState.value.isJiggleMode)
        assertEquals(before.layout, vm.uiState.value.layout)
        pump(1_700)
        finger.send(MotionEvent.ACTION_UP, x, y)
        pump(200)
        val open = vm.uiState.value
        assertTrue(open.isCodeMode)
        assertFalse(open.isJiggleMode)
        assertEquals(before.layout, open.layout)
        assertEquals("the release opens no menu", Overlay.None, open.overlay)
        vm.exitCodeMode()
        pump(300)
        assertEquals(before.layout, vm.uiState.value.layout)
        assertEquals(before.settings, vm.uiState.value.settings)
    }

    @Test @Config(sdk = [33]) fun movingOrASecondFingerCancelsTheHold() = run { _, vm, finger ->
        finger.send(MotionEvent.ACTION_DOWN, 600f, 1500f)
        pump(1_500)
        finger.send(MotionEvent.ACTION_MOVE, 600f, 1620f)
        pump(2_500)
        finger.send(MotionEvent.ACTION_UP, 600f, 1620f)
        pump(200)
        assertFalse(vm.uiState.value.isCodeMode)
        assertNull("the backdrop painted ahead is dropped", vm.codeWallpaper.value)

        // Not over an open sheet either.
        vm.openWidgetPicker()
        pump(300)
        finger.hold(600f, 1500f, 3_300)
        assertFalse(vm.uiState.value.isCodeMode)
    }

    @Test @Config(sdk = [31]) fun aNewThemeOrWallpaperEndsTheModeSoItIsSeen() = run { _, vm, _ ->
        vm.enterCodeMode()
        pump(200)
        vm.updateSettings { it.copy(showLabels = false) }
        assertTrue("other settings leave it on", vm.uiState.value.isCodeMode)
        vm.updateSettings { it.copy(themeMode = GlassThemeMode.LIGHT_GLASS) }
        assertFalse(vm.uiState.value.isCodeMode)
        assertEquals(GlassThemeMode.LIGHT_GLASS, vm.uiState.value.settings.themeMode)
        vm.enterCodeMode()
        vm.updateSettings { it.copy(backdropSource = BackdropSource.LIQUID_AURORA) }
        assertFalse(vm.uiState.value.isCodeMode)
        vm.enterCodeMode()
        vm.resetSettings()
        assertEquals(LauncherSettings().copy(wallpaperPermissionAsked = vm.uiState.value.settings.wallpaperPermissionAsked), vm.uiState.value.settings)
    }

    @Test @Config(sdk = [28]) fun theCircleOpensAndCloses() = run { activity, vm, _ ->
        vm.updateSettings { it.copy(motionLevel = MotionLevel.STANDARD) }
        pump(100)
        vm.enterCodeMode()
        pump(300)
        picture(activity, "android-code-opening")
        pump(500)
        assertNotNull(vm.codeWallpaper.value)
        vm.exitCodeMode()
        pump(200)
        assertNotNull("still on the screen while it closes", vm.codeWallpaper.value)
        picture(activity, "android-code-closing")
        pump(600)
        assertNull(vm.codeWallpaper.value)
    }
}
