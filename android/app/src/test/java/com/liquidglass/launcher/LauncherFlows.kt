package com.liquidglass.launcher

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.liquidglass.launcher.model.LauncherSettings
import com.liquidglass.launcher.model.MotionLevel
import com.liquidglass.launcher.ui.screens.home.HomeViewModel
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

/** The running launcher with a few apps installed, driven by a hand-moved clock. */
@Config(sdk = [35], qualifiers = "w393dp-h868dp-440dpi")
abstract class LauncherFlows {

    @get:Rule val rule = createEmptyComposeRule()

    protected val app get() = ApplicationProvider.getApplicationContext<LauncherApplication>()
    protected lateinit var vm: HomeViewModel
    protected lateinit var scenario: ActivityScenario<MainActivity>

    /** Six games, so that their category has more than fits on its card, and one other app. */
    protected var installed = (1..6).associate { "com.example.game$it" to "Oyun $it" } + ("com.example.notes" to "Notlar")

    protected fun installFakeApps() {
        val spm = shadowOf(app.packageManager)
        for ((pkg, label) in installed) {
            val component = ComponentName(pkg, "$pkg.Main")
            spm.addActivityIfNotPresent(component)
            spm.addIntentFilterForActivity(component, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
            spm.getInternalMutablePackageInfo(pkg)?.applicationInfo?.let {
                it.nonLocalizedLabel = label
                if ("game" in pkg) it.category = ApplicationInfo.CATEGORY_GAME
            }
        }
        runBlocking { app.container.appRepository.refreshAll() }
    }

    protected fun launcher(test: () -> Unit) {
        installFakeApps()
        ActivityScenario.launch(MainActivity::class.java).use {
            scenario = it
            it.onActivity { a -> vm = ViewModelProvider(a, HomeViewModel.factory(app.container))[HomeViewModel::class.java] }
            waitFor("ready") { vm.uiState.value.isReady && vm.uiState.value.library.categories.isNotEmpty() }
            // So are the settings.
            vm.updateSettings { LauncherSettings(motionLevel = MotionLevel.REDUCED, assistantEnabled = false) }
            // The layout is stored: an earlier test's pages would still be there.
            vm.resetLayout()
            waitFor("a fresh layout") { vm.uiState.value.layout.pages.size == 1 && vm.uiState.value.layout.pages[0].items.size <= 2 }
            settle()
            test()
        }
    }

    protected fun waitFor(what: String, done: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 20_000
        while (!done()) {
            check(System.currentTimeMillis() < deadline) { "never happened: $what" }
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
    }

    /** Icons wobble for as long as edit mode lasts, so the clock moves by hand instead of waiting for rest. */
    protected fun settle() {
        rule.mainClock.autoAdvance = false
        repeat(20) {
            rule.mainClock.advanceTimeBy(100)
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(2)
        }
    }

    /** The neighbouring page is composed too and may show the same name. */
    protected fun onScreen(text: String): SemanticsNodeInteraction =
        rule.onNode(hasText(text) and SemanticsMatcher("on the screen") { it.positionInRoot.x in 0f..393.dpPx })

    protected fun page(number: Int, of: Int): SemanticsNodeInteraction =
        rule.onNode(hasContentDescription("Sayfa $number / $of", substring = true))

    protected fun swipeToNextPage() {
        rule.onRoot().performTouchInput { swipeLeft(startX = right * 0.9f, endX = right * 0.1f) }
        settle()
    }

    protected fun back() {
        scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        settle()
    }

    protected fun appOf(label: String) = vm.uiState.value.allApps.first { it.label == label }

    /** Saves what is on the screen, for a look at it. */
    protected fun picture(name: String) = scenario.onActivity {
        val view = it.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        val out = File("build/screenshots").apply { mkdirs() }
        File(out, "$name.png").outputStream().use { file -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, file) }
    }

    protected val Int.dpPx get() = this * 440 / 160f
}
