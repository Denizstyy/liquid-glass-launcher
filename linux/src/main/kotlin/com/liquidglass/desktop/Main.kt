package com.liquidglass.desktop

import com.liquidglass.desktop.system.AppExit
import com.liquidglass.desktop.system.UpdateState
import com.liquidglass.desktop.system.Updater
import com.liquidglass.desktop.system.updateCacheDir
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.window.ApplicationScope
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.liquidglass.desktop.ai.DesktopTiniParts
import com.liquidglass.desktop.data.JsonFileStore
import com.liquidglass.desktop.data.configDir
import com.liquidglass.desktop.desktop.IconResolver
import com.liquidglass.desktop.ipc.Command
import com.liquidglass.desktop.ipc.SingleInstance
import com.liquidglass.desktop.model.AppCategory
import com.liquidglass.desktop.model.DesktopApp
import com.liquidglass.desktop.model.LauncherSettings
import com.liquidglass.desktop.model.ViewMode
import com.liquidglass.desktop.state.LauncherEvent
import com.liquidglass.desktop.state.LauncherViewModel
import com.liquidglass.desktop.state.search.SearchEngine
import com.liquidglass.desktop.state.search.SearchGroup
import com.liquidglass.desktop.state.search.SearchHit
import com.liquidglass.search.CurrencyRates
import com.liquidglass.desktop.system.selfCommand
import com.liquidglass.code.CodeSuggestion
import com.liquidglass.desktop.ui.GlassPalette
import com.liquidglass.desktop.ui.LauncherActions
import com.liquidglass.desktop.ui.LauncherScreen
import com.liquidglass.desktop.ui.LocalIconResolver
import com.liquidglass.desktop.ui.SettingsActions
import com.liquidglass.desktop.ui.SettingsPanel
import com.liquidglass.desktop.ui.chooseBackupFile
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import java.awt.FileDialog
import java.awt.Frame
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import java.io.File
import kotlin.system.exitProcess
import com.liquidglass.desktop.state.ShellViewModel
import com.liquidglass.desktop.tray.StatusNotifierHost
import com.liquidglass.desktop.tray.TrayIcons
import com.liquidglass.desktop.wayland.ForeignToplevels
import com.liquidglass.desktop.wayland.WaylandConnection
import com.liquidglass.desktop.wm.WaylandWindowSource
import com.liquidglass.desktop.wm.WindowSource
import com.liquidglass.desktop.wm.X11WindowSource
import com.liquidglass.desktop.x11.X11Bridge
import com.liquidglass.desktop.x11.X11Events

/** Set LIQUID_GLASS_DEBUG=1 to log focus and window events to stderr. */
val DEBUG = System.getenv("LIQUID_GLASS_DEBUG") != null

const val APP_VERSION = "1.10.0"

fun main(args: Array<String>) {
    if ("--version" in args) {
        println("Liquid Glass Launcher $APP_VERSION")
        return
    }
    if ("--help" in args || "-h" in args) {
        println(
            """
            Kullanım: liquid-glass-launcher [seçenek]
              (seçeneksiz)  Başlatıcıyı açar; zaten çalışıyorsa öne getirir
              --toggle      Açıksa gizler, kapalıysa açar (klavye kısayolu için)
              --search      Açar ve aramaya odaklanır
              --assistant   Açar ve Tini AI'ı gösterir
              --run         Komut çalıştırma kutusunu açar (oturumda Alt+F2)
              --hide        Gizler
              --hidden      Arka planda gizli başlar (oturum açılışı için)
              --shell       Masaüstü kabuğu olarak çalışır: panel, görev çubuğu, masaüstü
                            (X11 oturumu gerekir; "Liquid Glass" oturumu bunu kullanır)
              --quit        Çalışan başlatıcıyı kapatır
              --version     Sürümü yazar
            """.trimIndent(),
        )
        return
    }
    val shellMode = "--shell" in args
    val startHidden = "--hidden" in args || shellMode
    val command = if (shellMode) null else Command.fromArgs(args)
    val instance = SingleInstance()
    if (shellMode) {
        if (instance.sendToRunning(Command.HIDE)) {
            System.err.println("Liquid Glass zaten çalışıyor. Kabuğu başlatmak için önce kapat: liquid-glass-launcher --quit")
            exitProcess(1)
        }
        val x11 = X11Bridge.open()
        if (x11 == null) {
            System.err.println("Masaüstü kabuğu X11 ya da XWayland gerektirir (DISPLAY ayarlı değil veya libX11 yok).")
            exitProcess(1)
        }
        runApp(instance, startHidden = true, focusSearch = false, x11 = x11)
        return
    }
    if (startHidden && command == null) {
        // Autostart while already running: nothing to do.
        if (instance.sendToRunning(Command.HIDE)) return
    } else if (instance.sendToRunning(command ?: Command.SHOW)) {
        return
    }
    if (command == Command.QUIT || command == Command.HIDE) return

    runApp(instance, startHidden = startHidden && command == null, focusSearch = command == Command.SEARCH, x11 = null, openAssistant = command == Command.ASSISTANT, openRun = command == Command.RUN)
}

private fun runApp(instance: SingleInstance, startHidden: Boolean, focusSearch: Boolean, x11: X11Bridge?, openAssistant: Boolean = false, openRun: Boolean = false) {
    val commands = MutableSharedFlow<Command>(extraBufferCapacity = 16)
    if (!instance.listen { commands.tryEmit(it) }) {
        if (instance.isAlive()) {
            // Another copy started at the same moment and owns the socket.
            System.err.println("Liquid Glass zaten çalışıyor.")
            exitProcess(1)
        }
        System.err.println("Uyarı: tek kopya soketi açılamadı; --toggle komutları çalışmayacak.")
    }
    AppExit.endDirectly()
    // Compose would end the process itself, with a code the session script cannot tell apart.
    application(exitProcessOnExit = false) {
        val scope = rememberCoroutineScope()
        val vm = remember {
            LauncherViewModel(scope = scope, store = JsonFileStore(configDir()), startVisible = !startHidden, tini = DesktopTiniParts(scope, DesktopTiniParts.dataDir()), wallpaperDir = File(configDir(), "wallpapers"), searchEngine = SearchEngine(scope, rates = CurrencyRates(File(DesktopTiniParts.dataDir(), "rates.xml")))).also {
                it.start()
                AppExit.onExit(it::saveNow)
                if (focusSearch) it.show(focusSearch = true)
                if (openAssistant) it.askAssistant(null)
                if (openRun) it.openRun()
            }
        }
        val resolver = remember { IconResolver(targetPx = 128) }
        LauncherApp(vm = vm, resolver = resolver, shellMode = x11 != null, commands = commands)
        if (x11 != null) {
            val shellVm = remember {
                var onWindows: () -> Unit = {}
                val source = windowSource(x11) { onWindows() }
                ShellViewModel(scope = scope, windowSource = source, launcher = vm, tray = StatusNotifierHost(TrayIcons(resolver))).also {
                    onWindows = it::requestRefresh
                    it.start()
                }
            }
            DisposableEffect(Unit) {
                val events = X11Events(
                    onLauncherKey = { vm.toggle() },
                    onWindowsChanged = shellVm::requestRefresh,
                )
                if (!events.start()) System.err.println("Uyarı: X olayları dinlenemiyor; Super tuşu çalışmayacak.")
                onDispose { events.close() }
            }
            ShellApp(vm, shellVm, x11, resolver)
        }
    }
    AppExit.exit(0)
}

/**
 * Under a wlroots-style Wayland compositor the task bar lists windows through the Wayland
 * protocol, which also covers native Wayland apps; elsewhere it reads the X11 window manager.
 */
private fun windowSource(x11: X11Bridge, onChange: () -> Unit): WindowSource {
    val toplevels = ForeignToplevels.connect(onChange)
    if (toplevels != null) {
        val name = System.getenv("XDG_CURRENT_DESKTOP")?.split(':')?.lastOrNull { it.isNotBlank() } ?: "Wayland"
        return WaylandWindowSource(toplevels, name)
    }
    if (WaylandConnection.socketPath() != null) {
        System.err.println("Uyarı: bileşimci pencere listesi protokolünü sunmuyor; görev çubuğu yalnızca XWayland pencerelerini gösterir.")
    }
    return X11WindowSource(x11)
}

@Composable
private fun ApplicationScope.LauncherApp(vm: LauncherViewModel, resolver: IconResolver, shellMode: Boolean, commands: SharedFlow<Command>) {
    val state by vm.state.collectAsState()
    val assistantVm = vm.assistant
    val assistantState = assistantVm?.state?.collectAsState()?.value
    val searchFocus = remember { FocusRequester() }
    var searchFocused by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var modalOpen by remember { mutableStateOf(false) }
    var shownAt by remember { mutableStateOf(System.currentTimeMillis()) }
    val toggleCommand = remember { selfCommand() }
    val updateScope = rememberCoroutineScope()
    val updater = remember { Updater(updateScope, APP_VERSION, updateCacheDir()) }
    val update by updater.state.collectAsState()
    LaunchedEffect(state.settings.autoUpdate) {
        if (!state.settings.autoUpdate) return@LaunchedEffect
        // Wait out startup, then look every few hours; the updater skips checks that are not due.
        delay(20_000)
        while (true) {
            updater.checkIfDue(autoDownload = true)
            delay(3L * 60 * 60 * 1000)
        }
    }
    LaunchedEffect(update) {
        val u = update
        if (u is UpdateState.Installed) message = "Liquid Glass ${u.release.linuxVersion} kuruldu. Ayarlar › Güncellemeler'den yeniden başlat."
    }

    LaunchedEffect(Unit) {
        commands.collect { cmd ->
            when (cmd) {
                Command.TOGGLE -> vm.toggle()
                Command.SHOW -> vm.show(focusSearch = true)
                Command.SEARCH -> vm.show(focusSearch = true)
                Command.ASSISTANT -> {
                    vm.show(focusSearch = false)
                    vm.askAssistant(null)
                }
                Command.RUN -> vm.openRun()
                Command.HIDE -> vm.hide()
                Command.QUIT -> AppExit.exit(0)
            }
        }
    }
    LaunchedEffect(message) {
        if (message != null) {
            delay(3_500)
            message = null
        }
    }

    val windowState = rememberWindowState(placement = WindowPlacement.Fullscreen)
    val icon = remember {
        Thread.currentThread().contextClassLoader.getResourceAsStream("app-icon.png")?.use {
            BitmapPainter(org.jetbrains.skia.Image.makeFromEncoded(it.readBytes()).toComposeImageBitmap())
        }
    }

    Window(
        onCloseRequest = { vm.hide() },
        state = windowState,
        visible = state.visible,
        title = com.liquidglass.desktop.state.LAUNCHER_TITLE,
        icon = icon,
        undecorated = true,
        onPreviewKeyEvent = { event -> handleKey(event, vm, searchFocus, searchFocused) },
    ) {
        LaunchedEffect(state.visible) {
            if (state.visible) {
                shownAt = System.currentTimeMillis()
                window.toFront()
                window.requestFocus()
            }
        }
        val focusScope = rememberCoroutineScope()
        DisposableEffect(window) {
            // Stamp the show time as soon as AWT maps the window: focus events can arrive
            // before the composition effect above runs.
            val shown = object : java.awt.event.ComponentAdapter() {
                override fun componentShown(e: java.awt.event.ComponentEvent) {
                    shownAt = System.currentTimeMillis()
                }
            }
            window.addComponentListener(shown)
            onDispose { window.removeComponentListener(shown) }
        }
        DisposableEffect(window) {
            val listener = object : WindowAdapter() {
                override fun windowGainedFocus(e: WindowEvent) {
                    if (DEBUG) System.err.println("launcher focus gained")
                }

                override fun windowLostFocus(e: WindowEvent) {
                    if (DEBUG) System.err.println("launcher focus lost to ${e.oppositeWindow?.name}, shown ${System.currentTimeMillis() - shownAt} ms ago")
                    val opposite = e.oppositeWindow
                    // Popups/context menus are owned windows; a fresh show can blur briefly.
                    if (opposite != null && opposite.owner == window) return
                    if (modalOpen || System.currentTimeMillis() - shownAt < 800) return
                    if (!vm.state.value.settings.hideOnFocusLoss) return
                    // Focus can bounce away and back under XWayland; hide only if it stays away.
                    focusScope.launch {
                        delay(FOCUS_SETTLE_MS)
                        if (!window.isFocused && !modalOpen) vm.hide()
                    }
                }
            }
            window.addWindowFocusListener(listener)
            onDispose { window.removeWindowFocusListener(listener) }
        }
        LaunchedEffect(Unit) {
            vm.events.collect { event ->
                when (event) {
                    is LauncherEvent.Message -> message = event.text
                    LauncherEvent.Quit -> AppExit.exit(0)
                    LauncherEvent.RestartShell -> when {
                        shellMode -> AppExit.exit(RESTART_EXIT_CODE)
                        relaunchSelf() -> AppExit.exit(0)
                        else -> message = "Yeniden başlatılamadı; başlatıcıyı kapatıp yeniden aç."
                    }
                    LauncherEvent.PickWallpaper -> {
                        modalOpen = true
                        val path = try {
                            val dialog = FileDialog(window as Frame, "Duvar kağıdı seç", FileDialog.LOAD).apply {
                                setFilenameFilter { _, name -> name.substringAfterLast('.').lowercase() in setOf("png", "jpg", "jpeg", "webp", "bmp") }
                                directory = File(System.getProperty("user.home"), "Resimler").takeIf { it.isDirectory }?.path
                                    ?: File(System.getProperty("user.home"), "Pictures").takeIf { it.isDirectory }?.path
                                isVisible = true
                            }
                            dialog.file?.let { File(dialog.directory, it).absolutePath }
                        } finally {
                            modalOpen = false
                            shownAt = System.currentTimeMillis()
                        }
                        vm.onWallpaperPicked(path)
                    }
                    is LauncherEvent.PickBackupFile -> {
                        modalOpen = true
                        val file = try {
                            chooseBackupFile(window, event.save)
                        } finally {
                            modalOpen = false
                            shownAt = System.currentTimeMillis()
                        }
                        vm.onBackupFilePicked(event.save, file, APP_VERSION)
                    }
                }
            }
        }

        val actions = remember(vm) { ViewModelActions(vm) }
        val settingsActions = remember(vm) {
            ViewModelSettingsActions(vm, updater) {
                if (shellMode) {
                    // The session script starts the shell again after a non-zero exit.
                    AppExit.exit(RESTART_EXIT_CODE)
                }
                if (relaunchSelf()) AppExit.exit(0) else message = "Yeniden başlatılamadı; başlatıcıyı kapatıp yeniden aç."
            }
        }
        MaterialTheme(colorScheme = if (GlassPalette.of(state.settings).dark) darkColorScheme() else lightColorScheme()) {
            CompositionLocalProvider(LocalIconResolver provides resolver) {
                LauncherScreen(
                    state = state,
                    actions = actions,
                    searchFocus = searchFocus,
                    onSearchFocusChanged = { searchFocused = it },
                    message = message,
                    assistant = assistantState,
                    assistantActions = assistantVm,
                    settingsContent = {
                        SettingsPanel(
                            settings = state.settings,
                            searchProviders = state.searchProviders,
                            autostart = state.autostart,
                            hasBattery = state.battery != null,
                            actions = settingsActions,
                            toggleCommand = toggleCommand,
                            shellMode = shellMode,
                            assistant = assistantState,
                            hasOldKey = remember(state.settingsOpen) { oldAssistantKey().isFile },
                            update = update,
                            appVersion = APP_VERSION,
                            restoreText = state.restore?.text,
                        )
                    },
                )
            }
        }
    }
}

/** Window-level keyboard routing; returns true when the event was consumed. */
private fun handleKey(event: KeyEvent, vm: LauncherViewModel, searchFocus: FocusRequester, searchFocused: Boolean): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    val s = vm.state.value
    val pages = s.query.isEmpty() && s.viewMode == ViewMode.HOME && !s.settings.codeMode
    return when {
        event.key == Key.Escape -> {
            vm.onEscape()
            true
        }
        event.isCtrlPressed && event.key == Key.Comma -> {
            vm.openSettings(!s.settingsOpen)
            true
        }
        s.settingsOpen || s.run != null -> false
        // The assistant panel has its own text field; let it receive every key.
        vm.assistant?.state?.value?.open == true -> false
        event.isCtrlPressed && event.key == Key.Spacebar -> {
            vm.askAssistant(s.query.takeIf { it.isNotBlank() })
            true
        }
        s.query.isNotEmpty() && event.key == Key.Tab -> {
            if (s.hits.isNotEmpty()) vm.moveSelection(if (event.isShiftPressed) -1 else 1) else if (s.assistantAvailable) vm.askAssistant(s.query)
            true
        }
        s.query.isNotEmpty() && event.key == Key.DirectionDown -> {
            vm.moveSelection(1)
            true
        }
        s.query.isNotEmpty() && event.key == Key.DirectionUp -> {
            vm.moveSelection(-1)
            true
        }
        s.query.isNotEmpty() && (event.key == Key.Enter || event.key == Key.NumPadEnter) -> {
            vm.launchSelected(newWindow = event.isCtrlPressed)
            true
        }
        pages && (event.key == Key.DirectionRight || event.key == Key.PageDown) -> {
            vm.setPage(s.page + 1)
            true
        }
        pages && (event.key == Key.DirectionLeft || event.key == Key.PageUp) -> {
            vm.setPage(s.page - 1)
            true
        }
        !searchFocused && !event.isCtrlPressed && !event.isAltPressed && !event.isMetaPressed -> {
            val cp = event.utf16CodePoint
            if (cp >= 32 && cp != 127 && cp < 0xF000) {
                vm.onQueryChange(s.query + String(Character.toChars(cp)))
                try {
                    searchFocus.requestFocus()
                } catch (e: IllegalStateException) {
                    // Field not composed (e.g. settings open); the typed text is kept anyway.
                }
                true
            } else {
                false
            }
        }
        else -> false
    }
}

private class ViewModelActions(private val vm: LauncherViewModel) : LauncherActions {
    override fun launch(app: DesktopApp) = vm.launch(app)
    override fun onQueryChange(query: String) = vm.onQueryChange(query)
    override fun launchSelected() = vm.launchSelected()
    override fun setPage(page: Int) = vm.setPage(page)
    override fun setViewMode(mode: ViewMode) = vm.setViewMode(mode)
    override fun openCategory(category: AppCategory?) = vm.openCategory(category)
    override fun onBackgroundClick() = vm.onEscape()
    override fun toggleFavorite(app: DesktopApp) = vm.toggleFavorite(app)
    override fun moveFavorite(app: DesktopApp, delta: Int) = vm.moveFavorite(app, delta)
    override fun toggleHome(app: DesktopApp) = vm.toggleHome(app)
    override fun openSettings(open: Boolean) = vm.openSettings(open)
    override fun mediaPlayPause() = vm.mediaPlayPause()
    override fun mediaNext() = vm.mediaNext()
    override fun mediaPrevious() = vm.mediaPrevious()
    override fun askAssistant(question: String?) = vm.askAssistant(question)
    override fun enterCodeMode() = vm.enterCodeMode()
    override fun exitCodeMode() = vm.exitCodeMode()
    override fun openSuggestion(tool: CodeSuggestion) = vm.openSuggestion(tool)
    override fun open(hit: SearchHit, newWindow: Boolean) = vm.open(hit, newWindow)
    override fun continueSearchIn(group: SearchGroup) = vm.continueSearchIn(group)
    override fun showInFolder(hit: SearchHit.FileHit) = vm.showInFolder(hit)
    override fun copy(text: String) = vm.copy(text)
    override fun setResultRows(rows: Int) = vm.setResultRows(rows)
    override fun runCommand(line: String, terminal: Boolean) = vm.runCommand(line, terminal)
    override fun closeRun() = vm.closeRun()
}

/** Exit status that makes liquid-glass-session start the shell again. */
private const val RESTART_EXIT_CODE = 75

/** Starts this program again once the current copy has exited; false when it cannot. */
private fun relaunchSelf(): Boolean {
    val bin = System.getProperty("jpackage.app-path")?.takeIf { File(it).canExecute() } ?: return false
    return try {
        ProcessBuilder(listOf("sh", "-c", "sleep 2; exec \"$0\"", bin))
            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .redirectError(ProcessBuilder.Redirect.DISCARD)
            .start()
        true
    } catch (e: java.io.IOException) {
        false
    }
}

private class ViewModelSettingsActions(
    private val vm: LauncherViewModel,
    private val updater: Updater? = null,
    private val restart: () -> Unit = {},
) : SettingsActions {
    override fun checkUpdate() { updater?.checkNow() }
    override fun installUpdate() { updater?.install() }
    override fun restartForUpdate() = restart()
    override fun close() = vm.openSettings(false)
    override fun update(transform: (LauncherSettings) -> LauncherSettings) = vm.updateSettings(transform)
    override fun pickWallpaper() = vm.pickWallpaper()
    override fun resetWallpaper() = vm.resetWallpaper()
    override fun saveBackup() = vm.pickBackupFile(save = true)
    override fun openBackup() = vm.pickBackupFile(save = false)
    override fun confirmRestore() = vm.confirmRestore()
    override fun cancelRestore() = vm.cancelRestore()
    override fun setAutostart(enabled: Boolean) = vm.setAutostart(enabled)
    override fun rescan() = vm.reloadApps()
    override fun quit() = vm.requestQuit()
    override fun openAssistant() {
        vm.openSettings(false)
        vm.askAssistant(null)
    }

    override fun downloadModel() { vm.assistant?.downloadModel() }
    override fun cancelModelDownload() { vm.assistant?.cancelDownload() }
    override fun deleteModel() = vm.deleteAssistantModel()
    override fun deleteOldKey() { oldAssistantKey().delete() }
}

/** Written by versions whose assistant needed a paid API key; Tini does not. */
private fun oldAssistantKey() = File(configDir(), "anthropic-api-key")
