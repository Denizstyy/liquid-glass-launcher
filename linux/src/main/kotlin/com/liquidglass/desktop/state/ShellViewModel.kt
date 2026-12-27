package com.liquidglass.desktop.state

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.liquidglass.code.CodeSuggestion
import com.liquidglass.desktop.desktop.AppScanner
import com.liquidglass.desktop.desktop.DesktopEntryParser
import com.liquidglass.desktop.desktop.LaunchRequest
import com.liquidglass.desktop.dock.DockBadge
import com.liquidglass.desktop.dock.DockDrop
import com.liquidglass.desktop.dock.DockRules
import com.liquidglass.desktop.dock.Drive
import com.liquidglass.desktop.dock.Drives
import com.liquidglass.desktop.dock.LauncherBadges
import com.liquidglass.desktop.dock.TrashCan
import com.liquidglass.desktop.model.DesktopAction
import com.liquidglass.desktop.model.DesktopApp
import com.liquidglass.desktop.model.DockAction
import com.liquidglass.desktop.model.DockScroll
import com.liquidglass.desktop.model.LauncherSettings
import com.liquidglass.desktop.system.LineWatcher
import com.liquidglass.desktop.system.Shell
import com.liquidglass.desktop.system.BrightnessControl
import com.liquidglass.desktop.system.DirWatcher
import com.liquidglass.desktop.system.FileOpener
import com.liquidglass.desktop.system.NetworkMonitor
import com.liquidglass.desktop.system.NetworkStatus
import com.liquidglass.desktop.system.LockLook
import com.liquidglass.desktop.system.PowerActions
import com.liquidglass.desktop.system.VolumeControl
import com.liquidglass.desktop.system.VolumeStatus
import com.liquidglass.desktop.system.desktopDirectory
import com.liquidglass.desktop.tray.TrayItem
import com.liquidglass.desktop.tray.TrayMenuEntry
import com.liquidglass.desktop.tray.TrayService
import com.liquidglass.desktop.x11.ClientWindow
import com.liquidglass.desktop.wm.WindowSource
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

@Immutable
data class TaskWindow(val id: Long, val title: String, val active: Boolean, val minimized: Boolean)

/** One taskbar button: a pinned app, an app with open windows, or both. */
@Immutable
data class PanelEntry(
    val key: String,
    val app: DesktopApp?,
    val title: String,
    val windows: List<TaskWindow>,
    val pinned: Boolean,
    val windowIcon: ImageBitmap?,
    val badge: DockBadge? = null,
    /** Started from the dock and no window yet. */
    val launching: Boolean = false,
    val urgent: Boolean = false,
) {
    val running: Boolean get() = windows.isNotEmpty()
    val active: Boolean get() = windows.any { it.active && !it.minimized }
}

@Immutable
data class DesktopItem(val file: File, val name: String, val app: DesktopApp?, val iconName: String, val directory: Boolean)

sealed interface ShellPopup {
    data object QuickSettings : ShellPopup
    data object Calendar : ShellPopup
    data class Power(val confirm: PowerAction? = null) : ShellPopup
    data class TaskMenu(val key: String) : ShellPopup
    data object DesktopMenu : ShellPopup
    data class DriveMenu(val uri: String) : ShellPopup
    data class TrashMenu(val confirm: Boolean = false) : ShellPopup
    data object AppsMenu : ShellPopup

    /** The menu of a tray icon; [path] holds the ids of the submenus opened so far. */
    data class TrayMenu(val key: String, val path: List<Int> = emptyList()) : ShellPopup
}

enum class PowerAction(val title: String, val question: String) {
    LOCK("Kilitle", ""),
    LOGOUT("Oturumu kapat", "Oturum kapatılsın mı? Kaydedilmemiş işler kaybolabilir."),
    SUSPEND("Uyku", ""),
    REBOOT("Yeniden başlat", "Bilgisayar yeniden başlatılsın mı?"),
    POWER_OFF("Kapat", "Bilgisayar kapatılsın mı?"),
}

@Immutable
data class ShellUiState(
    val entries: List<PanelEntry> = emptyList(),
    val currentDesktop: Int = 0,
    val desktopCount: Int = 1,
    val showingDesktop: Boolean = false,
    val volume: VolumeStatus? = null,
    val brightness: Int? = null,
    val brightnessSettable: Boolean = false,
    val network: NetworkStatus? = null,
    val wifiToggle: Boolean = false,
    val desktopItems: List<DesktopItem> = emptyList(),
    val popup: ShellPopup? = null,
    val trayItems: List<TrayItem> = emptyList(),
    /** The whole menu behind [ShellPopup.TrayMenu]. */
    val trayMenu: TrayMenuEntry? = null,
    val windowManager: String? = null,
    val drives: List<Drive> = emptyList(),
    val trashFull: Boolean = false,
    /** Super+Q: the numbers of Super+1..9 are shown. */
    val numbers: Boolean = false,
    /** Windows want the dock out of the way, see [DockRules.covered]. */
    val dockCovered: Boolean = false,
    val maximized: Boolean = false,
    /** Something opens appstream: links, so an app's store page can be shown. */
    val storePages: Boolean = false,
)

sealed interface ShellEvent {
    data class Message(val text: String) : ShellEvent
    data object Logout : ShellEvent
}

/**
 * State of the desktop shell around the launcher: taskbar entries from the window manager,
 * quick settings, desktop icons and popups. Pinned apps and app data come from the launcher.
 */
class ShellViewModel(
    private val scope: CoroutineScope,
    private val windowSource: WindowSource,
    private val launcher: LauncherViewModel,
    private val scanner: AppScanner = AppScanner(),
    private val volumeControl: VolumeControl = VolumeControl(),
    private val brightnessControl: BrightnessControl = BrightnessControl(),
    private val networkMonitor: NetworkMonitor = NetworkMonitor(),
    private val power: PowerActions = PowerActions(),
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val desktopDir: File = desktopDirectory(),
    private val tray: TrayService? = null,
    private val drives: Drives = Drives(),
    private val trash: TrashCan = TrashCan(),
    private val launcherBadges: LauncherBadges? = null,
) {
    private val _state = MutableStateFlow(ShellUiState())
    val state: StateFlow<ShellUiState> = _state.asStateFlow()

    private val _events = Channel<ShellEvent>(Channel.BUFFERED)
    val events: Flow<ShellEvent> = _events.receiveAsFlow()

    private val refreshRequests = Channel<Unit>(Channel.CONFLATED)
    private val volumeDirty = Channel<Unit>(Channel.CONFLATED)
    private val networkDirty = Channel<Unit>(Channel.CONFLATED)
    private val desktopDirty = Channel<Unit>(Channel.CONFLATED)
    private val iconCache = HashMap<Long, ImageBitmap?>()
    private var windows: List<ClientWindow> = emptyList()
    private var active = 0L
    private var lastFocusOrder = ArrayList<Long>()
    private val volumeWrites = LatestValue(scope, io, volumeControl::set)
    private val brightnessWrites = LatestValue(scope, io, brightnessControl::set)

    fun start() {
        startTray()
        startDock()
        scope.launch {
            val wm = withContext(io) { windowSource.managerName() }
            _state.update { it.copy(windowManager = wm, brightnessSettable = brightnessControl.canSet(), wifiToggle = networkMonitor.canToggleWifi()) }
        }
        scope.launch {
            while (isActive) {
                refreshWindows()
                // Event driven through requestRefresh(); the timeout is a safety net for
                // window managers that do not report every change.
                kotlinx.coroutines.withTimeoutOrNull(3_000) { refreshRequests.receive() }
                delay(40)
            }
        }
        scope.launch {
            // Pinned apps and app names change with the launcher state.
            launcher.state.collect { rebuildEntries() }
        }
        // Volume and network used to be polled by starting wpctl/nmcli every few seconds. Monitor
        // commands now report changes; polling stays as a fallback and while Quick Settings is open.
        scope.launch {
            val watcher = volumeControl.watcher()
            val watching = watcher != null && withContext(io) { watcher.start { if (volumeControl.isVolumeEvent(it)) volumeDirty.trySend(Unit) } }
            while (isActive) {
                refreshVolume()
                val wait = when {
                    _state.value.popup == ShellPopup.QuickSettings -> 1_000L
                    watching && watcher.isAlive -> 60_000L
                    else -> 2_500L
                }
                withTimeoutOrNull(wait) { volumeDirty.receive() }
                delay(120) // one read for a burst of events (dragging a volume slider)
                while (volumeDirty.tryReceive().isSuccess) { /* drain */ }
            }
        }
        scope.launch {
            val watcher = networkMonitor.watcher()
            val watching = watcher != null && withContext(io) { watcher.start { networkDirty.trySend(Unit) } }
            while (isActive) {
                refreshNetwork()
                refreshBrightness()
                val wait = when {
                    _state.value.popup == ShellPopup.QuickSettings -> 1_000L
                    watching && watcher.isAlive -> 60_000L
                    else -> 7_500L
                }
                withTimeoutOrNull(wait) { networkDirty.receive() }
                delay(500) // NetworkManager prints several lines per change
                while (networkDirty.tryReceive().isSuccess) { /* drain */ }
            }
        }
        scope.launch {
            var last = ""
            val watcher = DirWatcher(listOf(desktopDir))
            val watching = withContext(io) { watcher.start { desktopDirty.trySend(Unit) } }
            while (isActive) {
                val fingerprint = withContext(io) { desktopDir.listFiles()?.joinToString { it.name + it.lastModified() }.orEmpty() }
                if (fingerprint != last || _state.value.desktopItems.isEmpty() && fingerprint.isNotEmpty()) {
                    last = fingerprint
                    val items = withContext(io) { scanDesktop() }
                    _state.update { it.copy(desktopItems = items) }
                }
                withTimeoutOrNull(if (watching) 30_000L else 3_000L) { desktopDirty.receive() }
                delay(200)
                while (desktopDirty.tryReceive().isSuccess) { /* drain */ }
            }
        }
    }

    /** Called from the X event thread whenever window properties change. */
    fun requestRefresh() {
        refreshRequests.trySend(Unit)
    }

    private suspend fun refreshWindows() {
        val (list, act, desk, count, showing) = withContext(io) { windowSource.snapshot() }
        windows = list
        active = act
        if (act != 0L) {
            lastFocusOrder.remove(act)
            lastFocusOrder.add(0, act)
        }
        lastFocusOrder.retainAll(windows.map { it.id }.toSet())
        val missingIcons = windows.filter { it.id !in iconCache }
        if (missingIcons.isNotEmpty()) {
            withContext(io) {
                for (w in missingIcons) iconCache[w.id] = windowSource.icon(w.id, 64)?.toComposeImageBitmap()
            }
        }
        iconCache.keys.retainAll(windows.map { it.id }.toSet())
        _state.update { it.copy(currentDesktop = desk, desktopCount = count, showingDesktop = showing) }
        rebuildEntries()
    }

    private fun rebuildEntries() {
        val ls = launcher.state.value
        val dock = ls.settings.dock
        val current = _state.value.currentDesktop
        val here = windows.filter { it.desktop == -1 || it.desktop == current }
        val visible = if (!dock.showRunning) emptyList() else here
        val index = AppMatcher(ls.apps)
        val entries = LinkedHashMap<String, PanelEntry>()
        if (dock.showPinned) for (app in ls.favorites) {
            entries[app.id] = PanelEntry(app.id, app, app.name, emptyList(), pinned = true, windowIcon = null)
        }
        for (w in visible) {
            val app = index.match(w)
            val key = app?.id ?: "class:" + w.wmClass.ifEmpty { w.wmInstance.ifEmpty { w.id.toString() } }
            val tw = TaskWindow(w.id, w.title.ifBlank { app?.name ?: w.wmClass }, active = w.id == active, minimized = w.minimized)
            val existing = entries[key]
            entries[key] = if (existing == null) {
                PanelEntry(key, app, app?.name ?: prettyClass(w), listOf(tw), pinned = false, windowIcon = iconCache[w.id])
            } else {
                existing.copy(windows = existing.windows + tw, windowIcon = existing.windowIcon ?: iconCache[w.id])
            }
        }
        launching.keys.retainAll { entries[it]?.running != true }
        val badges = launcherBadges?.badges?.value.orEmpty()
        _state.update { s ->
            s.copy(
                entries = entries.values.map { e ->
                    val badge = e.app?.let { badges[it.id] }
                    e.copy(badge = badge, launching = e.key in launching, urgent = badge?.urgent == true)
                },
                dockCovered = DockRules.covered(dock.hide, here),
                maximized = here.any { (it.maximized || it.fullscreen) && !it.minimized },
            )
        }
    }

    private fun prettyClass(w: ClientWindow): String =
        (w.wmClass.ifEmpty { w.wmInstance }).replaceFirstChar { it.titlecase(Locale.forLanguageTag("tr")) }.ifEmpty { w.title }

    // --------------------------------------------------------------- taskbar

    private fun entry(key: String) = _state.value.entries.firstOrNull { it.key == key }

    /** A click on an icon; an app that is not running always starts. */
    fun onEntryClick(key: String, middle: Boolean = false, shift: Boolean = false) {
        val entry = entry(key) ?: return
        val dock = launcher.state.value.settings.dock
        val action = when {
            middle && shift -> dock.shiftMiddleClick
            middle -> dock.middleClick
            shift -> dock.shiftClick
            else -> dock.click
        }
        closePopup()
        if (entry.windows.isEmpty() && action != DockAction.NOTHING && action != DockAction.CLOSE_ALL) {
            entry.app?.let { start(key, it) }
        } else {
            perform(action, entry)
        }
    }

    private fun perform(action: DockAction, entry: PanelEntry) {
        when (action) {
            DockAction.CYCLE_OR_MINIMIZE -> {
                val only = entry.windows.singleOrNull()
                if (only != null && only.active && !only.minimized) io { windowSource.minimize(only.id) } else cycleByFocus(entry)
            }
            DockAction.CYCLE -> cycleByFocus(entry)
            DockAction.WINDOW_LIST -> openPopup(ShellPopup.TaskMenu(entry.key))
            DockAction.NEW_WINDOW -> launchNew(entry.key)
            DockAction.MINIMIZE_ALL ->
                if (entry.windows.all { it.minimized }) cycleByFocus(entry) else io { entry.windows.forEach { windowSource.minimize(it.id) } }
            DockAction.CLOSE_ALL -> closeAllWindows(entry.key)
            DockAction.NOTHING -> Unit
        }
    }

    /** Raises the window used last, or the next one when one of them is in front already. */
    private fun cycleByFocus(entry: PanelEntry) {
        val ordered = entry.windows.sortedBy { w -> lastFocusOrder.indexOf(w.id).let { if (it < 0) Int.MAX_VALUE else it } }
        DockRules.next(ordered, ordered.indexOfFirst { it.active && !it.minimized }, 1)?.let { w -> io { windowSource.activate(w.id) } }
    }

    fun activateWindow(id: Long) {
        closePopup()
        io { windowSource.activate(id) }
    }

    fun minimizeWindow(id: Long) {
        closePopup()
        io { windowSource.minimize(id) }
    }

    fun closeWindow(id: Long) {
        closePopup()
        io { windowSource.close(id) }
    }

    fun closeAllWindows(key: String) {
        val entry = _state.value.entries.firstOrNull { it.key == key } ?: return
        closePopup()
        io { entry.windows.forEach { windowSource.close(it.id) } }
    }

    fun togglePin(key: String) {
        val entry = _state.value.entries.firstOrNull { it.key == key } ?: return
        closePopup()
        val app = entry.app
        if (app == null) {
            message("Bu pencere bir uygulama kaydıyla eşleşmediği için sabitlenemiyor")
            return
        }
        launcher.toggleFavorite(app, ::message)
    }

    /** Uses the application's own command for it where there is one; starting some again only raises them. */
    fun launchNew(key: String) {
        closePopup()
        val app = entry(key)?.app ?: return
        start(key, app, LaunchRequest(action = app.actions.firstOrNull { it.id in NEW_WINDOW_ACTIONS }))
    }

    // ------------------------------------------------------------------ dock

    /** Apps started from the dock, with the time they stop counting as starting. */
    private val launching = HashMap<String, Long>()

    private fun startDock() {
        if (launcherBadges != null) {
            scope.launch { launcherBadges.start() }
            scope.launch { launcherBadges.badges.collect { rebuildEntries() } }
        }
        scope.launch {
            val opener = withContext(io) { Shell.System.run(listOf("xdg-mime", "query", "default", "x-scheme-handler/appstream")) }
            _state.update { it.copy(storePages = !opener.isNullOrBlank()) }
        }
        scope.launch {
            withContext(io) { trash.prepare() }
            val dirty = Channel<Unit>(Channel.CONFLATED)
            val watcher = DirWatcher(listOf(trash.dir))
            val watching = withContext(io) { watcher.start { dirty.trySend(Unit) } }
            while (isActive) {
                val full = withContext(io) { trash.isFull() }
                _state.update { it.copy(trashFull = full) }
                withTimeoutOrNull(if (watching) 60_000L else 5_000L) { dirty.receive() }
                delay(150)
            }
        }
        scope.launch {
            if (!withContext(io) { drives.available }) return@launch
            val watcher = LineWatcher(drives.monitorCommand)
            val watching = withContext(io) { watcher.start { drivesDirty.trySend(Unit) } }
            while (isActive) {
                val found = withContext(io) { drives.read() }
                _state.update { it.copy(drives = found) }
                withTimeoutOrNull(if (watching && watcher.isAlive) 120_000L else 10_000L) { drivesDirty.receive() }
                delay(400) // one stick prints several lines
                while (drivesDirty.tryReceive().isSuccess) { /* drain */ }
            }
        }
    }

    private val drivesDirty = Channel<Unit>(Channel.CONFLATED)

    private fun start(key: String, app: DesktopApp, request: LaunchRequest = LaunchRequest()) {
        val until = System.currentTimeMillis() + LAUNCH_SHOWN_MS
        if (entry(key)?.running != true) {
            launching[key] = until
            rebuildEntries()
            scope.launch {
                delay(LAUNCH_SHOWN_MS)
                if (launching.remove(key, until)) rebuildEntries()
            }
        }
        launcher.launch(app, request) { error ->
            if (launching.remove(key, until)) rebuildEntries()
            message(error)
        }
    }

    fun launchAction(key: String, action: DesktopAction) = startFromMenu(key, LaunchRequest(action = action))

    fun launchOnDiscreteGpu(key: String) = startFromMenu(key, LaunchRequest(discreteGpu = true))

    private fun startFromMenu(key: String, request: LaunchRequest) {
        closePopup()
        entry(key)?.app?.let { start(key, it, request) }
    }

    fun openFolder(folder: File) {
        closePopup()
        scope.launch { if (!withContext(io) { FileOpener.open(folder) }) message("${folder.name} açılamadı") }
    }

    fun openStorePage(key: String) {
        closePopup()
        val id = entry(key)?.app?.id?.removeSuffix(".desktop") ?: return
        scope.launch { if (!withContext(io) { FileOpener.openUrl("appstream://$id") }) message("Mağaza açılamadı") }
    }

    /** Files or addresses were dropped on an icon. */
    fun dropOn(key: String, items: List<String>) {
        val app = entry(key)?.app ?: return
        if (items.isEmpty()) return
        if (!TAKES_FILES.containsMatchIn(app.exec)) message("${app.name} dosya açmayı desteklemiyor") else start(key, app, LaunchRequest(files = items))
    }

    /** Something is held over an icon: its window comes up, to be dropped into. */
    fun raiseForDrop(key: String) {
        entry(key)?.takeIf { it.running && !it.active }?.let(::cycleByFocus)
    }

    private var lastScroll = 0L

    /** The wheel over an icon; [direction] is 1 or -1. */
    fun onEntryScroll(key: String, direction: Int) {
        val now = System.currentTimeMillis()
        if (now - lastScroll < SCROLL_PAUSE_MS) return // a touchpad sends many small steps
        lastScroll = now
        when (launcher.state.value.settings.dock.scroll) {
            DockScroll.WINDOWS -> {
                val windows = entry(key)?.windows?.sortedBy { it.id } ?: return
                DockRules.next(windows, windows.indexOfFirst { it.active }, direction)?.let { w -> if (!w.active || w.minimized) io { windowSource.activate(w.id) } }
            }
            DockScroll.DESKTOPS -> {
                val s = _state.value
                val next = s.currentDesktop + direction
                if (next in 0 until s.desktopCount) switchDesktop(next)
            }
            DockScroll.NOTHING -> Unit
        }
    }

    private var numbersJob: Job? = null

    fun showNumbers() {
        if (!launcher.state.value.settings.dock.numberKeys) return
        numbersJob?.cancel()
        numbersJob = scope.launch {
            _state.update { it.copy(numbers = true) }
            delay(NUMBERS_SHOWN_MS)
            _state.update { it.copy(numbers = false) }
        }
    }

    /** Super+[number], with [shift] for a new window. */
    fun onNumberKey(number: Int, shift: Boolean) {
        if (!launcher.state.value.settings.dock.numberKeys) return
        val entry = _state.value.entries.getOrNull(number - 1) ?: return
        if (launcher.state.value.visible) launcher.hide()
        closePopup()
        when {
            entry.windows.isEmpty() -> entry.app?.let { start(entry.key, it) }
            shift -> launchNew(entry.key)
            else -> perform(DockAction.CYCLE_OR_MINIMIZE, entry)
        }
    }

    /** An icon was dragged to a new place, or out of the dock. */
    fun onDockDrop(drop: DockDrop) {
        val entry = entry(drop.key) ?: return
        if (drop.unpin) {
            if (entry.pinned) togglePin(drop.key)
            return
        }
        val index = drop.index ?: return
        val app = entry.app ?: return message("Bu pencere bir uygulama kaydıyla eşleşmediği için sabitlenemiyor")
        val shown = _state.value.entries.filter { it.pinned }.map { it.key }
        launcher.updateSettings { s ->
            if (app.id !in s.favorites && s.favorites.size >= LauncherSettings.MAX_FAVORITES) {
                message(LauncherViewModel.DOCK_FULL)
                s
            } else {
                s.copy(favorites = DockRules.place(s.favorites, shown, app.id, index))
            }
        }
    }

    fun openDrive(uri: String) = withDrive(uri) { if (!drives.open(it)) message("${it.name} açılamadı") }

    fun removeDrive(uri: String) = withDrive(uri) {
        message(if (drives.remove(it)) "${it.name} güvenle çıkarılabilir" else "${it.name} çıkarılamadı: hâlâ kullanılıyor olabilir")
        drivesDirty.trySend(Unit)
    }

    private fun withDrive(uri: String, block: (Drive) -> Unit) {
        closePopup()
        val drive = _state.value.drives.firstOrNull { it.uri == uri } ?: return
        scope.launch(io) { block(drive) }
    }

    fun openTrash() {
        closePopup()
        scope.launch(io) { if (!trash.open()) message("Çöp kutusu açılamadı") }
    }

    fun emptyTrash() {
        closePopup()
        scope.launch(io) { if (!trash.empty()) message("Çöp kutusu boşaltılamadı") }
    }

    fun throwAway(files: List<String>) {
        scope.launch(io) { if (files.isNotEmpty() && !trash.put(files)) message("Çöpe taşınamadı") }
    }

    private var launcherFocusJob: kotlinx.coroutines.Job? = null

    /**
     * Gives keyboard focus to the launcher window. Right after mapping, focus can bounce back
     * to the previous window under XWayland, so it is re-asserted for a short while.
     */
    fun focusLauncherWindow() {
        launcherFocusJob?.cancel()
        launcherFocusJob = scope.launch(io) {
            repeat(30) {
                if (!launcher.state.value.visible) return@launch
                windowSource.focusOwnWindow(LAUNCHER_TITLE)
                delay(50)
            }
        }
    }

    fun switchDesktop(index: Int) {
        io { windowSource.switchDesktop(index) }
    }

    fun toggleShowDesktop() {
        val show = !_state.value.showingDesktop
        io { windowSource.setShowingDesktop(show) }
        _state.update { it.copy(showingDesktop = show) }
    }

    // ------------------------------------------------------------ system tray

    /** Follows the tray icons; part of [start]. */
    internal fun startTray() {
        val tray = tray ?: return
        scope.launch {
            tray.items.collect { items ->
                _state.update { it.copy(trayItems = items) }
                val open = _state.value.popup as? ShellPopup.TrayMenu
                if (open != null && items.none { it.key == open.key }) closePopup()
            }
        }
        scope.launch {
            tray.menuChanges.collect { key ->
                if ((_state.value.popup as? ShellPopup.TrayMenu)?.key == key) tray.menu(key, opening = null)?.let { showTrayMenu(key, it) }
            }
        }
        tray.start(scope)
    }

    private var trayJob: Job? = null

    /** The last click counts: an application slow to answer must not open its menu later. */
    private fun withTray(block: suspend (TrayService) -> Unit) {
        val tray = tray ?: return
        trayJob?.cancel()
        trayJob = scope.launch { block(tray) }
    }

    /** Left click at a screen position in device pixels. */
    fun onTrayClick(key: String, x: Int, y: Int) {
        val item = _state.value.trayItems.firstOrNull { it.key == key } ?: return
        if (closedTrayMenu(key)) return
        closePopup()
        withTray { tray ->
            // Items made with libappindicator only have a menu and refuse the click.
            val taken = !(item.menuOnly && item.hasMenu) && tray.activate(key, x, y)
            if (!taken && item.hasMenu) openTrayMenu(tray, key, x, y)
        }
    }

    fun onTrayMiddleClick(key: String, x: Int, y: Int) {
        closePopup()
        withTray { it.secondaryActivate(key, x, y) }
    }

    /** Right click: the application's menu, drawn here or, without dbusmenu, by itself. */
    fun onTrayMenu(key: String, x: Int, y: Int) {
        if (closedTrayMenu(key)) return
        closePopup()
        withTray { openTrayMenu(it, key, x, y) }
    }

    private suspend fun openTrayMenu(tray: TrayService, key: String, x: Int, y: Int) {
        val hasMenu = _state.value.trayItems.any { it.key == key && it.hasMenu }
        val menu = if (hasMenu) tray.menu(key) else null
        if (menu == null || menu.children.isEmpty()) {
            tray.contextMenu(key, x, y)
        } else {
            _state.update { it.copy(trayMenu = menu, popup = ShellPopup.TrayMenu(key)) }
        }
    }

    /** True when this click only closed the icon's open menu, directly or by taking its focus. */
    private fun closedTrayMenu(key: String): Boolean {
        val dismissed = lastDismissed
        val open = _state.value.popup
        return when {
            open is ShellPopup.TrayMenu && open.key == key -> {
                closePopup()
                true
            }
            dismissed is ShellPopup.TrayMenu && dismissed.key == key && System.currentTimeMillis() - lastDismissedAt < 350 -> {
                lastDismissed = null
                true
            }
            else -> false
        }
    }

    /** A line of the open tray menu was chosen. */
    fun onTrayMenuEntry(id: Int) {
        val open = _state.value.popup as? ShellPopup.TrayMenu ?: return
        val entry = _state.value.trayMenu?.at(open.path)?.children?.firstOrNull { it.id == id } ?: return
        if (!entry.enabled || entry.separator) return
        if (entry.submenu) {
            withTray { tray ->
                val menu = tray.menu(open.key, opening = id)
                if (menu != null && _state.value.popup == open) {
                    _state.update { it.copy(popup = open.copy(path = open.path + id)) }
                    showTrayMenu(open.key, menu)
                }
            }
        } else {
            closePopup()
            withTray { it.menuClicked(open.key, id) }
        }
    }

    fun trayMenuBack() {
        _state.update { s -> (s.popup as? ShellPopup.TrayMenu)?.let { s.copy(popup = it.copy(path = it.path.dropLast(1))) } ?: s }
    }

    /** Puts [menu] into the open popup, leaving submenus it no longer has. */
    private fun showTrayMenu(key: String, menu: TrayMenuEntry) = _state.update { s ->
        val open = s.popup as? ShellPopup.TrayMenu
        if (open?.key != key) return@update s
        var path = open.path
        while (menu.at(path) == null) path = path.dropLast(1)
        s.copy(trayMenu = menu, popup = open.copy(path = path))
    }

    // ----------------------------------------------------------------- popups

    private var lastDismissed: ShellPopup? = null
    private var lastDismissedAt = 0L

    fun openPopup(popup: ShellPopup) {
        // A click on the panel button first blurs the open popup (closing it), then arrives
        // here: treat that as "close", not "open again".
        if (popup == lastDismissed && System.currentTimeMillis() - lastDismissedAt < 350) {
            lastDismissed = null
            return
        }
        _state.update { s -> s.copy(popup = if (s.popup == popup) null else popup) }
        if (popup == ShellPopup.QuickSettings) refreshSystemNow()
    }

    /** The popup window lost focus. */
    fun dismissPopup(popup: ShellPopup) {
        if (_state.value.popup != popup) return
        lastDismissed = popup
        lastDismissedAt = System.currentTimeMillis()
        closePopup()
    }

    fun closePopup() {
        _state.update { it.copy(popup = null) }
    }

    // ---------------------------------------------------------- quick settings

    fun setVolume(percent: Int) {
        _state.update { s -> s.copy(volume = (s.volume ?: VolumeStatus(percent, false)).copy(percent = percent)) }
        volumeWrites.set(percent)
    }

    fun toggleMute() {
        _state.update { s -> s.copy(volume = s.volume?.let { it.copy(muted = !it.muted) }) }
        io { volumeControl.toggleMute() }
    }

    fun setBrightness(percent: Int) {
        _state.update { it.copy(brightness = percent) }
        brightnessWrites.set(percent)
    }

    fun setWifi(enabled: Boolean) {
        scope.launch {
            withContext(io) { networkMonitor.setWifi(enabled) }
            delay(800)
            refreshSystemNow()
        }
    }

    private fun refreshSystemNow() {
        scope.launch {
            refreshVolume()
            refreshNetwork()
            refreshBrightness()
        }
    }

    private suspend fun refreshVolume() = volumeWrites.refresh(volumeControl::read) { volume -> _state.update { it.copy(volume = volume) } }

    private suspend fun refreshBrightness() = brightnessWrites.refresh(brightnessControl::read) { bright -> _state.update { it.copy(brightness = bright) } }

    private suspend fun refreshNetwork() {
        val net = withContext(io) { networkMonitor.read() }
        _state.update { it.copy(network = net) }
    }

    // ------------------------------------------------------------------ power

    fun power(action: PowerAction, confirmed: Boolean = false) {
        if (action.question.isNotEmpty() && !confirmed) {
            _state.update { it.copy(popup = ShellPopup.Power(confirm = action)) }
            return
        }
        closePopup()
        scope.launch {
            val error = when (action) {
                PowerAction.LOCK -> withContext(io) { power.lock(LockLook.from(launcher.state.value.settings)) }
                PowerAction.SUSPEND -> withContext(io) { power.lock(LockLook.from(launcher.state.value.settings)); power.suspend() }
                PowerAction.REBOOT -> withContext(io) { power.reboot() }
                PowerAction.POWER_OFF -> withContext(io) { power.powerOff() }
                PowerAction.LOGOUT -> {
                    _events.send(ShellEvent.Logout)
                    null
                }
            }
            if (error != null) _events.send(ShellEvent.Message(error))
        }
    }

    // ---------------------------------------------------------------- desktop

    fun openDesktopItem(item: DesktopItem) {
        val app = item.app
        if (app != null) {
            launcher.launch(app, onFailed = ::message)
        } else {
            scope.launch {
                val ok = withContext(io) { FileOpener.open(item.file) }
                if (!ok) _events.send(ShellEvent.Message("${item.name} açılamadı: gio veya xdg-open bulunamadı"))
            }
        }
    }

    /** A missing code mode tool picked on the desktop; the launcher's own messages would not be seen there. */
    fun openSuggestion(tool: CodeSuggestion) {
        scope.launch {
            if (!withContext(io) { FileOpener.openUrl(tool.url) }) {
                _events.send(ShellEvent.Message("Tarayıcı açılamadı. Adres: ${tool.url}"))
            }
        }
    }

    fun openDesktopFolder() {
        scope.launch {
            withContext(io) { desktopDir.mkdirs() }
            val ok = withContext(io) { FileOpener.open(desktopDir) }
            if (!ok) _events.send(ShellEvent.Message("Dosya yöneticisi açılamadı"))
        }
        closePopup()
    }

    fun openTerminal() {
        closePopup()
        val terminal = launcher.state.value.apps.firstOrNull { "TerminalEmulator" in it.categories }
        if (terminal != null) launcher.launch(terminal) else message("Terminal uygulaması bulunamadı")
    }

    private fun scanDesktop(): List<DesktopItem> {
        val files = desktopDir.listFiles()?.filter { !it.name.startsWith(".") }.orEmpty()
        val desktops = System.getenv("XDG_CURRENT_DESKTOP").orEmpty().split(':').filter { it.isNotBlank() }
        return files.mapNotNull { f ->
            if (f.isFile && f.name.endsWith(".desktop")) {
                val text = try {
                    f.readText()
                } catch (e: java.io.IOException) {
                    return@mapNotNull null
                }
                val app = DesktopEntryParser.parse(text, f.name, f.absolutePath, scanner.locales, desktops, scanner::executableExists)
                    ?: return@mapNotNull null
                DesktopItem(f, app.name, app, app.icon ?: "application-x-executable", directory = false)
            } else {
                DesktopItem(f, f.name, null, iconFor(f), directory = f.isDirectory)
            }
        }.sortedWith(compareBy<DesktopItem>({ !it.directory }, { it.name.lowercase(Locale.forLanguageTag("tr")) }))
    }

    private fun iconFor(f: File): String {
        if (f.isDirectory) return "folder"
        return when (f.extension.lowercase()) {
            "png", "jpg", "jpeg", "gif", "webp", "bmp", "svg" -> "image-x-generic"
            "mp3", "ogg", "flac", "wav", "m4a", "opus" -> "audio-x-generic"
            "mp4", "mkv", "webm", "avi", "mov" -> "video-x-generic"
            "pdf" -> "application-pdf"
            "zip", "tar", "gz", "xz", "7z", "rar", "bz2", "zst" -> "package-x-generic"
            "odt", "doc", "docx", "rtf" -> "x-office-document"
            "ods", "xls", "xlsx", "csv" -> "x-office-spreadsheet"
            "odp", "ppt", "pptx" -> "x-office-presentation"
            "html", "htm" -> "text-html"
            "sh", "py", "kt", "js", "c", "cpp", "rs", "go", "java" -> "text-x-script"
            else -> "text-x-generic"
        }
    }

    private fun message(text: String) {
        scope.launch { _events.send(ShellEvent.Message(text)) }
    }

    private fun io(block: () -> Unit): Job = scope.launch {
        withContext(io) { block() }
        requestRefresh()
    }
}

private val NEW_WINDOW_ACTIONS = setOf("new-window", "NewWindow", "new-empty-window")

/** Exec takes files or addresses. */
private val TAKES_FILES = Regex("%[fFuU]")
private const val LAUNCH_SHOWN_MS = 8_000L
private const val NUMBERS_SHOWN_MS = 3_000L
private const val SCROLL_PAUSE_MS = 160L

/** Matches open windows to installed apps through WM_CLASS, the desktop id and the Exec name. */
class AppMatcher(apps: List<DesktopApp>) {
    private val byKey = HashMap<String, DesktopApp>()

    init {
        // Earlier keys win: StartupWMClass is exact, the others are heuristics.
        for (app in apps) app.startupWmClass?.lowercase()?.let { byKey.putIfAbsent(it, app) }
        for (app in apps) {
            val id = app.id.removeSuffix(".desktop").lowercase()
            byKey.putIfAbsent(id, app)
            byKey.putIfAbsent(id.substringAfterLast('.'), app)
        }
        for (app in apps) {
            val exe = app.exec.trim().split(Regex("\\s+")).firstOrNull { !it.contains('=') && it != "env" }
            exe?.substringAfterLast('/')?.lowercase()?.takeIf { it.isNotEmpty() }?.let { byKey.putIfAbsent(it, app) }
        }
        for (app in apps) byKey.putIfAbsent(app.name.lowercase(), app)
    }

    fun match(window: ClientWindow): DesktopApp? =
        listOf(window.wmClass, window.wmInstance).filter { it.isNotEmpty() }.firstNotNullOfOrNull { byKey[it] }
}

/** Title of the launcher window (see LauncherApp in Main.kt). */
const val LAUNCHER_TITLE = "Liquid Glass Launcher"
