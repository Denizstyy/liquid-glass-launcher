package com.liquidglass.launcher

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.Looper
import android.view.View
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.liquidglass.launcher.model.GridPreset
import com.liquidglass.launcher.model.LauncherSettings
import com.liquidglass.launcher.model.MotionLevel
import com.liquidglass.launcher.ui.screens.home.HomeUiState
import com.liquidglass.launcher.ui.screens.home.HomeViewModel
import com.liquidglass.launcher.ui.screens.home.LayoutEngine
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
import org.robolectric.shadows.ShadowToast
import java.io.File
import java.time.Duration

/** Saves a backup from the running launcher, changes everything, and restores it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class BackupFlowTest {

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
        v.measure(View.MeasureSpec.makeMeasureSpec(1233, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2673, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, 1233, 2673)
        val bitmap = Bitmap.createBitmap(1233, 2673, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(bitmap))
        System.getenv("BACKUP_SHOTS")?.let { dir -> File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    }

    @Test fun savesAsksAndRestores() {
        installFakeApps()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var vm: HomeViewModel
            scenario.onActivity { vm = ViewModelProvider(it, HomeViewModel.factory(app.container))[HomeViewModel::class.java] }
            fun state(): HomeUiState = vm.uiState.value
            fun toast(text: String) = waitFor("toast $text") { ShadowToast.getTextOfLatestToast()?.contains(text) == true }
            waitFor("ready") { state().isReady && state().allApps.size >= 3 }

            vm.updateSettings { LauncherSettings(motionLevel = MotionLevel.REDUCED, gridPreset = GridPreset.GRID_5X6, lockMessage = "Merhaba") }
            state().allApps.filter { it.packageName in setOf("com.example.notes", "com.example.music") }.forEach { vm.addToHome(it.key) }
            waitFor("settled") { state().overlay == Overlay.None }
            val savedKeys = LayoutEngine.keysOnHome(state().layout)
            val savedSettings = state().settings

            val file = File(app.cacheDir, "yedek.json")
            vm.writeBackup(Uri.fromFile(file))
            toast("Yedek kaydedildi")

            vm.updateSettings { LauncherSettings(motionLevel = MotionLevel.REDUCED) }
            state().layout.pages.flatMap { it.items }.forEach { vm.removeFromHome(it.id) }
            val emptied = state().layout
            val otherSettings = state().settings

            val broken = File(app.cacheDir, "bozuk.json").apply { writeText(file.readText().dropLast(30)) }
            vm.readBackup(Uri.fromFile(broken))
            toast("bozuk")
            vm.readBackup(Uri.fromFile(File(app.cacheDir, "yok.json")))
            toast("açılamadı")
            assertEquals(emptied, state().layout)

            vm.openSettings()
            vm.readBackup(Uri.fromFile(file))
            waitFor("question") { state().overlay is Overlay.RestoreConfirm }
            scenario.onActivity { render(it, "soru") }
            assertEquals("nothing changes before the yes", emptied, state().layout)
            assertEquals(otherSettings, state().settings)

            vm.restoreBackup()
            toast("Yedek geri yüklendi")
            assertEquals(savedKeys, LayoutEngine.keysOnHome(state().layout))
            assertEquals(savedSettings, state().settings)
            assertEquals(Overlay.None, state().overlay)
            scenario.onActivity { render(it, "sonuc") }
            waitFor("stored") { runBlocking { app.container.preferences.layout.first() } == state().layout }
            assertTrue(state().layout.pages.isNotEmpty())
        }
    }
}
