package com.liquidglass.launcher

import android.content.ComponentName
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.liquidglass.launcher.model.BuiltInWidgetType
import com.liquidglass.launcher.model.HomeItem
import com.liquidglass.launcher.ui.screens.home.DragPayload
import com.liquidglass.launcher.ui.screens.home.DragSource
import com.liquidglass.launcher.ui.screens.home.DropTarget
import com.liquidglass.launcher.ui.screens.home.HomeViewModel
import com.liquidglass.launcher.ui.screens.home.LayoutEngine
import com.liquidglass.launcher.ui.screens.home.Overlay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** Goes through the home screen the way a finger does, in the running launcher. */
@RunWith(RobolectricTestRunner::class)
class HomeFlowsTest : LauncherFlows() {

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
        val category = vm.uiState.value.library.categories.first { it.apps.size == 6 }.name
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
        val category = vm.uiState.value.library.categories.first { it.apps.size == 6 }.name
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

    /** One even layer: nothing behind the glass is blurred or bent. */
    @Test fun plainGlassComesWithTheBatterySaver() = launcher {
        val power = shadowOf(app.getSystemService(android.os.PowerManager::class.java))
        fun saver(on: Boolean) {
            power.setIsPowerSaveMode(on)
            app.sendBroadcast(android.content.Intent(android.os.PowerManager.ACTION_POWER_SAVE_MODE_CHANGED))
            settle()
        }
        vm.updateSettings { it.copy(backdropSource = com.liquidglass.launcher.model.BackdropSource.LIQUID_AURORA) }
        settle()
        saver(true)
        picture("glass-plain")
        vm.openSettings(com.liquidglass.launcher.data.search.SettingsSection.GLASS)
        settle()
        picture("settings-plain")
        back()
        saver(false)
        picture("glass-full-again")
        // Of the dock alone: the clock may move on meanwhile.
        fun dock(name: String): List<Int> {
            val bytes = java.io.File("build/screenshots/$name.png").readBytes()
            val all = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            val row = all.height - 60.dpPx.toInt()
            return (0 until all.width).map { all.getPixel(it, row) }
        }
        org.junit.Assert.assertNotEquals("the saver changes the glass", dock("glass-full-again"), dock("glass-plain"))
        vm.updateSettings { it.copy(plainGlass = com.liquidglass.launcher.model.PlainGlass.NEVER) }
        saver(true)
        picture("glass-never")
        assertEquals("off means off", dock("glass-full-again"), dock("glass-never"))
        saver(false)
    }

    @Test fun namesFollowTheirSettings() = launcher {
        listOf("Oyun 1", "Oyun 2", "Notlar").forEach { vm.addToHome(appOf(it).key) }
        settle()
        fun name() = rule.onAllNodesWithText("Notlar", useUnmergedTree = true).fetchSemanticsNodes().first().size.height
        val usual = name()
        vm.updateSettings { it.copy(labelScale = 1.4f, labelColor = com.liquidglass.launcher.model.LabelColor.DARK) }
        settle()
        picture("labels-large-dark")
        org.junit.Assert.assertTrue("$usual to ${name()}", name() > usual * 1.25f)
    }
}
