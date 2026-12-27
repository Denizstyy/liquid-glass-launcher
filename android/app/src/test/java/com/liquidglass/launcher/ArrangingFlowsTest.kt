package com.liquidglass.launcher

import com.liquidglass.launcher.ui.screens.home.Overlay
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import com.liquidglass.launcher.model.DockStyle
import com.liquidglass.launcher.model.HomeItem
import com.liquidglass.launcher.ui.screens.home.DragPayload
import com.liquidglass.launcher.ui.screens.home.DragSource
import com.liquidglass.launcher.ui.screens.home.DropTarget
import com.liquidglass.launcher.ui.screens.home.LayoutEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Folders, the dock and swiping up, in the running launcher. */
@RunWith(RobolectricTestRunner::class)
class ArrangingFlowsTest : LauncherFlows() {

    private val state get() = vm.uiState.value

    private fun folderOf(vararg labels: String): HomeItem.Folder {
        val keys = labels.map { appOf(it).key }
        keys.forEach(vm::addToHome)
        fun item(key: String) = state.layout.pages[0].items.first { (it as? HomeItem.App)?.appKey == key }
        val first = item(keys[0])
        keys.drop(1).forEach { key ->
            val target = LayoutEngine.itemAt(state.layout.pages[0].items, first.x, first.y)!!
            vm.onDrop(DragPayload(item(key), DragSource.Page(0)), DropTarget.Cell(0, first.x, first.y, mergeWithId = target.id))
        }
        return state.layout.pages[0].items.filterIsInstance<HomeItem.Folder>().single()
    }

    private fun namesIn(id: String) = LayoutEngine.findFolder(state.layout, id)!!.folder.appKeys.map { state.apps.getValue(it).label }

    /** Holds [label] and moves it by [by], in steps so that the drag layer sees it on the way. */
    private fun drag(label: String, by: Offset, midway: () -> Unit = {}) {
        rule.onNodeWithText(label).performTouchInput { down(center) }
        settle()
        repeat(5) {
            rule.onRoot().performTouchInput { moveBy(by / 5f) }
            rule.mainClock.advanceTimeBy(50)
        }
        settle()
        midway()
        rule.onRoot().performTouchInput { up() }
        settle()
    }

    @Test fun anAppInAFolderHasItsMenuWithoutBeingHeld() = launcher {
        val folder = folderOf("Oyun 1", "Oyun 2")
        vm.openFolder(folder.id)
        settle()
        rule.onNodeWithText("Oyun 1").performSemanticsAction(SemanticsActions.OnLongClick)
        settle()
        assertEquals(Overlay.AppActions(appOf("Oyun 1").key, folderId = folder.id), state.overlay)
    }

    @Test fun appsChangePlacesInsideAFolder() = launcher {
        val folder = folderOf("Oyun 1", "Oyun 2", "Oyun 3", "Oyun 4")
        vm.openFolder(folder.id)
        settle()
        assertEquals(listOf("Oyun 1", "Oyun 2", "Oyun 3", "Oyun 4"), namesIn(folder.id))
        drag("Oyun 1", Offset(210.dpPx, 0f)) { picture("folder-arranging") }
        assertEquals(listOf("Oyun 2", "Oyun 3", "Oyun 1", "Oyun 4"), namesIn(folder.id))
        assertEquals("the folder stays open", folder.id, state.openFolderId)
        assertTrue(state.isJiggleMode)

        // Past the last app: to the end.
        drag("Oyun 2", Offset(200.dpPx, 100.dpPx))
        assertEquals("Oyun 2", namesIn(folder.id).last())
    }

    @Test fun anAppDraggedOutOfItsFolderLandsOnThePage() = launcher {
        val folder = folderOf("Oyun 1", "Oyun 2", "Oyun 3")
        vm.openFolder(folder.id)
        settle()
        drag("Oyun 1", Offset(100.dpPx, 190.dpPx)) { assertEquals("the folder is out of the way", null, state.openFolderId) }
        assertEquals(listOf("Oyun 2", "Oyun 3"), namesIn(folder.id))
        val key = appOf("Oyun 1").key
        assertTrue(state.layout.pages[0].items.any { (it as? HomeItem.App)?.appKey == key })
    }

    @Test fun swipingUpOpensTheAppLibrary() = launcher {
        vm.updateSettings { it.copy(swipeUpLibrary = false) }
        settle()
        rule.onRoot().performTouchInput { swipeUp(startY = height * 0.7f, endY = height * 0.3f) }
        settle()
        page(1, of = 2).assertExists()

        vm.updateSettings { it.copy(swipeUpLibrary = true) }
        settle()
        rule.onRoot().performTouchInput { swipeUp(startY = height * 0.7f, endY = height * 0.3f) }
        settle()
        rule.onNodeWithText("Uygulama Kütüphanesi").assertExists()
        page(2, of = 2).assertExists()
        // The library's own scrolling is left alone.
        rule.onRoot().performTouchInput { swipeUp(startY = height * 0.7f, endY = height * 0.3f) }
        settle()
        page(2, of = 2).assertExists()
    }

    @Test fun theDockComesInThreeLooks() = launcher {
        for (label in listOf("Notlar", "Oyun 1")) {
            vm.addToDock(com.liquidglass.launcher.ui.screens.home.Overlay.AppActions(appOf(label).key))
        }
        for (style in DockStyle.entries) {
            vm.updateSettings { it.copy(dockStyle = style, dockIconScale = 1.15f) }
            settle()
            picture("dock-${style.name.lowercase()}")
        }
    }
}
