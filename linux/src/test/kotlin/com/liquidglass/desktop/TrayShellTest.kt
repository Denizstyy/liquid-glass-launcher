package com.liquidglass.desktop

import com.liquidglass.desktop.data.JsonFileStore
import com.liquidglass.desktop.state.LauncherViewModel
import com.liquidglass.desktop.state.ShellPopup
import com.liquidglass.desktop.state.ShellViewModel
import com.liquidglass.desktop.tray.TrayItem
import com.liquidglass.desktop.tray.TrayMenuEntry
import com.liquidglass.desktop.tray.TrayService
import com.liquidglass.desktop.ui.shell.trayMenuHeight
import com.liquidglass.desktop.wm.WindowSnapshot
import com.liquidglass.desktop.wm.WindowSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.image.BufferedImage
import java.nio.file.Files

/** What clicks on tray icons and menu lines do; everything runs at once on the test's thread. */
class TrayShellTest {

    private class FakeTray : TrayService {
        override val items = MutableStateFlow(listOf(TrayItem("a", "A", null, hasMenu = true), TrayItem("b", "B", null)))
        override val menuChanges = MutableSharedFlow<String>(extraBufferCapacity = 4)
        val calls = ArrayList<String>()
        var activatable = true
        var root = TrayMenuEntry(
            0,
            children = listOf(
                TrayMenuEntry(1, "Aç"),
                TrayMenuEntry(2, "Durum", submenu = true, children = listOf(TrayMenuEntry(3, "Uzakta"))),
                TrayMenuEntry(4, "Kapalı", enabled = false),
            ),
        )

        override fun start(scope: CoroutineScope): Job = Job()
        override suspend fun activate(key: String, x: Int, y: Int): Boolean = activatable.also { calls += "activate $key $x $y" }
        override suspend fun secondaryActivate(key: String, x: Int, y: Int) { calls += "secondary $key" }
        override suspend fun contextMenu(key: String, x: Int, y: Int) { calls += "context $key" }
        override suspend fun menu(key: String, opening: Int?): TrayMenuEntry? {
            calls += "menu $key $opening"
            return root.takeIf { key == "a" }
        }
        override suspend fun menuClicked(key: String, entry: Int) { calls += "clicked $key $entry" }
    }

    private object NoWindows : WindowSource {
        override fun managerName(): String? = null
        override fun snapshot() = WindowSnapshot(emptyList(), 0, 0, 1, false)
        override fun icon(id: Long, size: Int): BufferedImage? = null
        override fun activate(id: Long) = Unit
        override fun minimize(id: Long) = Unit
        override fun close(id: Long) = Unit
        override fun switchDesktop(index: Int) = Unit
        override fun setShowingDesktop(show: Boolean) = Unit
    }

    private val dir = Files.createTempDirectory("lgl-shell").toFile()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val tray = FakeTray()
    private val vm = ShellViewModel(
        scope, NoWindows, LauncherViewModel(scope, store = JsonFileStore(dir), startVisible = false), io = Dispatchers.Unconfined, desktopDir = dir, tray = tray,
    ).also { it.startTray() }

    @After fun end() {
        scope.cancel()
        dir.deleteRecursively()
    }

    private val popup get() = vm.state.value.popup

    @Test fun iconsReachThePanel() {
        assertEquals(listOf("a", "b"), vm.state.value.trayItems.map { it.key })
        tray.items.value = emptyList()
        assertTrue(vm.state.value.trayItems.isEmpty())
    }

    @Test fun leftClickActivates() {
        vm.onTrayClick("a", 7, 8)
        assertEquals(listOf("activate a 7 8"), tray.calls)
        assertNull(popup)
    }

    @Test fun leftClickOpensTheMenuWhenThatIsAllThereIs() {
        tray.activatable = false
        vm.onTrayClick("a", 0, 0)
        assertEquals(ShellPopup.TrayMenu("a"), popup)
        vm.closePopup()
        tray.calls.clear()
        tray.items.value = listOf(TrayItem("a", "A", null, hasMenu = true, menuOnly = true))
        vm.onTrayClick("a", 0, 0)
        assertEquals(ShellPopup.TrayMenu("a"), popup)
        assertEquals(listOf("menu a 0"), tray.calls)
    }

    @Test fun rightClickOpensTheMenuAndClosesItAgain() {
        vm.onTrayMenu("a", 0, 0)
        assertEquals(ShellPopup.TrayMenu("a"), popup)
        assertEquals(tray.root, vm.state.value.trayMenu)
        vm.onTrayMenu("a", 0, 0)
        assertNull(popup)
    }

    /** The click on the icon first takes the focus from the menu, which closes it. */
    @Test fun rightClickAfterLosingFocusDoesNotReopen() {
        vm.onTrayMenu("a", 0, 0)
        vm.dismissPopup(popup!!)
        vm.onTrayMenu("a", 0, 0)
        assertNull(popup)
    }

    @Test fun withoutAMenuTheApplicationIsAsked() {
        vm.onTrayMenu("b", 0, 0)
        assertNull(popup)
        assertEquals(listOf("context b"), tray.calls)
    }

    @Test fun choosingALineClosesTheMenu() {
        vm.onTrayMenu("a", 0, 0)
        vm.onTrayMenuEntry(4)
        assertEquals(ShellPopup.TrayMenu("a"), popup)
        vm.onTrayMenuEntry(1)
        assertNull(popup)
        assertEquals("clicked a 1", tray.calls.last())
    }

    @Test fun submenusOpenAndGoBack() {
        vm.onTrayMenu("a", 0, 0)
        vm.onTrayMenuEntry(2)
        assertEquals(ShellPopup.TrayMenu("a", listOf(2)), popup)
        assertEquals("menu a 2", tray.calls.last())
        vm.trayMenuBack()
        assertEquals(ShellPopup.TrayMenu("a"), popup)
        vm.onTrayMenuEntry(2)
        vm.onTrayMenuEntry(3)
        assertEquals("clicked a 3", tray.calls.last())
    }

    @Test fun openMenuFollowsTheApplication() {
        vm.onTrayMenu("a", 0, 0)
        vm.onTrayMenuEntry(2)
        tray.root = TrayMenuEntry(0, children = listOf(TrayMenuEntry(9, "Yeni")))
        tray.calls.clear()
        tray.menuChanges.tryEmit("a")
        // Announcing the menu again could make the application change it again, forever.
        assertEquals(listOf("menu a null"), tray.calls)
        assertEquals("Yeni", vm.state.value.trayMenu!!.children.single().label)
        assertEquals(ShellPopup.TrayMenu("a"), popup)
        tray.items.value = emptyList()
        assertNull(popup)
    }

    @Test fun menuHeightCountsItsLines() {
        val one = trayMenuHeight(listOf(TrayMenuEntry(1, "A")))
        assertEquals(one + 38, trayMenuHeight(listOf(TrayMenuEntry(1, "A"), TrayMenuEntry(2, "B"))))
        assertEquals(one + 13, trayMenuHeight(listOf(TrayMenuEntry(1, "A"), TrayMenuEntry(2, separator = true))))
    }
}
