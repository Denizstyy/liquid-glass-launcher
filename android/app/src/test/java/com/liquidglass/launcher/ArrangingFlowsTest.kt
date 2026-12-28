package com.liquidglass.launcher

import com.liquidglass.launcher.model.appKeys
import com.liquidglass.launcher.data.notifications.LockVisibility
import com.liquidglass.launcher.data.notifications.RawNotification
import org.junit.Assert.assertFalse
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.SemanticsNodeInteraction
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

    @Test fun aPageIsPutIntoFoldersByCategory() = launcher {
        vm.resizeWidget(vm.uiState.value.layout.pages[0].items.first().id, 4, 2)
        (listOf("Notlar") + (1..4).map { "Oyun $it" }).forEach { vm.addToHome(appOf(it).key) }
        val before = vm.uiState.value.layout
        vm.openPages()
        settle()
        rule.onNode(hasContentDescription("1. sayfadaki uygulamaları kategorilerine göre klasörle")).performClick()
        settle()
        picture("pages-folders")
        val items = vm.uiState.value.layout.pages[0].items
        val folder = items.filterIsInstance<HomeItem.Folder>().single()
        assertEquals("Oyunlar", folder.folder.name)
        assertEquals((1..4).map { appOf("Oyun $it").key }.toSet(), folder.folder.appKeys.toSet())
        assertEquals("alone in its category", listOf(appOf("Notlar").key), items.filterIsInstance<HomeItem.App>().map { it.appKey })
        rule.onNodeWithText("Değişiklikleri geri al").performClick()
        settle()
        assertEquals(before.pages, vm.uiState.value.layout.pages)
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

    @Test fun whatWasTakenOffCanBePutBack() = launcher {
        vm.addToHome(appOf("Notlar").key)
        settle()
        val before = state.layout
        val item = before.pages[0].items.first { (it as? HomeItem.App)?.appKey == appOf("Notlar").key }
        vm.removeFromHome(item.id)
        settle()
        picture("undo")
        rule.onNodeWithText("“Notlar” kaldırıldı").assertExists()
        rule.onNodeWithText("Geri al").performTouchInput { down(center); up() }
        settle()
        assertEquals(before, state.layout)
        assertEquals(null, state.removed)

        // Its place is taken meanwhile: it lands beside it.
        vm.onDrop(DragPayload(item, DragSource.Page(0)), DropTarget.RemoveFromHome)
        vm.addToHome(appOf("Oyun 1").key)
        assertEquals(item.x to item.y, state.layout.pages[0].items.first { (it as? HomeItem.App)?.appKey == appOf("Oyun 1").key }.let { it.x to it.y })
        vm.undoRemoval()
        assertEquals(1, state.layout.pages[0].items.count { it.id == item.id })
        assertEquals(state.layout.pages[0].items.size, state.layout.pages[0].items.map { it.x to it.y }.toSet().size)

        // After a while the offer is gone.
        vm.removeFromHome(item.id)
        settle()
        rule.mainClock.advanceTimeBy(7_000)
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(7))
        waitFor("the offer to end") { state.removed == null }
        vm.undoRemoval()
        assertEquals(null, LayoutEngine.findItem(state.layout, item.id))
    }

    private fun idOf(label: String) = appOf(label).key.let { key -> (state.layout.pages.flatMap { it.items } + state.layout.dock).first { (it as? HomeItem.App)?.appKey == key }.id }
    private fun tap(node: SemanticsNodeInteraction) {
        node.performTouchInput { down(center); up() }
        settle()
    }

    @Test fun iconsArePickedTogether() = launcher {
        val names = listOf("Oyun 1", "Oyun 2", "Oyun 3", "Notlar")
        names.forEach { vm.addToHome(appOf(it).key) }
        settle()
        vm.enterJiggle()
        settle()
        val before = state.layout
        val place = checkNotNull(LayoutEngine.findItem(before, idOf("Oyun 2"))).let { it.x to it.y }
        tap(onScreen("Oyun 2"))
        // One is not a folder.
        tap(rule.onNodeWithText("Klasör"))
        assertEquals(before.pages[0], state.layout.pages[0])
        tap(onScreen("Oyun 1"))
        assertEquals(listOf(idOf("Oyun 2"), idOf("Oyun 1")), state.selected)
        picture("select")
        tap(rule.onNodeWithText("Klasör"))
        val folder = state.layout.pages[0].items.filterIsInstance<HomeItem.Folder>().single()
        assertEquals(listOf(appOf("Oyun 2").key, appOf("Oyun 1").key), folder.folder.appKeys)
        assertEquals(place, folder.x to folder.y)
        assertEquals(emptyList<String>(), state.selected)
        tap(rule.onNodeWithText("Geri al"))
        assertEquals(before.pages[0], state.layout.pages[0])

        // To the next page, which is empty, and off the home screen.
        tap(onScreen("Oyun 3"))
        tap(onScreen("Notlar"))
        val moving = state.selected
        vm.gatherSelected()
        assertEquals("already here", moving, state.selected)
        swipeToNextPage()
        tap(rule.onNodeWithText("Buraya taşı"))
        assertEquals(moving, state.layout.pages[1].items.map { it.id })
        assertEquals(listOf(0 to 0, 1 to 0), state.layout.pages[1].items.map { it.x to it.y })
        tap(onScreen("Notlar"))
        tap(rule.onNodeWithText("Kaldır"))
        assertEquals(1, state.layout.pages[1].items.size)
        assertTrue("still editing", state.isJiggleMode)

        // Back lets go of the picked ones first.
        tap(onScreen("Oyun 3"))
        back()
        assertTrue(state.isJiggleMode && state.selected.isEmpty())
        back()
        assertFalse(state.isJiggleMode)
    }

    @Test fun aBigFolderOpensItsAppsWithOneTap() = launcher {
        val folder = folderOf("Oyun 1", "Oyun 2", "Oyun 3", "Oyun 4", "Notlar")
        vm.addToHome(appOf("Oyun 5").key)
        vm.openFolder(folder.id)
        settle()
        picture("folder-open")
        tap(rule.onNodeWithText("Büyük klasör yap"))
        assertEquals(null, state.openFolderId)
        val big = checkNotNull(LayoutEngine.findFolder(state.layout, folder.id))
        assertEquals(2 to 2, big.spanX to big.spanY)
        picture("folder-big")
        generateSequence { org.robolectric.Shadows.shadowOf(app).nextStartedActivity }.count()
        tap(rule.onNode(androidx.compose.ui.test.hasContentDescription("Oyun 3") and androidx.compose.ui.test.SemanticsMatcher("here") { it.positionInRoot.x in 0f..393.dpPx }))
        assertEquals(appOf("Oyun 3").packageName, org.robolectric.Shadows.shadowOf(app).nextStartedActivity?.component?.packageName)
        assertEquals(null, state.openFolderId)
        // Its empty places open the folder, and an icon let go over it goes in.
        rule.onNode(androidx.compose.ui.test.hasContentDescription("klasörü, 5", substring = true)).performTouchInput { val p = Offset(width * 0.8f, height * 0.72f); down(p); up() }
        settle()
        assertEquals(folder.id, state.openFolderId)
        vm.closeFolder()
        settle()
        // Holding one of its icons holds the folder; letting go must not open the app.
        rule.onNode(androidx.compose.ui.test.hasContentDescription("Oyun 1") and androidx.compose.ui.test.SemanticsMatcher("here") { it.positionInRoot.x in 0f..393.dpPx }).performTouchInput { down(center) }
        settle()
        rule.onRoot().performTouchInput { up() }
        settle()
        assertTrue(state.isJiggleMode)
        assertEquals(null, org.robolectric.Shadows.shadowOf(app).nextStartedActivity)
        picture("folder-big-edit")
        vm.moveOutOfFolder(folder.id, appOf("Notlar").key)
        settle()
        picture("folder-big-four")
        tap(rule.onNode(androidx.compose.ui.test.hasContentDescription("klasörü, 4", substring = true)))
        tap(rule.onNodeWithText("Küçük klasör yap"))
        assertEquals(1, LayoutEngine.findFolder(state.layout, folder.id)?.spanX)
    }

    @Test fun pickedIconsAreDraggedTogether() = launcher {
        listOf("Oyun 1", "Oyun 2", "Oyun 3", "Notlar").forEach { vm.addToHome(appOf(it).key) }
        settle()
        vm.enterJiggle()
        settle()
        val before = state.layout
        val picked = listOf("Oyun 1", "Oyun 3", "Notlar").map(::idOf)
        fun pick() = listOf("Oyun 1", "Oyun 3", "Notlar").forEach { tap(onScreen(it)) }
        pick()
        // Held, and moved to the bottom of the page.
        drag("Oyun 3", Offset(0f, 240.dpPx)) { picture("drag-together") }
        settle()
        val moved = picked.map { id -> checkNotNull(LayoutEngine.findItem(state.layout, id)) }
        val lead = moved[1]
        assertTrue("it moved", lead.y > checkNotNull(LayoutEngine.findItem(before, picked[1])).y)
        assertTrue("the others are next to it", moved.all { kotlin.math.abs(it.x - lead.x) + kotlin.math.abs(it.y - lead.y) <= 2 })
        assertEquals("nothing was lost", before.pages.flatMap { it.items }.map { it.id }.toSet(), state.layout.pages.flatMap { it.items }.map { it.id }.toSet())
        assertEquals(emptyList<String>(), state.selected)
        tap(rule.onNodeWithText("Geri al"))
        assertEquals(before.pages[0], state.layout.pages[0])
    }

    @Test fun pickedIconsGoIntoTheSameFolder() {
        val grid = com.liquidglass.launcher.model.GridConfig(4, 6)
        val a = HomeItem.App("a", "ka", 0, 0)
        val b = HomeItem.App("b", "kb", 1, 0)
        val c = HomeItem.App("c", "kc", 2, 0)
        val other = HomeItem.App("d", "kd", 3, 3)
        val layout = com.liquidglass.launcher.model.LauncherLayout(pages = listOf(com.liquidglass.launcher.model.HomePage("p", listOf(a, b, c, other))))
        fun drop(target: DropTarget, vararg ids: String) =
            LayoutEngine.dropTogether(layout, DragPayload(a, DragSource.Page(0)), target, ids.toList(), grid) { "Ad" }
        val folder = drop(DropTarget.Cell(0, 3, 3, mergeWithId = "d"), "a", "b", "c")!!.pages[0].items.single() as HomeItem.Folder
        assertEquals(listOf("kd", "ka", "kb", "kc"), folder.folder.appKeys)
        assertEquals("onto one of themselves", listOf("kc", "ka", "kb"), drop(DropTarget.Cell(0, 2, 0, mergeWithId = "c"), "a", "b", "c")!!.pages[0].items.filterIsInstance<HomeItem.Folder>().single().folder.appKeys)
        assertEquals("one alone", null, drop(DropTarget.Cell(0, 0, 4), "a"))
        assertEquals("not picked", null, drop(DropTarget.Cell(0, 0, 4), "b", "c"))
        assertEquals("the dock takes one", null, drop(DropTarget.Dock(0), "a", "b"))
        assertEquals(4, drop(DropTarget.Cell(0, 0, 4), "a", "b", "c")!!.pages[0].items.size)
    }

    @Test fun theMenuShowsWhatTheAppPosted() = launcher {
        val notes = appOf("Notlar")
        fun raw(key: String, title: String, text: String, time: Long) =
            RawNotification(key, notes.packageName, "Notlar", title, text, time, null, false, false, false, true, LockVisibility.PRIVATE, null, null)
        val hub = app.container.notificationHub
        hub.publish((1..5).map { raw("$it", "Hatırlatma $it", "Ödevi teslim et", it.toLong()) }, emptyMap())
        vm.showAppActions(notes)
        settle()
        picture("menu-notifications")
        rule.onNodeWithText("Hatırlatma 5").assertExists()
        rule.onNodeWithText("Hatırlatma 2").assertDoesNotExist()
        hub.publish(emptyList(), emptyMap())
        settle()
        rule.onNodeWithText("Hatırlatma 5").assertDoesNotExist()
        hub.publish(listOf(raw("9", "Son", "", 9)), emptyMap())
        settle()
        tap(rule.onNodeWithText("Son"))
        assertEquals(com.liquidglass.launcher.ui.screens.home.Overlay.None, state.overlay)
        hub.publish(emptyList(), emptyMap())
    }

    /** "Bitti" drops the empty page kept at the end; that is no reason to refuse. */
    @Test fun whatWasMovedCanBeUndoneAfterEditMode() = launcher {
        listOf("Oyun 1", "Oyun 2").forEach { vm.addToHome(appOf(it).key) }
        settle()
        val before = state.layout
        vm.enterJiggle()
        settle()
        tap(onScreen("Oyun 1"))
        tap(onScreen("Oyun 2"))
        vm.folderFromSelected()
        vm.exitJiggle()
        settle()
        vm.undoRemoval()
        assertEquals(before, state.layout)
    }

    @Test fun aPageLeftEmptyFromTheMenuGoesAway() = launcher {
        vm.addToHome(appOf("Oyun 1").key)
        vm.addToHome(appOf("Notlar").key)
        settle()
        vm.enterJiggle()
        tap(onScreen("Notlar"))
        swipeToNextPage()
        vm.gatherSelected()
        vm.exitJiggle()
        settle()
        val before = state.layout
        assertEquals(2, before.pages.size)
        vm.removeFromHome(idOf("Notlar"))
        settle()
        assertEquals(1, state.layout.pages.size)
        vm.undoRemoval()
        settle()
        assertEquals(before, state.layout)
    }

    @Test fun aMessageIsAnsweredFromTheMenu() = launcher {
        val notes = appOf("Notlar")
        val buttons = listOf(
            com.liquidglass.launcher.data.notifications.NotificationButton(0, "Okundu", takesText = false, needsUnlock = false),
            com.liquidglass.launcher.data.notifications.NotificationButton(1, "Yanıtla", takesText = true, needsUnlock = false),
        )
        val hub = app.container.notificationHub
        hub.publish(listOf(RawNotification("1", notes.packageName, "Notlar", "Ayşe", "Neredesin?", 1, null, false, false, false, true, LockVisibility.PUBLIC, null, null, buttons)), emptyMap())
        vm.showAppActions(notes)
        settle()
        picture("menu-buttons")
        tap(rule.onNodeWithText("Yanıtla"))
        val ask = state.overlay as com.liquidglass.launcher.ui.screens.home.Overlay.Reply
        assertEquals(listOf("1", 1, "Ayşe"), listOf(ask.key, ask.button, ask.to))
        picture("reply")
        tap(rule.onNodeWithText("Gönder"))
        assertEquals("nothing to send yet", ask, state.overlay)
        vm.sendReply("Geliyorum")
        assertEquals(com.liquidglass.launcher.ui.screens.home.Overlay.None, state.overlay)
        hub.publish(emptyList(), emptyMap())
    }

    @Test fun aFolderCanBeColoured() = launcher {
        val folder = folderOf("Oyun 1", "Oyun 2", "Oyun 3")
        vm.openFolder(folder.id)
        settle()
        tap(rule.onNode(androidx.compose.ui.test.hasContentDescription("Kırmızı")))
        assertEquals(com.liquidglass.launcher.model.AccentColor.RED, LayoutEngine.findFolder(state.layout, folder.id)?.folder?.color)
        picture("folder-red-open")
        vm.closeFolder()
        settle()
        picture("folder-red")
        vm.openFolder(folder.id)
        settle()
        tap(rule.onNodeWithText("Renksiz"))
        assertEquals(null, LayoutEngine.findFolder(state.layout, folder.id)?.folder?.color)
    }

    @Test fun moreAppsAreChosenForAFolder() = launcher {
        vm.addToHome(appOf("Notlar").key)
        val folder = folderOf("Oyun 1", "Oyun 2")
        vm.openFolder(folder.id)
        settle()
        onScreen("Uygulama ekle").performClick()
        settle()
        assertEquals(Overlay.FolderApps(folder.id), state.overlay)
        onScreen("Oyun 3").performClick()
        onScreen("Notlar").performClick()
        settle()
        picture("folder-add")
        assertEquals("nothing before it is agreed to", listOf("Oyun 1", "Oyun 2"), namesIn(folder.id))
        onScreen("Ekle (2)").performClick()
        settle()
        assertEquals(setOf("Oyun 1", "Oyun 2", "Oyun 3", "Notlar"), namesIn(folder.id).toSet())
        assertEquals("the folder is still open", folder.id, state.openFolderId)
        picture("folder-added")
        val all = (state.layout.pages.flatMap { it.items } + state.layout.dock).flatMap { it.appKeys }
        assertEquals("each app is there once", all.distinct(), all)
    }
}
