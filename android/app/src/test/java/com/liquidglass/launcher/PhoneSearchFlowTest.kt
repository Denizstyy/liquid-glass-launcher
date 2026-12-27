package com.liquidglass.launcher

import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.provider.Settings
import android.view.View
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.liquidglass.launcher.data.search.PhoneHit
import com.liquidglass.launcher.model.LauncherSettings
import com.liquidglass.launcher.model.MotionLevel
import com.liquidglass.launcher.ui.screens.home.HomeUiState
import com.liquidglass.launcher.ui.screens.home.HomeViewModel
import com.liquidglass.launcher.ui.screens.home.Overlay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.Duration

/** Types into the running launcher's search and opens what it finds besides applications. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class PhoneSearchFlowTest {

    private val app get() = ApplicationProvider.getApplicationContext<LauncherApplication>()

    private fun installFakeApps() {
        val spm = shadowOf(app.packageManager)
        for ((pkg, label) in listOf("com.example.notes" to "Notlar", "com.example.music" to "Müzik", "com.example.game" to "Oyun")) {
            val component = ComponentName(pkg, "$pkg.Main")
            spm.addActivityIfNotPresent(component)
            spm.addIntentFilterForActivity(component, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
            spm.getInternalMutablePackageInfo(pkg)?.applicationInfo?.nonLocalizedLabel = label
        }
        runBlocking { app.container.appRepository.refreshAll() }
    }

    private fun waitFor(what: String, done: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 20_000
        while (!done()) {
            check(System.currentTimeMillis() < deadline) { "never happened: $what" }
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
            Thread.sleep(5)
        }
    }

    private fun render(activity: MainActivity, name: String) {
        val v = activity.window.decorView
        val bitmap = Bitmap.createBitmap(1233, 2673, Bitmap.Config.ARGB_8888)
        // New cards fade in while frames are drawn.
        repeat(20) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
            v.measure(View.MeasureSpec.makeMeasureSpec(1233, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2673, View.MeasureSpec.EXACTLY))
            v.layout(0, 0, 1233, 2673)
            v.draw(Canvas(bitmap))
        }
        bitmap.eraseColor(0)
        v.draw(Canvas(bitmap))
        System.getenv("SEARCH_SHOTS")?.let { dir -> File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    }

    @Test fun findsCopiesAndOpens() {
        installFakeApps()
        // Fresh rates on the disk: the test never goes online.
        File(app.cacheDir, "rates.xml").writeText("<Cube time='2026-12-24'><Cube currency='USD' rate='1.10'/><Cube currency='TRY' rate='55.0'/></Cube>")
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var vm: HomeViewModel
            scenario.onActivity { vm = ViewModelProvider(it, HomeViewModel.factory(app.container))[HomeViewModel::class.java] }
            fun state(): HomeUiState = vm.uiState.value
            fun clip() = app.getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text?.toString()
            fun type(text: String) {
                vm.openSearch()
                vm.onQueryChange(text)
                waitFor("results for $text") { state().searchExtras.query == text && state().searchResults.query == text }
            }
            waitFor("ready") { state().isReady && state().allApps.size >= 3 }
            vm.updateSettings { LauncherSettings(motionLevel = MotionLevel.REDUCED) }

            type("25*48")
            vm.launchBestMatch()
            assertEquals("1200", clip())
            assertEquals(Overlay.None, state().overlay)

            type("kalp")
            scenario.onActivity { render(it, "android-emoji") }
            vm.openExtra(state().searchExtras.hits.first { it is PhoneHit.Emoji })
            assertTrue(clip()!!.contains("❤"))

            type("bluetooth")
            vm.launchBestMatch()
            waitFor("settings page") { shadowOf(app).nextStartedActivity?.action == Settings.ACTION_BLUETOOTH_SETTINGS }

            type("100 usd to try")
            assertEquals(listOf(PhoneHit.TurnOnCurrency), state().searchExtras.hits)
            vm.openExtra(PhoneHit.TurnOnCurrency)
            waitFor("rate") { state().searchExtras.hits.firstOrNull() is PhoneHit.Result }
            scenario.onActivity { render(it, "android-kur") }
            vm.launchBestMatch()
            assertEquals("5000", clip())
        }
    }
}
