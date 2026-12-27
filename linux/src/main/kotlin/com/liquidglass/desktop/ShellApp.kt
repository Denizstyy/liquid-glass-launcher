package com.liquidglass.desktop

import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import com.liquidglass.desktop.ui.shell.LocalPopupLeaving
import com.liquidglass.desktop.ui.ignoreClicks
import com.liquidglass.desktop.ui.lingering
import com.liquidglass.desktop.ui.held
import com.liquidglass.desktop.ui.Timing
import com.liquidglass.desktop.model.MotionLevel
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.window.ApplicationScope
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.window.Window
import com.liquidglass.code.CodeSuggestion
import com.liquidglass.desktop.system.AppExit
import com.liquidglass.desktop.desktop.IconResolver
import com.liquidglass.desktop.model.DesktopApp
import com.liquidglass.desktop.state.DesktopItem
import com.liquidglass.desktop.state.LauncherViewModel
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
import com.liquidglass.desktop.ui.shell.CalendarContent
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
import java.awt.GraphicsEnvironment
import java.awt.Rectangle
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent

const val PANEL_HEIGHT = 54

/** Screen geometry in AWT user-space units, plus the HiDPI scale to reach device pixels. */
data class ScreenGeometry(val bounds: Rectangle, val scale: Double) {
    val widthPx: Int get() = (bounds.width * scale).toInt()
    val heightPx: Int get() = (bounds.height * scale).toInt()

    companion object {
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
    var screen by remember { mutableStateOf(ScreenGeometry.current()) }
    LaunchedEffect(Unit) {
        // Resolution changes and monitor hot-plugs: follow the primary screen.
        while (true) {
            delay(2_000)
            val now = ScreenGeometry.current()
            if (now != screen) screen = now
        }
    }
    val palette = GlassPalette.of(launcher.settings)
    var toast by remember { mutableStateOf<String?>(null) }
    var popupAnchorRight by remember { mutableStateOf(0f) }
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
                com.liquidglass.desktop.ui.LocalMotion provides launcher.motion,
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

    // ---------------------------------------------------------------- desktop
    // The desktop stops above the panel. Under XWayland a full-screen desktop window would sit
    // under the panel in X's own stacking order, and once raised it could take panel clicks.
    val desktopBounds = Rectangle(screen.bounds.x, screen.bounds.y, screen.bounds.width, screen.bounds.height - PANEL_HEIGHT)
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
        Themed(Offset.Zero) {
            ShellDesktop(
                launcher = launcher,
                items = shell.desktopItems,
                actions = remember(shellVm, launcherVm) {
                    object : DesktopActions {
                        override fun open(item: DesktopItem) = shellVm.openDesktopItem(item)
                        override fun launch(app: DesktopApp) = launcherVm.launch(app)
                        override fun openMenu(at: Offset) {
                            desktopMenuAt = Offset(at.x / screen.scale.toFloat(), at.y / screen.scale.toFloat())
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
    val panelBounds = Rectangle(screen.bounds.x, screen.bounds.y + screen.bounds.height - PANEL_HEIGHT, screen.bounds.width, PANEL_HEIGHT)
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
            override fun onEntryClick(key: String) {
                if (launcherVm.state.value.visible) launcherVm.hide()
                shellVm.onEntryClick(key)
            }
            override fun onEntryMiddleClick(key: String) = shellVm.onEntryMiddleClick(key)
            override fun onEntryMenu(key: String, anchorX: Float) {
                popupAnchorRight = anchorX / screen.scale.toFloat()
                shellVm.openPopup(ShellPopup.TaskMenu(key))
            }
            override fun openPopup(popup: ShellPopup, anchorRightX: Float) {
                popupAnchorRight = anchorRightX / screen.scale.toFloat()
                shellVm.openPopup(popup)
            }
            override fun switchDesktop(index: Int) {
                shellVm.switchDesktop(index)
            }
            override fun toggleShowDesktop() = shellVm.toggleShowDesktop()
            override fun onTrayClick(key: String, x: Float, y: Float) = tray(x, y) { sx, sy -> shellVm.onTrayClick(key, sx, sy) }
            override fun onTrayMiddleClick(key: String, x: Float, y: Float) = tray(x, y) { sx, sy -> shellVm.onTrayMiddleClick(key, sx, sy) }
            override fun onTrayMenu(key: String, x: Float, y: Float) = tray(x, y) { sx, sy -> shellVm.onTrayMenu(key, sx, sy) }

            /** Applications expect screen pixels; the panel knows its own. */
            private fun tray(x: Float, y: Float, action: (Int, Int) -> Unit) {
                popupAnchorRight = x / screen.scale.toFloat()
                val top = (screen.bounds.y + screen.bounds.height - PANEL_HEIGHT) * screen.scale
                action((screen.bounds.x * screen.scale + x).toInt(), (top + y).toInt())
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
                bounds = panelBounds
                addNotify()
                x11.makeDock(Native.getWindowID(this), (PANEL_HEIGHT * screen.scale).toInt(), screen.widthPx)
            }
        },
        dispose = ComposeWindow::dispose,
    ) {
        LaunchedEffect(panelBounds) {
            if (window.bounds != panelBounds) {
                window.bounds = panelBounds
                x11.makeDock(Native.getWindowID(window), (PANEL_HEIGHT * screen.scale).toInt(), screen.widthPx)
            }
        }
        LaunchedEffect(Unit) {
            // Some toolkits rewrite the window type when mapping; check and map again if so.
            delay(600)
            val id = Native.getWindowID(window)
            val dock = x11.atom("_NET_WM_WINDOW_TYPE_DOCK").toLong()
            if (dock !in x11.atomNames(id, "_NET_WM_WINDOW_TYPE")) {
                x11.makeDock(id, (PANEL_HEIGHT * screen.scale).toInt(), screen.widthPx)
                x11.remap(id)
            }
        }
        Themed(Offset(0f, (screen.heightPx - PANEL_HEIGHT * screen.scale).toFloat())) {
            ShellPanel(shell, launcher.visible, launcher.battery, panelActions, assistantEnabled = launcher.assistantAvailable)
        }
    }

    // ----------------------------------------------------------------- popups
    // A closed popup stays for its way out, showing what it last did. Opaque ones cannot fade and
    // go at once.
    val leavingMs = when {
        !translucentPopups -> 0
        launcher.motion == MotionLevel.REDUCED -> Timing.REDUCED + 30
        else -> Timing.POPUP + 30
    }
    val popupLeaving = shell.popup == null
    val popup = lingering(shell.popup, leavingMs)
    val shown = held(shell, hold = popupLeaving)
    if (popup != null) {
        val (w, h) = when (popup) {
            ShellPopup.QuickSettings -> 360 to 28 + 44 + 14 + (if (shown.volume != null) 64 else 36) +
                (if (shown.brightness != null) 70 else 0) + (if (launcher.media != null) 70 else 0) + 16 + 36
            ShellPopup.Calendar -> 330 to 362
            is ShellPopup.Power -> 300 to (if (popup.confirm != null) 170 else 272)
            is ShellPopup.TaskMenu -> 300 to (shown.entries.firstOrNull { it.key == popup.key }?.let(::taskMenuHeight) ?: 120)
            ShellPopup.DesktopMenu -> 250 to 186
            is ShellPopup.TrayMenu -> 300 to trayMenuHeight(shown.trayMenu?.at(popup.path)?.children.orEmpty())
                .coerceAtMost(screen.bounds.height - PANEL_HEIGHT - 16)
        }
        val margin = 8
        val bottom = screen.bounds.y + screen.bounds.height - PANEL_HEIGHT - margin
        val bounds = when (popup) {
            ShellPopup.DesktopMenu -> Rectangle(
                (screen.bounds.x + desktopMenuAt.x.toInt()).coerceAtMost(screen.bounds.x + screen.bounds.width - w - margin),
                (screen.bounds.y + desktopMenuAt.y.toInt()).coerceAtMost(bottom - h),
                w, h,
            )
            is ShellPopup.TaskMenu, is ShellPopup.TrayMenu -> Rectangle(
                (popupAnchorRight.toInt() - w / 2).coerceIn(screen.bounds.x + margin, screen.bounds.x + screen.bounds.width - w - margin),
                bottom - h, w, h,
            )
            else -> Rectangle(
                (popupAnchorRight.toInt() - w).coerceIn(screen.bounds.x + margin, screen.bounds.x + screen.bounds.width - w - margin),
                bottom - h, w, h,
            )
        }
        key(popup::class, popup) {
            PopupWindow(bounds, translucentPopups, palette.tint, onDismiss = { shellVm.dismissPopup(popup) }, leaving = popupLeaving) {
                Themed(Offset.Zero) {
                    when (popup) {
                        ShellPopup.QuickSettings -> QuickSettingsContent(
                            shown, launcher.battery, launcher.media,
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
                            val entry = shown.entries.firstOrNull { it.key == popup.key }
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
                                    },
                                )
                            }
                        }
                        is ShellPopup.TrayMenu -> {
                            val item = shown.trayItems.firstOrNull { it.key == popup.key }
                            val menu = shown.trayMenu?.at(popup.path)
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

    // ------------------------------------------------------------------ toast
    val text = lingering(toast, leavingMs)
    if (text != null) {
        val w = 460
        val h = 56
        val b = Rectangle(screen.bounds.x + (screen.bounds.width - w) / 2, screen.bounds.y + screen.bounds.height - PANEL_HEIGHT - h - 16, w, h)
        key(text) {
            PopupWindow(b, translucentPopups, palette.tint, focusable = false, onDismiss = {}, leaving = toast == null) {
                Themed(Offset.Zero) { ToastContent(text) }
            }
        }
    }
}

/** How long a window must stay unfocused before it counts as left (focus can bounce). */
const val FOCUS_SETTLE_MS = 250L

@Composable
private fun PopupWindow(
    bounds: Rectangle,
    translucent: Boolean,
    background: androidx.compose.ui.graphics.Color,
    focusable: Boolean = true, onDismiss: () -> Unit, leaving: Boolean = false, content: @Composable () -> Unit) {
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
        CompositionLocalProvider(LocalPopupLeaving provides leaving) { content() }
        if (leaving) Box(Modifier.fillMaxSize().ignoreClicks())
    }
}
