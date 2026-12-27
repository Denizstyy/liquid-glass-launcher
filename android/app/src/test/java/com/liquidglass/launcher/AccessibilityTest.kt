package com.liquidglass.launcher

import android.os.Looper
import android.os.SystemClock
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.liquidglass.launcher.data.apps.SearchResults
import com.liquidglass.launcher.data.notifications.LockNotification
import com.liquidglass.launcher.data.notifications.NotificationsState
import com.liquidglass.launcher.model.AppCategory
import com.liquidglass.launcher.model.AppInfo
import com.liquidglass.launcher.model.FolderItem
import com.liquidglass.launcher.model.LauncherSettings
import com.liquidglass.launcher.model.MotionLevel
import com.liquidglass.launcher.ui.components.FolderIconView
import com.liquidglass.launcher.ui.components.GlassPillButton
import com.liquidglass.launcher.ui.components.GlassSection
import com.liquidglass.launcher.ui.components.GlassSegmentedControl
import com.liquidglass.launcher.ui.components.GlassSliderRow
import com.liquidglass.launcher.ui.components.GlassSwitchRow
import com.liquidglass.launcher.ui.components.Glyph
import com.liquidglass.launcher.ui.components.LocalIconCache
import com.liquidglass.launcher.ui.components.LocalMotion
import com.liquidglass.launcher.ui.components.RemoveBadge
import com.liquidglass.launcher.ui.screens.home.HomeViewModel
import com.liquidglass.launcher.ui.screens.lock.LockScreen
import com.liquidglass.launcher.ui.screens.lock.LockScreenModel
import com.liquidglass.launcher.ui.screens.search.SpotlightSearchOverlay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** What a screen reader finds: every control has a name, says its state and works without a gesture. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w393dp-h868dp-440dpi")
class AccessibilityTest {

    @get:Rule val rule = createComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<LauncherApplication>()

    private fun show(content: @Composable () -> Unit) = rule.setContent {
        CompositionLocalProvider(
            LocalMotion provides MotionLevel.REDUCED,
            LocalIconCache provides app.container.iconCache,
            content = content,
        )
    }

    private fun fakeApp(label: String) =
        "com.example.${label.lowercase()}".let { pkg ->
            AppInfo(AppInfo.keyOf(pkg, "$pkg.Main"), pkg, "$pkg.Main", label, AppCategory.entries.first(), false, 0L, 0L)
        }

    @Test fun buttonsWithoutTextSayWhatTheyDo() {
        var pressed = 0
        show {
            Column {
                GlassPillButton(onClick = { pressed++ }, glyph = Glyph.Gear, contentDescription = "Ayarlar")
                RemoveBadge(onClick = { pressed++ }, name = "Saat")
            }
        }
        rule.onNodeWithContentDescription("Ayarlar").performSemanticsAction(SemanticsActions.OnClick)
        rule.onNodeWithContentDescription("Saat: kaldır").performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(2, pressed)
    }

    @Test fun aSwitchIsOneRowThatCanBeTappedAnywhere() {
        var on by mutableStateOf(false)
        show { GlassSwitchRow("Etiketler", on, { on = it }) }
        rule.onNodeWithText("Etiketler").assertIsOff().performClick()
        rule.onNodeWithText("Etiketler").assertIsOn()
    }

    @Test fun choicesAndSlidersSayTheirNameAndState() {
        show {
            Column {
                GlassSection("Görünüm") { GlassSegmentedControl(listOf("Açık", "Koyu"), 1, {}) }
                GlassSliderRow("Bulanıklık", 0.5f, {})
            }
        }
        rule.onNodeWithText("Koyu").assertIsSelected()
        rule.onNodeWithText("Açık").assertIsNotSelected()
        rule.onNode(hasContentDescription("Bulanıklık")).assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))
        rule.onNodeWithText("GÖRÜNÜM").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
    }

    @Test fun aFolderSaysItsNameAndSize() {
        val apps = listOf(fakeApp("Bir"), fakeApp("Iki"))
        show { FolderIconView(FolderItem("f", "Oyunlar", apps.map { it.key }), apps.associateBy { it.key }, 60.dp, showLabel = true) }
        rule.onNodeWithContentDescription("Oyunlar klasörü, 2 uygulama").assertExists()
    }

    @Test fun searchResultsOpenWithoutAGesture() {
        val best = fakeApp("Takvim")
        val other = fakeApp("Notlar")
        val opened = ArrayList<String>()
        val menus = ArrayList<String>()
        show {
            SpotlightSearchOverlay(
                progress = { 1f }, isOpen = true, query = "t", results = SearchResults("t", best, listOf(other)), iconSize = 60.dp,
                onQueryChange = {}, onSubmit = {}, onAppTap = { app, _ -> opened += app.label }, onAppLongPress = { menus += it.label },
                onWebSearch = {}, onStoreSearch = {}, onDismiss = {}, assistantEnabled = true,
            )
        }
        rule.onNodeWithText("Takvim").performSemanticsAction(SemanticsActions.OnClick)
        rule.onNodeWithContentDescription("Notlar").performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(listOf("Takvim", "Notlar"), opened)
        rule.onNodeWithContentDescription("Notlar").performSemanticsAction(SemanticsActions.OnLongClick)
        assertEquals(listOf("Notlar"), menus)
        rule.onNodeWithContentDescription("Aramayı temizle").assertExists()
        rule.onNodeWithContentDescription("Tini AI").assertExists()
        rule.onNode(hasSetTextAction()).assert(hasContentDescription("Ara"))
    }

    @Test fun theLockScreenOpensAndDismissesWithoutASwipe() {
        var unlocked = 0
        val dismissed = ArrayList<String>()
        val note = LockNotification(key = "k", packageName = "p", appLabel = "Mesaj", title = "Ayşe", text = "Selam", postTime = 0, redacted = false)
        show {
            LockScreen(
                model = LockScreenModel(
                    settings = LauncherSettings(), isUnlocked = false,
                    notifications = NotificationsState(connected = true, lockItems = listOf(note)),
                    media = null, appsByPackage = emptyMap(), torchAvailable = false, torchOn = false, preview = false,
                ),
                onUnlock = { unlocked++ }, onOpenNotification = {}, onDismissNotification = { dismissed += it },
                onPlayPause = {}, onNext = {}, onPrevious = {}, onOpenMedia = {}, onToggleTorch = {}, onCamera = {},
            )
        }
        val actions = rule.onNodeWithText("Ayşe").fetchSemanticsNode().config[SemanticsActions.CustomActions]
        rule.runOnIdle { actions.single { it.label == "Bildirimi sil" }.action() }
        assertEquals(listOf("k"), dismissed)
        rule.onNodeWithText("Kilidi açmak için yukarı kaydır").performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        assertEquals(1, unlocked)
    }
}

/** An endless animation redraws the whole screen on every frame, which costs battery and makes typing lag. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class QuietSearchTest {

    @Test fun searchStopsDrawingOnceItHasAppeared() {
        org.robolectric.shadows.ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var vm: HomeViewModel
            step(1_000)
            scenario.onActivity { activity ->
                vm = ViewModelProvider(activity, HomeViewModel.factory(activity.app().container))[HomeViewModel::class.java]
            }
            // Settings and apps are read off the main thread, in real time.
            repeat(200) {
                if (!vm.uiState.value.isReady) Thread.sleep(20)
                step(20)
            }
            // Outside onActivity: it waits for the looper to be idle, which an endless animation never allows.
            vm.updateSettings { it.copy(motionLevel = MotionLevel.RICH, assistantEnabled = true) }
            vm.openSearch()
            vm.onQueryChange("zzzz")
            try {
                var frames = 0
                repeat(20) {
                    Thread.sleep(10)
                    frames += step(50)
                }
                assertTrue("the card should move when it appears ($frames)", frames > 40)
                step(4_000)
                // A blinking cursor may still wake it twice a second.
                val late = step(2_000)
                assertTrue("search kept drawing: $late frames in 2 seconds", late <= 20)
            } finally {
                // Closing waits for the looper too, so a failure must not leave the animation running.
                vm.closeSearch()
                step(1_000)
            }
        }
    }

    private fun MainActivity.app() = application as LauncherApplication

    /** Runs [ms] of fake time and returns how many tasks that took: about one a frame while something moves. */
    private fun step(ms: Long): Int {
        val looper = shadowOf(Looper.getMainLooper())
        val target = SystemClock.uptimeMillis() + ms
        var tasks = 0
        while (tasks < 50_000) {
            val next = looper.nextScheduledTaskTime.toMillis()
            if (next == 0L || next > target) break
            looper.runOneTask()
            tasks++
        }
        val now = SystemClock.uptimeMillis()
        if (now < target) org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofMillis(target - now))
        return tasks
    }
}
