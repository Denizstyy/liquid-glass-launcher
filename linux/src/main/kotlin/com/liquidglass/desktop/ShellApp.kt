package com.liquidglass.desktop

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.window.ApplicationScope
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.window.Window
import com.liquidglass.code.CodeSuggestion
import com.liquidglass.desktop.system.AppExit
import com.liquidglass.desktop.desktop.DiscreteGpu
import com.liquidglass.desktop.desktop.IconResolver
import com.liquidglass.desktop.dock.DockDrop
import com.liquidglass.desktop.dock.DockGeometry
import com.liquidglass.desktop.dock.LabwcMargin
import com.liquidglass.desktop.dock.UserFolders
import com.liquidglass.desktop.model.DesktopAction
import com.liquidglass.desktop.model.DesktopApp
import com.liquidglass.desktop.state.DesktopItem
import com.liquidglass.desktop.state.LauncherViewModel
import com.liquidglass.desktop.state.PanelEntry
import com.liquidglass.desktop.state.PowerAction
import com.liquidglass.desktop.state.ShellEvent
import com.liquidglass.desktop.state.ShellPopup
import com.liquidglass.desktop.state.ShellViewModel
import com.liquidglass.desktop.ui.GlassPalette
import com.liquidglass.desktop.ui.LocalGlassIntensity
import com.liquidglass.desktop.ui.LocalIconResolver
import com.liquidglass.desktop.ui.LocalPalette
import com.liquidglass.desktop.ui.LocalRootSize
import com.liquidglass.desktop.ui.LocalWallpaper
import com.liquidglass.desktop.ui.LocalWindowOrigin
import com.liquidglass.desktop.ui.shell.AppsMenuContent
import com.liquidglass.desktop.ui.shell.CalendarContent
import com.liquidglass.desktop.ui.shell.DOCK_PEEK
import com.liquidglass.desktop.ui.shell.DockSlide
import com.liquidglass.desktop.ui.shell.DriveMenuContent
import com.liquidglass.desktop.ui.shell.PLACE_MENU_HEIGHT
import com.liquidglass.desktop.ui.shell.TaskMenuExtras
import com.liquidglass.desktop.ui.shell.TipContent
import com.liquidglass.desktop.ui.shell.TrashMenuContent
import com.liquidglass.desktop.ui.shell.LocalPopupRounded
import androidx.compose.ui.graphics.toArgb
import com.liquidglass.desktop.ui.shell.DesktopMenuActions
import com.liquidglass.desktop.ui.shell.DesktopMenuContent
import com.liquidglass.desktop.ui.shell.DesktopActions
import com.liquidglass.desktop.ui.shell.ShellDesktop
import com.liquidglass.desktop.ui.shell.PanelActions
import com.liquidglass.desktop.ui.shell.PowerContent
import com.liquidglass.desktop.ui.shell.QuickSettingsActions
import com.liquidglass.desktop.ui.shell.QuickSettingsContent
import com.liquidglass.desktop.ui.shell.ShellPanel
import com.liquidglass.desktop.ui.shell.TaskMenuActions
import com.liquidglass.desktop.ui.shell.TaskMenuContent
import com.liquidglass.desktop.ui.shell.ToastContent
import com.liquidglass.desktop.ui.shell.TrayMenuContent
import com.liquidglass.desktop.ui.shell.taskMenuHeight
import com.liquidglass.desktop.ui.shell.trayMenuHeight
import com.liquidglass.desktop.wayland.WaylandConnection
import com.liquidglass.desktop.x11.X11Bridge
import com.sun.jna.Native
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.awt.Dimension
import java.awt.GraphicsEnvironment
import java.awt.Rectangle
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent

/** Depth of the dock with the default settings. */
const val PANEL_HEIGHT = 54

/** Screen geometry in AWT user-space units, plus the HiDPI scale to reach device pixels. */
data class ScreenGeometry(val bounds: Rectangle, val scale: Double) {
    val widthPx: Int get() = (bounds.width * scale).toInt()
    val heightPx: Int get() = (bounds.height * scale).toInt()

    /** [area] in device pixels. */
    fun toPx(area: Rectangle) = Rectangle((area.x * scale).toInt(), (area.y * scale).toInt(), (area.width * scale).toInt(), (area.height * scale).toInt())

    companion object {
        fun others(): List<Rectangle> {
            val ge = GraphicsEnvironment.getLocalGraphicsEnvironment()
            return ge.screenDevices.filter { it != ge.defaultScreenDevice }.map { it.defaultConfiguration.bounds }
        }

        fun current(): ScreenGeometry {
            val gc = GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice.defaultConfiguration
            return ScreenGeometry(gc.bounds, gc.defaultTransform.scaleX)
        }
    }
}

/**
 * The desktop shell windows around the launcher: desktop layer, bottom panel, popups and toasts.
 * All of them read the launcher's settings (theme, glass, wallpaper) so the session looks as one.
 */
@Composable
fun ApplicationScope.ShellApp(launcherVm: LauncherViewModel, shellVm: ShellViewModel, x11: X11Bridge, resolver: IconResolver) {
    val launcher by launcherVm.state.collectAsState()
    val shell by shellVm.state.collectAsState()
    // The dock's place is a setting, and labwc can miss a move while it is still showing a window.
    if (!launcher.settingsRead) return
    var screen by remember { mutableStateOf(ScreenGeometry.current()) }
    var otherScreens by remember { mutableStateOf(ScreenGeometry.others()) }
    LaunchedEffect(Unit) {
        // Resolution changes and monitor hot-plugs: follow the primary screen.
        while (true) {
            delay(2_000)
            val now = ScreenGeometry.current()
            if (now != screen) screen = now
            val rest = ScreenGeometry.others()
            if (rest != otherScreens) otherScreens = rest
        }
    }
    val palette = GlassPalette.of(launcher.settings)
    var toast by remember { mutableStateOf<String?>(null) }
    /** Where the open popup belongs along the dock, from its start. */
    var popupAnchor by remember { mutableStateOf(0) }
    val dock = launcher.settings.dock
    val geometry = DockGeometry(screen.bounds, dock.position, dock.thickness)
    // Past an edge shared with another monitor the dock would show up there, so it stays.
    val hides = dock.hides && !geometry.edgeShared(otherScreens)
    var tip by remember { mutableStateOf<Tip?>(null) }
    var desktopMenuAt by remember { mutableStateOf(Offset.Zero) }

    LaunchedEffect(Unit) {
        shellVm.events.collect { event ->
            when (event) {
                is ShellEvent.Message -> toast = event.text
                ShellEvent.Logout -> AppExit.exit(0)
            }
        }
    }
    LaunchedEffect(launcher.visible) {
        if (launcher.visible) shellVm.focusLauncherWindow()
    }
    LaunchedEffect(toast) {
        if (toast != null) {
            delay(4_000)
            toast = null
        }
    }

    val rootPx = IntSize(screen.widthPx, screen.heightPx)
    // Rounded popups need per-pixel translucency, which only works under a compositor; under
    // Wayland the compositor blends XWayland windows itself.
    val translucentPopups = remember {
        (x11.compositing() || WaylandConnection.socketPath() != null) && GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice
            .isWindowTranslucencySupported(java.awt.GraphicsDevice.WindowTranslucency.PERPIXEL_TRANSLUCENT)
    }

    @Composable
    fun Themed(originPx: Offset, content: @Composable () -> Unit) {
        MaterialTheme(colorScheme = if (palette.dark) darkColorScheme() else lightColorScheme()) {
            CompositionLocalProvider(
                LocalPalette provides palette,
                com.liquidglass.desktop.ui.LocalMotion provides launcher.settings.motion,
                LocalGlassIntensity provides launcher.settings.glassIntensity,
                LocalWallpaper provides launcher.shownWallpaper,
                LocalRootSize provides rootPx,
                LocalWindowOrigin provides originPx,
                LocalIconResolver provides resolver,
                LocalPopupRounded provides translucentPopups,
                content = content,
            )
        }
    }

    val currentScreen by rememberUpdatedState(screen)
    val currentGeometry by rememberUpdatedState(geometry)

    // ---------------------------------------------------------------- desktop
    // The desktop stops at the dock. Under XWayland a full-screen desktop window would sit
    // under the dock in X's own stacking order, and once raised it could take its clicks. A dock
    // that hides leaves only the strip that calls it back, and is raised when it returns.
    val desktopBounds = geometry.rest(if (hides) DOCK_PEEK else dock.thickness)
    val currentDesktop by rememberUpdatedState(desktopBounds)
    Window(
        create = {
            ComposeWindow().apply {
                title = "Liquid Glass Masaüstü"
                isUndecorated = true
                bounds = desktopBounds
                addNotify()
                x11.makeDesktop(Native.getWindowID(this))
            }
        },
        dispose = ComposeWindow::dispose,
    ) {
        LaunchedEffect(desktopBounds) {
            if (window.bounds != desktopBounds) window.bounds = desktopBounds
        }
        LaunchedEffect(Unit) {
            delay(500)
            val id = Native.getWindowID(window)
            if (x11.atom("_NET_WM_WINDOW_TYPE_DESKTOP").toLong() !in x11.atomNames(id, "_NET_WM_WINDOW_TYPE")) {
                x11.makeDesktop(id)
                x11.remap(id)
            }
        }
        Themed(Offset((desktopBounds.x - screen.bounds.x) * screen.scale.toFloat(), 0f)) {
            ShellDesktop(
                launcher = launcher,
                items = shell.desktopItems,
                actions = remember(shellVm, launcherVm) {
                    object : DesktopActions {
                        override fun open(item: DesktopItem) = shellVm.openDesktopItem(item)
                        override fun launch(app: DesktopApp) = launcherVm.launch(app)
                        override fun openMenu(at: Offset) {
                            desktopMenuAt = Offset(at.x / currentScreen.scale.toFloat() + currentDesktop.x - currentScreen.bounds.x, at.y / currentScreen.scale.toFloat())
                            shellVm.openPopup(ShellPopup.DesktopMenu)
                        }
                        override fun onBackgroundClick() = shellVm.closePopup()
                        override fun enterCodeMode() {
                            shellVm.closePopup()
                            launcherVm.enterCodeMode()
                        }
                        override fun exitCodeMode() = launcherVm.exitCodeMode()
                        override fun openSuggestion(tool: CodeSuggestion) = shellVm.openSuggestion(tool)
                    }
                },
            )
        }
    }

    // ------------------------------------------------------------------ panel
    val currentDock by rememberUpdatedState(dock)
    fun ComposeWindow.markDock() {
        val reserved = geometry.shown.takeIf { !hides && dock.reserveSpace }
        x11.makeDock(Native.getWindowID(this), dock.position, reserved?.let(screen::toPx), screen.toPx(screen.bounds))
    }
    val panelActions = remember(shellVm, launcherVm) {
        object : PanelActions {
            override fun openAssistant() {
                shellVm.closePopup()
                launcherVm.show(focusSearch = false)
                launcherVm.askAssistant(null)
            }

            override fun toggleLauncher() {
                shellVm.closePopup()
                launcherVm.toggle()
            }
            override fun onEntryClick(key: String, middle: Boolean, shift: Boolean) {
                if (launcherVm.state.value.visible) launcherVm.hide()
                tip = null
                shellVm.onEntryClick(key, middle, shift)
            }
            override fun onEntryMenu(key: String, area: Rect) = menu(ShellPopup.TaskMenu(key), area)
            override fun onTrashMenu(area: Rect) = menu(ShellPopup.TrashMenu(), area)
            override fun onDriveMenu(uri: String, area: Rect) = menu(ShellPopup.DriveMenu(uri), area)
            override fun onLauncherMenu(area: Rect) = menu(ShellPopup.AppsMenu, area)
            override fun openPopup(popup: ShellPopup, end: Float) {
                popupAnchor = (end / currentScreen.scale).toInt()
                shellVm.openPopup(popup)
            }
            override fun onEntryScroll(key: String, direction: Int) = shellVm.onEntryScroll(key, direction)
            override fun onDrop(drop: DockDrop) = shellVm.onDockDrop(drop)
            override fun onItemsDropped(key: String, items: List<String>) = shellVm.dropOn(key, items)
            override fun onHoldOver(key: String) = shellVm.raiseForDrop(key)
            override fun onTip(text: String?, area: Rect) {
                tip = text?.takeIf { shellVm.state.value.popup == null }?.let { Tip(it, middle(area)) }
            }
            override fun openTrash() = shellVm.openTrash()
            override fun throwAway(files: List<String>) = shellVm.throwAway(files)
            override fun openDrive(uri: String) = shellVm.openDrive(uri)

            private fun menu(popup: ShellPopup, area: Rect) {
                tip = null
                popupAnchor = middle(area)
                shellVm.openPopup(popup)
            }

            private fun middle(area: Rect): Int =
                ((if (currentDock.position.vertical) area.center.y else area.center.x) / currentScreen.scale).toInt()
            override fun switchDesktop(index: Int) {
                shellVm.switchDesktop(index)
            }
            override fun toggleShowDesktop() = shellVm.toggleShowDesktop()
            override fun onTrayClick(key: String, x: Float, y: Float) = tray(x, y) { sx, sy -> shellVm.onTrayClick(key, sx, sy) }
            override fun onTrayMiddleClick(key: String, x: Float, y: Float) = tray(x, y) { sx, sy -> shellVm.onTrayMiddleClick(key, sx, sy) }
            override fun onTrayMenu(key: String, x: Float, y: Float) = tray(x, y) { sx, sy -> shellVm.onTrayMenu(key, sx, sy) }

            /** Applications expect screen pixels; the panel knows its own. */
            private fun tray(x: Float, y: Float, action: (Int, Int) -> Unit) {
                popupAnchor = ((if (currentDock.position.vertical) y else x) / currentScreen.scale).toInt()
                val at = currentScreen.toPx(currentGeometry.shown)
                action(at.x + x.toInt(), at.y + y.toInt())
            }
        }
    }
    Window(
        create = {
            ComposeWindow().apply {
                title = "Liquid Glass Panel"
                isUndecorated = true
                isAlwaysOnTop = true
                focusableWindowState = false
                isAutoRequestFocus = false
                // labwc makes windows that name no smallest size at least 100 pixels wide.
                minimumSize = Dimension(1, 1)
                bounds = geometry.shown
                addNotify()
                markDock()
            }
        },
        dispose = ComposeWindow::dispose,
    ) {
        var hovered by remember { mutableStateOf(false) }
        DisposableEffect(window) {
            // From AWT: Compose does not report a pointer that arrives while only the edge is on screen.
            val listener = Hovering { hovered = it }
            window.addMouseListener(listener)
            onDispose { window.removeMouseListener(listener) }
        }
        val margin = remember { LabwcMargin() }
        LaunchedEffect(geometry, screen, hides, dock.reserveSpace) {
            window.markDock()
            withContext(Dispatchers.IO) { margin.set(dock.position, if (hides || !dock.reserveSpace) 0 else dock.thickness) }
        }
        DockSlide(
            geometry, dock,
            away = hides && shell.dockCovered,
            held = hovered || shell.numbers || shell.popup.let { it != null && it != ShellPopup.DesktopMenu },
            move = { if (window.bounds != it) window.bounds = it },
            onShown = { x11.raise(Native.getWindowID(window)) },
        )
        LaunchedEffect(Unit) {
            // Some toolkits rewrite the window type when mapping; check and map again if so.
            delay(600)
            val id = Native.getWindowID(window)
            val dock = x11.atom("_NET_WM_WINDOW_TYPE_DOCK").toLong()
            if (dock !in x11.atomNames(id, "_NET_WM_WINDOW_TYPE")) {
                window.markDock()
                x11.remap(id)
            }
        }
        val origin = screen.toPx(geometry.shown)
        Themed(Offset((origin.x - screen.bounds.x * screen.scale).toFloat(), (origin.y - screen.bounds.y * screen.scale).toFloat())) {
            ShellPanel(shell, launcher.visible, launcher.battery, panelActions, assistantEnabled = launcher.assistantAvailable, dock = dock)
        }
    }

    // ----------------------------------------------------------------- popups
    val popup = shell.popup
    if (popup != null) {
        val (w, h) = when (popup) {
            ShellPopup.QuickSettings -> 360 to 28 + 44 + 14 + (if (shell.volume != null) 64 else 36) +
                (if (shell.brightness != null) 70 else 0) + (if (launcher.media != null) 70 else 0) + 16 + 36
            ShellPopup.Calendar -> 330 to 362
            is ShellPopup.Power -> 300 to (if (popup.confirm != null) 170 else 272)
            is ShellPopup.TaskMenu -> 300 to (shell.entries.firstOrNull { it.key == popup.key }?.let { taskMenuHeight(it, taskMenuExtras(it, shell.storePages)) } ?: 120)
            is ShellPopup.DriveMenu -> 270 to PLACE_MENU_HEIGHT
            is ShellPopup.TrashMenu -> 270 to PLACE_MENU_HEIGHT
            ShellPopup.AppsMenu -> 230 to 28 + 2 * 38
            ShellPopup.DesktopMenu -> 250 to 186
            is ShellPopup.TrayMenu -> 300 to trayMenuHeight(shell.trayMenu?.at(popup.path)?.children.orEmpty())
        }
        val margin = 8
        val bounds = if (popup == ShellPopup.DesktopMenu) {
            val free = geometry.rest(if (hides) 0 else dock.thickness)
            Rectangle(
                (screen.bounds.x + desktopMenuAt.x.toInt()).coerceIn(free.x, free.x + free.width - w - margin),
                (screen.bounds.y + desktopMenuAt.y.toInt()).coerceIn(free.y, free.y + free.height - h - margin),
                w, h,
            )
        } else {
            geometry.popup(popupAnchor, w, h, centred = popup !is ShellPopup.Power && popup != ShellPopup.QuickSettings && popup != ShellPopup.Calendar, margin)
        }
        key(popup::class, popup) {
            PopupWindow(bounds, translucentPopups, palette.tint, onDismiss = { shellVm.dismissPopup(popup) }) {
                Themed(Offset.Zero) {
                    when (popup) {
                        ShellPopup.QuickSettings -> QuickSettingsContent(
                            shell, launcher.battery, launcher.media,
                            object : QuickSettingsActions {
                                override fun setVolume(percent: Int) = shellVm.setVolume(percent)
                                override fun toggleMute() = shellVm.toggleMute()
                                override fun setBrightness(percent: Int) = shellVm.setBrightness(percent)
                                override fun setWifi(enabled: Boolean) = shellVm.setWifi(enabled)
                                override fun openSettings() {
                                    shellVm.closePopup()
                                    launcherVm.show()
                                    launcherVm.openSettings(true)
                                }
                                override fun openPower() = shellVm.openPopup(ShellPopup.Power())
                                override fun mediaPlayPause() = launcherVm.mediaPlayPause()
                                override fun mediaNext() = launcherVm.mediaNext()
                                override fun mediaPrevious() = launcherVm.mediaPrevious()
                            },
                        )
                        ShellPopup.Calendar -> CalendarContent()
                        is ShellPopup.Power -> PowerContent(
                            confirm = popup.confirm,
                            userName = System.getProperty("user.name").orEmpty(),
                            onAction = { action: PowerAction, confirmed: Boolean -> shellVm.power(action, confirmed) },
                            onCancel = { shellVm.openPopup(ShellPopup.Power()) },
                        )
                        is ShellPopup.TaskMenu -> {
                            val entry = shell.entries.firstOrNull { it.key == popup.key }
                            if (entry != null) {
                                TaskMenuContent(
                                    entry,
                                    object : TaskMenuActions {
                                        override fun activate(id: Long) = shellVm.activateWindow(id)
                                        override fun minimize(id: Long) = shellVm.minimizeWindow(id)
                                        override fun close(id: Long) = shellVm.closeWindow(id)
                                        override fun launchNew(key: String) = shellVm.launchNew(key)
                                        override fun togglePin(key: String) = shellVm.togglePin(key)
                                        override fun closeAll(key: String) = shellVm.closeAllWindows(key)
                                        override fun runAction(key: String, action: DesktopAction) = shellVm.launchAction(key, action)
                                        override fun launchOnDiscreteGpu(key: String) = shellVm.launchOnDiscreteGpu(key)
                                        override fun openFolder(folder: java.io.File) = shellVm.openFolder(folder)
                                        override fun openStorePage(key: String) = shellVm.openStorePage(key)
                                    },
                                    taskMenuExtras(entry, shell.storePages),
                                )
                            }
                        }
                        is ShellPopup.DriveMenu -> shell.drives.firstOrNull { it.uri == popup.uri }?.let { drive ->
                            DriveMenuContent(drive, onOpen = { shellVm.openDrive(drive.uri) }, onRemove = { shellVm.removeDrive(drive.uri) })
                        }
                        is ShellPopup.TrashMenu -> TrashMenuContent(
                            shell.trashFull, popup.confirm,
                            onOpen = shellVm::openTrash,
                            onEmpty = { shellVm.openPopup(ShellPopup.TrashMenu(confirm = true)) },
                            onConfirmed = shellVm::emptyTrash,
                            onCancel = shellVm::closePopup,
                        )
                        ShellPopup.AppsMenu -> AppsMenuContent(
                            onOpen = panelActions::toggleLauncher,
                            onSettings = {
                                shellVm.closePopup()
                                launcherVm.show()
                                launcherVm.openSettings(true)
                            },
                        )
                        is ShellPopup.TrayMenu -> {
                            val item = shell.trayItems.firstOrNull { it.key == popup.key }
                            val menu = shell.trayMenu?.at(popup.path)
                            if (item != null && menu != null) {
                                TrayMenuContent(item, menu, submenu = popup.path.isNotEmpty(), onEntry = shellVm::onTrayMenuEntry, onBack = shellVm::trayMenuBack)
                            }
                        }
                        ShellPopup.DesktopMenu -> DesktopMenuContent(
                            object : DesktopMenuActions {
                                override fun openDesktopFolder() = shellVm.openDesktopFolder()
                                override fun openTerminal() = shellVm.openTerminal()
                                override fun changeWallpaper() {
                                    shellVm.closePopup()
                                    launcherVm.pickWallpaper()
                                }
                                override fun openSettings() {
                                    shellVm.closePopup()
                                    launcherVm.show()
                                    launcherVm.openSettings(true)
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------- tip
    // Always opaque: transparent windows are suspected of freezing NVIDIA cards under Wayland.
    val shownTip = tip
    if (shownTip != null && popup == null) {
        val area = geometry.popup(shownTip.anchor, tipWidth(shownTip.text), if (shownTip.text.length > TIP_LINE) 48 else 30, centred = true)
        key(shownTip) {
            PopupWindow(area, false, palette.tint, focusable = false, onDismiss = {}) {
                Themed(Offset.Zero) { TipContent(shownTip.text) }
            }
        }
    }

    // ------------------------------------------------------------------ toast
    val text = toast
    if (text != null) {
        val w = 460
        val h = 56
        val b = Rectangle(screen.bounds.x + (screen.bounds.width - w) / 2, screen.bounds.y + screen.bounds.height - (if (dock.position.vertical) 0 else dock.thickness) - h - 16, w, h)
        key(text) {
            PopupWindow(b, translucentPopups, palette.tint, focusable = false, onDismiss = {}) {
                Themed(Offset.Zero) { ToastContent(text) }
            }
        }
    }
}

/** The name shown beside a dock icon, and where along the dock. */
private data class Tip(val text: String, val anchor: Int)

private const val TIP_LINE = 40

/** Roughly what the text needs at 13 sp; longer names get two lines. */
private fun tipWidth(text: String): Int = 36 + (text.length.coerceAtMost(TIP_LINE) * 8.2f).toInt()

private fun taskMenuExtras(entry: PanelEntry, storePages: Boolean) = TaskMenuExtras(
    folders = if (entry.app != null && "FileManager" in entry.app.categories) UserFolders.quick() else emptyList(),
    discreteGpu = entry.app != null && DiscreteGpu.available,
    storePage = storePages && entry.app != null,
)

/** Tells whether the pointer is over the window; an icon dragged out of it still counts. */
private class Hovering(private val set: (Boolean) -> Unit) : MouseAdapter() {
    override fun mouseEntered(e: MouseEvent) = set(true)

    override fun mouseExited(e: MouseEvent) {
        if (e.modifiersEx and MouseEvent.BUTTON1_DOWN_MASK == 0) set(false)
    }

    override fun mouseReleased(e: MouseEvent) = set(e.component.contains(e.point))
}

/** How long a window must stay unfocused before it counts as left (focus can bounce). */
const val FOCUS_SETTLE_MS = 250L

@Composable
private fun PopupWindow(
    bounds: Rectangle,
    translucent: Boolean,
    background: androidx.compose.ui.graphics.Color,
    focusable: Boolean = true, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    Window(
        create = {
            ComposeWindow().apply {
                title = "Liquid Glass"
                isUndecorated = true
                isAlwaysOnTop = true
                if (translucent) isTransparent = true else this.background = java.awt.Color(background.toArgb(), false)
                focusableWindowState = focusable
                // AWT writes the window type itself when mapping; UTILITY keeps popups out of
                // task lists and undecorated in every window manager we target.
                type = java.awt.Window.Type.UTILITY
                this.bounds = bounds
            }
        },
        dispose = ComposeWindow::dispose,
        onPreviewKeyEvent = { e ->
            (e.key == Key.Escape && e.type == KeyEventType.KeyDown).also { if (it) onDismiss() }
        },
    ) {
        // An open tray menu can grow or shrink.
        LaunchedEffect(bounds) {
            if (window.bounds != bounds) window.bounds = bounds
        }
        LaunchedEffect(Unit) {
            if (focusable) {
                window.toFront()
                window.requestFocus()
            }
        }
        val dismissScope = rememberCoroutineScope()
        DisposableEffect(window) {
            val listener = object : WindowAdapter() {
                override fun windowGainedFocus(e: WindowEvent) {
                    if (DEBUG) System.err.println("popup focus gained")
                }

                override fun windowLostFocus(e: WindowEvent) {
                    if (DEBUG) System.err.println("popup focus lost to ${e.oppositeWindow?.name}")
                    // Under XWayland focus can bounce away and back while a window maps or is
                    // clicked; close only when it stays away.
                    dismissScope.launch {
                        delay(FOCUS_SETTLE_MS)
                        if (!window.isFocused) onDismiss()
                    }
                }
            }
            window.addWindowFocusListener(listener)
            onDispose { window.removeWindowFocusListener(listener) }
        }
        content()
    }
}
