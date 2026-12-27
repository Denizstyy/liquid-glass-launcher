package com.liquidglass.launcher

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.os.Looper
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.liquidglass.launcher.model.BuiltInWidgetType
import com.liquidglass.launcher.model.HomeItem
import com.liquidglass.launcher.model.MotionLevel
import com.liquidglass.launcher.ui.screens.home.DragPayload
import com.liquidglass.launcher.ui.screens.home.DragSource
import com.liquidglass.launcher.ui.screens.home.DropTarget
import com.liquidglass.launcher.ui.screens.home.HomeViewModel
import com.liquidglass.launcher.ui.screens.home.LayoutEngine
import com.liquidglass.launcher.ui.screens.home.Overlay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Goes through the home screen the way a finger does, in the running launcher. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w393dp-h868dp-440dpi")
class HomeFlowsTest {

    @get:Rule val rule = createEmptyComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<LauncherApplication>()
    private lateinit var vm: HomeViewModel
    private lateinit var scenario: ActivityScenario<MainActivity>

    /** Six games, so that their category has more than fits on its card, and one other app. */
    private val installed = (1..6).associate { "com.example.game$it" to "Oyun $it" } + ("com.example.notes" to "Notlar")

    private fun installFakeApps() {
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

    private fun launcher(test: () -> Unit) {
        installFakeApps()
        ActivityScenario.launch(MainActivity::class.java).use {
            scenario = it
            it.onActivity { a -> vm = ViewModelProvider(a, HomeViewModel.factory(app.container))[HomeViewModel::class.java] }
            waitFor("ready") { vm.uiState.value.isReady && vm.uiState.value.library.categories.isNotEmpty() }
            vm.updateSettings { s -> s.copy(motionLevel = MotionLevel.REDUCED, assistantEnabled = false) }
            // The layout is stored: an earlier test's pages would still be there.
            vm.resetLayout()
            waitFor("a fresh layout") { vm.uiState.value.layout.pages.size == 1 && vm.uiState.value.layout.pages[0].items.size <= 2 }
            settle()
            test()
        }
    }

    private fun waitFor(what: String, done: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 20_000
        while (!done()) {
            check(System.currentTimeMillis() < deadline) { "never happened: $what" }
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
    }

    /** Icons wobble for as long as edit mode lasts, so the clock moves by hand instead of waiting for rest. */
    private fun settle() {
        rule.mainClock.autoAdvance = false
        repeat(20) {
            rule.mainClock.advanceTimeBy(100)
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(2)
        }
    }

    /** The neighbouring page is composed too and may show the same name. */
    private fun onScreen(text: String): SemanticsNodeInteraction =
        rule.onNode(hasText(text) and SemanticsMatcher("on the screen") { it.positionInRoot.x in 0f..393.dpPx })

    private fun page(number: Int, of: Int): SemanticsNodeInteraction =
        rule.onNode(hasContentDescription("Sayfa $number / $of", substring = true))

    private fun swipeToNextPage() {
        rule.onRoot().performTouchInput { swipeLeft(startX = right * 0.9f, endX = right * 0.1f) }
        settle()
    }

    private fun back() {
        scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        settle()
    }

    private fun appOf(label: String) = vm.uiState.value.allApps.first { it.label == label }

    @Test fun finishingOnTheEmptyLastPageStaysOnTheHomeScreen() = launcher {
        vm.enterJiggle()
        vm.addBuiltInWidget(BuiltInWidgetType.MEDIA, 2, 2)
        val payload = vm.uiState.value.layout.pages[0].items.first()
        vm.onDragStarted(DragPayload(payload, DragSource.Page(0)))
        settle()
        swipeToNextPage()
        page(2, of = 3).assertExists()

        rule.onNodeWithText("Bitti").performClick()
        settle()
        page(1, of = 2).assertExists()
    }

    @Test fun aWidgetThatNeedsANewPageIsShownThere() = launcher {
        // Fills the first page; the last one goes to a second page.
        repeat(3) { vm.addBuiltInWidget(BuiltInWidgetType.BATTERY_SEARCH, 4, 2) }
        assertEquals(2, vm.uiState.value.layout.pages.size)
        settle()
        page(2, of = 3).assertExists()
    }

    @Test fun backClosesTheTopLayerBeforeTheCategory() = launcher {
        swipeToNextPage()
        page(2, of = 2).assertExists()
        val category = vm.uiState.value.library.categories.first { it.apps.size == 6 }.category.displayName
        // The small icons in the corner of the card open the whole category.
        onScreen(category).performTouchInput { click(Offset(centerX + 60.dpPx, -40.dpPx)) }
        settle()
        rule.onNodeWithText("Oyun 6").performTouchInput { longClick() }
        settle()
        assertTrue("${vm.uiState.value.overlay}", vm.uiState.value.overlay is Overlay.AppActions)

        back()
        assertEquals(Overlay.None, vm.uiState.value.overlay)
        rule.onNodeWithText("Oyun 6").assertIsDisplayed()
        back()
        rule.onAllNodesWithText("Oyun 6").assertCountEquals(0)
        page(2, of = 2).assertExists()
        back()
        page(1, of = 2).assertExists()
    }

    @Test fun leavingTheLibraryFoldsTheCategory() = launcher {
        swipeToNextPage()
        val category = vm.uiState.value.library.categories.first { it.apps.size == 6 }.category.displayName
        onScreen(category).performTouchInput { click(Offset(centerX + 60.dpPx, -40.dpPx)) }
        settle()
        rule.onNodeWithText("Oyun 6").assertIsDisplayed()
        vm.onHomePressed(alreadyOnHome = true)
        settle()
        page(1, of = 2).assertExists()
        swipeToNextPage()
        rule.onAllNodesWithText("Oyun 6").assertCountEquals(0)
    }

    @Test fun enterOpensTheAppEvenBeforeTheResultsArrive() = launcher {
        vm.openSearch()
        vm.onQueryChange("Notlar")
        vm.launchBestMatch()
        settle()
        assertEquals("com.example.notes", shadowOf(app).nextStartedActivity?.component?.packageName)
    }

    @Test fun openingSearchEndsEditMode() = launcher {
        vm.enterJiggle()
        settle()
        rule.onNodeWithText("Bitti").assertIsDisplayed()
        vm.openSearch()
        settle()
        rule.onAllNodesWithText("Bitti").assertCountEquals(0)
        assertFalse(vm.uiState.value.isJiggleMode)
    }

    @Test fun aWidgetWithButtonsCanBeMovedInEditMode() = launcher {
        vm.addBuiltInWidget(BuiltInWidgetType.BATTERY_SEARCH, 4, 2)
        vm.enterJiggle()
        settle()
        fun widget() = vm.uiState.value.layout.pages.flatMap { it.items }.first { it is HomeItem.BuiltInWidget && it.type == BuiltInWidgetType.BATTERY_SEARCH }
        val before = widget().y

        rule.onNodeWithText("Ara", useUnmergedTree = true).performClick()
        settle()
        assertEquals("a button inside worked in edit mode", Overlay.None, vm.uiState.value.overlay)

        rule.onNodeWithText("Ara", useUnmergedTree = true).performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(0f, 20.dpPx)) }
            up()
        }
        settle()
        assertTrue("still in row $before", widget().y > before)
    }

    @Test fun aLongPressInAFolderKeepsTheAppThere() = launcher {
        val keys = listOf("Oyun 1", "Oyun 2").map { appOf(it).key }
        keys.forEach(vm::addToHome)
        val (first, second) = keys.map { key -> vm.uiState.value.layout.pages[0].items.first { (it as? HomeItem.App)?.appKey == key } }
        vm.onDrop(
            DragPayload(first, DragSource.Page(0)),
            DropTarget.Cell(0, second.x, second.y, mergeWithId = second.id),
        )
        val folder = vm.uiState.value.layout.pages[0].items.filterIsInstance<HomeItem.Folder>().single()
        vm.openFolder(folder.id)
        settle()
        rule.onNodeWithText("Oyun 1").performTouchInput { longClick() }
        settle()
        assertNotNull("the folder fell apart", LayoutEngine.findFolder(vm.uiState.value.layout, folder.id))
        val menu = vm.uiState.value.overlay as? Overlay.AppActions
        assertEquals("the menu of the held app", keys[0], menu?.appKey)
        assertEquals("the folder closed", folder.id, vm.uiState.value.openFolderId)
    }

    @Test fun aWidgetSetUpWhileTheLauncherWasGoneIsKept() {
        installFakeApps()
        val fresh = HomeViewModel(app.container)
        // Android delivers the answer of the setup screen before the stored layout is read.
        fresh.onAndroidWidgetReady(4242, ComponentName("com.example.notes", "com.example.notes.Widget"), 2, 2, page = 0)
        waitFor("ready") { fresh.uiState.value.isReady }
        waitFor("the widget") { 4242 in LayoutEngine.widgetIds(fresh.uiState.value.layout) }
    }

    private val Int.dpPx get() = this * 440 / 160f
}
