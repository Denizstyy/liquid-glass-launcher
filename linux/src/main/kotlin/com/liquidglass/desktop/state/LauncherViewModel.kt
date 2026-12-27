package com.liquidglass.desktop.state

import com.liquidglass.desktop.model.MotionLevel
import com.liquidglass.desktop.system.SystemMotion
import androidx.compose.runtime.Immutable
import com.liquidglass.backup.BackupException
import com.liquidglass.code.CodeApp
import com.liquidglass.code.CodeSuggestion
import com.liquidglass.code.CodeSuggestions
import com.liquidglass.code.CodeToolbox
import com.liquidglass.code.CodeTools
import com.liquidglass.desktop.ai.DesktopTini
import com.liquidglass.desktop.ai.DesktopTiniParts
import com.liquidglass.desktop.data.JsonFileStore
import com.liquidglass.desktop.data.UsageData
import com.liquidglass.desktop.desktop.AppLauncher
import com.liquidglass.desktop.desktop.AppScanner
import com.liquidglass.desktop.model.AppCategory
import com.liquidglass.desktop.model.BatteryStatus
import com.liquidglass.desktop.model.DesktopApp
import com.liquidglass.desktop.model.LauncherSettings
import com.liquidglass.desktop.model.MediaInfo
import com.liquidglass.desktop.model.ThemeMode
import com.liquidglass.desktop.model.ViewMode
import com.liquidglass.desktop.system.Autostart
import com.liquidglass.desktop.system.CodeWallpaper
import com.liquidglass.desktop.system.FileOpener
import com.liquidglass.desktop.system.BatteryReader
import com.liquidglass.desktop.system.DirWatcher
import com.liquidglass.desktop.system.MediaSource
import com.liquidglass.desktop.system.PowerActions
import com.liquidglass.desktop.system.WallpaperImages
import com.liquidglass.desktop.system.WallpaperLocator
import com.liquidglass.desktop.system.WallpaperProcessor
import com.liquidglass.desktop.system.selfCommand
import com.liquidglass.tini.AiApp
import com.liquidglass.tini.AiEngine
import com.liquidglass.tini.AssistantViewModel
import com.liquidglass.tini.ModelState
import com.liquidglass.tini.TiniServerException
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
import java.io.IOException

@Immutable
data class LauncherUiState(
    val loading: Boolean = true,
    val visible: Boolean = true,
    val apps: List<DesktopApp> = emptyList(),
    val query: String = "",
    val results: List<DesktopApp> = emptyList(),
    val selectedIndex: Int = 0,
    val viewMode: ViewMode = ViewMode.HOME,
    val page: Int = 0,
    val settings: LauncherSettings = LauncherSettings(),
    val settingsOpen: Boolean = false,
    val openCategory: AppCategory? = null,
    val favorites: List<DesktopApp> = emptyList(),
    /** The apps on the home pages: the user's picks, never every installed app. */
    val homeApps: List<DesktopApp> = emptyList(),
    val suggestions: List<DesktopApp> = emptyList(),
    val library: List<Pair<AppCategory, List<DesktopApp>>> = emptyList(),
    val battery: BatteryStatus? = null,
    val media: MediaInfo? = null,
    val wallpaper: WallpaperImages? = null,
    val autostart: Boolean = false,
    val focusSearchTick: Int = 0,
    val assistantAvailable: Boolean = false,
    /** Installed security, network, terminal and coding apps, and tools worth adding. */
    val codeTools: CodeToolbox<DesktopApp> = CodeToolbox(),
    /** Code mode's page of source code; null while the mode is off. */
    val codeWallpaper: WallpaperImages? = null,
    /** A backup the user picked, waiting for their yes. */
    val restore: RestorePreview? = null,
    /** Animations are turned off for the whole desktop. */
    val systemStill: Boolean = false,
) {
    /** The user's choice, lowered when the system's animations are off. */
    val motion: MotionLevel get() = if (systemStill) MotionLevel.REDUCED else settings.motion
    /** The wallpaper on the screen now. */
    val shownWallpaper: WallpaperImages? get() = if (settings.codeMode) codeWallpaper else wallpaper
    val pageSize: Int get() = settings.columns * settings.rows
    val pageCount: Int get() = if (homeApps.isEmpty()) 1 else (homeApps.size + pageSize - 1) / pageSize
    fun isFavorite(app: DesktopApp): Boolean = app.id in settings.favorites
    fun isOnHome(app: DesktopApp): Boolean = settings.homeApps?.contains(app.id) == true
}

sealed interface LauncherEvent {
    data class Message(val text: String) : LauncherEvent
    data object PickWallpaper : LauncherEvent
    data class PickBackupFile(val save: Boolean) : LauncherEvent
    data object Quit : LauncherEvent
}

/**
 * Single source of truth for the launcher window. The UI renders [state] and calls the action
 * functions; one-shot effects (messages, file picker, quit) go through [events].
 */
class LauncherViewModel(
    private val scope: CoroutineScope,
    private val scanner: AppScanner = AppScanner(),
    private val launcher: AppLauncher = AppLauncher(scanner),
    private val store: JsonFileStore,
    private val battery: BatteryReader = BatteryReader(),
    private val mediaSource: MediaSource = MediaSource(),
    private val wallpaperLocator: WallpaperLocator = WallpaperLocator(),
    private val autostart: Autostart = Autostart(),
    private val io: CoroutineDispatcher = Dispatchers.IO,
    startVisible: Boolean = true,
    /** Tini's model, engine and controls; null where there is no assistant (tests). */
    private val tini: DesktopTiniParts? = null,
    /** Where wallpapers painted for the user go. */
    private val wallpaperDir: java.io.File? = null,
    /** Paints code mode's page for a blur radius. */
    private val paintCode: (Int) -> WallpaperImages = CodeWallpaper::create,
    private val openUrl: (String) -> Boolean = FileOpener::openUrl,
    private val systemMotion: SystemMotion = SystemMotion(),
) {
    private val _state = MutableStateFlow(LauncherUiState(visible = startVisible))
    val state: StateFlow<LauncherUiState> = _state.asStateFlow()

    private val _events = Channel<LauncherEvent>(Channel.BUFFERED)
    val events: Flow<LauncherEvent> = _events.receiveAsFlow()

    private var usage = UsageData()
    private var wallpaperJob: Job? = null
    private var codeWallpaperJob: Job? = null
    /** One writer, latest value only: quick changes in a row never save an older one last. */
    private val settingsWrites = Channel<LauncherSettings>(Channel.CONFLATED)

    init {
        scope.launch { for (settings in settingsWrites) withContext(io) { store.saveSettings(settings) } }
    }

    /** Before the process ends: a change made a moment ago is not lost. */
    fun saveNow() {
        settingsWrites.tryReceive().getOrNull()?.let(store::saveSettings)
    }

    private fun LauncherSettings.keepsTini() = assistantEnabled && tiniKeepLoaded

    /** Chat with Tini; null when there is no [tini]. */
    val assistant: AssistantViewModel? = tini?.let { parts ->
        parts.settings = { _state.value.settings }
        AssistantViewModel(
            scope = scope,
            model = parts.model,
            apps = { _state.value.apps.map { AiApp(it.id, it.name, it.comment ?: it.genericName) } },
            openApp = ::launchForAssistant,
            onClose = {},
            engine = AiEngine(
                device = DesktopTini,
                controls = parts.controls,
                endpoint = { active ->
                    if (parts.model.state.value != ModelState.Ready) throw TiniServerException("Tini'nin modeli henüz indirilmedi.")
                    parts.server.ensureRunning(parts.model.file, active)
                },
                onTurnEnd = parts.server::done,
            ),
            io = io,
            lockScreen = LockerCustomizer(
                read = { _state.value.settings },
                update = { transform -> updateSettings(transform) },
                locker = { PowerActions().lockerName() },
            ),
            look = DesktopCustomizer(
                read = { _state.value.settings },
                update = { transform -> updateSettings(transform) },
                paintWallpaper = { top, bottom -> wallpaperDir?.let { WallpaperPainter(it).paint(top, bottom) } },
            ),
            keepLoaded = { _state.value.settings.keepsTini() && parts.roomToPreload() },
        )
    }

    /** Settings: stops the engine and frees the disk space the model takes. */
    fun deleteAssistantModel() {
        val parts = tini ?: return
        scope.launch {
            assistant?.stop()
            withContext(io) {
                parts.server.stop()
                parts.model.delete()
            }
        }
    }

    fun start() {
        readSystemMotion()
        tini?.let { parts ->
            scope.launch {
                withContext(io) { parts.stopLeftover() }
                parts.start()
            }
        }
        scope.launch {
            val (settings, savedUsage, auto) = withContext(io) { Triple(store.loadSettings(), store.loadUsage(), autostart.isEnabled()) }
            usage = savedUsage
            _state.update { it.copy(settings = settings, viewMode = settings.defaultView, autostart = auto, assistantAvailable = assistant != null && settings.assistantEnabled) }
            // After the settings: they say whether the model is loaded at start.
            assistant?.start()
            reloadApps()
            reloadWallpaper()
            if (settings.codeMode) prepareCodeWallpaper()
        }
        scope.launch {
            var last = withContext(io) { scanner.fingerprint() }
            // Installs and removals are reported by the kernel; the slow poll catches directories
            // that did not exist yet (a first Flatpak) and file systems without notifications.
            val changes = Channel<Unit>(Channel.CONFLATED)
            val watcher = DirWatcher(withContext(io) { scanner.watchDirs() })
            val watching = withContext(io) { watcher.start { changes.trySend(Unit) } }
            while (isActive) {
                withTimeoutOrNull(if (watching) 60_000L else 5_000L) { changes.receive() }
                delay(400) // let a package manager finish writing a burst of files
                while (changes.tryReceive().isSuccess) { /* drain */ }
                val now = withContext(io) { scanner.fingerprint() }
                if (now != last) {
                    last = now
                    reloadApps()
                }
            }
        }
        scope.launch {
            while (isActive) {
                val b = withContext(io) { battery.read() }
                if (b != _state.value.battery) _state.update { it.copy(battery = b) }
                withContext(io) { tini?.checkMemory() }
                delay(30_000)
            }
        }
        scope.launch {
            while (isActive) {
                if (_state.value.visible && _state.value.settings.showWidgets) {
                    val m = withContext(io) { mediaSource.read() }
                    // Unchanged values would still recompose the widgets every two seconds.
                    if (m != _state.value.media) _state.update { it.copy(media = m) }
                }
                delay(2_000)
            }
        }
    }

    // ------------------------------------------------------------------ apps

    fun reloadApps() {
        scope.launch {
            val (apps, tools) = withContext(io) { scanner.scan().let { it to codeTools(it) } }
            _state.update { recompute(it.copy(apps = apps, codeTools = tools, loading = false)) }
            // First run (or an older settings file): the home page starts with system apps only.
            if (_state.value.settings.homeApps == null && apps.isNotEmpty()) {
                updateSettings { it.copy(homeApps = HomeApps.starting(apps)) }
            }
        }
    }

    private fun codeTools(apps: List<DesktopApp>): CodeToolbox<DesktopApp> =
        CodeTools.build(apps, CodeSuggestions.linux) { CodeApp(it.id, it.name, it.categories, isGame = "Game" in it.categories) }

    private fun recompute(s: LauncherUiState): LauncherUiState {
        val byId = s.apps.associateBy { it.id }
        val favorites = s.settings.favorites.mapNotNull { byId[it] }
        val homeApps = s.settings.homeApps.orEmpty().mapNotNull { byId[it] }
        val suggestions = usage.launches.entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenByDescending { usage.lastLaunch[it.key] ?: 0L })
            .mapNotNull { byId[it.key] }
            .take(s.settings.columns.coerceAtMost(8))
        val library = s.apps.groupBy { AppCategory.of(it) }
            .toList()
            .sortedBy { it.first.ordinal }
        val results = Search.rank(s.apps, s.query, usage.launches)
        return s.copy(
            favorites = favorites,
            homeApps = homeApps,
            suggestions = suggestions,
            library = library,
            results = results,
            selectedIndex = s.selectedIndex.coerceIn(0, (results.size - 1).coerceAtLeast(0)),
            page = s.page.coerceIn(0, s.copy(homeApps = homeApps).pageCount - 1),
        )
    }

    fun launch(app: DesktopApp) {
        scope.launch {
            val outcome = withContext(io) { launcher.launch(app) }
            when (outcome) {
                AppLauncher.Outcome.Started -> onLaunched(app)
                is AppLauncher.Outcome.Failed -> _events.send(LauncherEvent.Message("${app.name} açılamadı: ${outcome.reason}"))
            }
        }
    }

    private suspend fun onLaunched(app: DesktopApp) {
        usage = usage.copy(
            launches = usage.launches + (app.id to ((usage.launches[app.id] ?: 0) + 1)),
            lastLaunch = usage.lastLaunch + (app.id to System.currentTimeMillis()),
        )
        val snapshot = usage
        withContext(io) { store.saveUsage(snapshot) }
        _state.update { recompute(it.copy(query = "", selectedIndex = 0)) }
        if (_state.value.settings.hideOnLaunch) hide()
    }

    /** Called by the assistant on a worker thread; blocks while the app starts. */
    private fun launchForAssistant(id: String): String? {
        val app = _state.value.apps.firstOrNull { it.id == id } ?: return null
        return when (launcher.launch(app)) {
            AppLauncher.Outcome.Started -> {
                scope.launch {
                    // Let the answer finish rendering before the window goes away.
                    delay(900)
                    onLaunched(app)
                }
                app.name
            }
            is AppLauncher.Outcome.Failed -> null
        }
    }

    /** Opens the assistant, sending [question] when given. */
    fun askAssistant(question: String? = null) {
        val a = assistant ?: return
        if (!_state.value.settings.assistantEnabled) {
            scope.launch { _events.send(LauncherEvent.Message("Asistan ayarlardan kapatılmış")) }
            return
        }
        _state.update { it.copy(query = "", results = emptyList(), settingsOpen = false, openCategory = null) }
        a.open(question)
    }

    // ---------------------------------------------------------------- search

    fun onQueryChange(query: String) {
        val trimmed = query.take(80)
        _state.update { recompute(it.copy(query = trimmed, selectedIndex = 0, openCategory = null)) }
    }

    fun moveSelection(delta: Int) {
        _state.update { s ->
            if (s.results.isEmpty()) s else s.copy(selectedIndex = (s.selectedIndex + delta).mod(s.results.size))
        }
    }

    /** Enter in the search field: opens the selected app, or asks the assistant when nothing matched. */
    fun launchSelected() {
        val s = _state.value
        val app = s.results.getOrNull(s.selectedIndex)
        when {
            app != null -> launch(app)
            s.query.isNotBlank() && s.assistantAvailable -> askAssistant(s.query)
        }
    }

    // ------------------------------------------------------------ navigation

    fun setPage(page: Int) {
        _state.update { it.copy(page = page.coerceIn(0, it.pageCount - 1)) }
    }

    fun setViewMode(mode: ViewMode) {
        _state.update { it.copy(viewMode = mode, openCategory = null) }
    }

    fun openCategory(category: AppCategory?) {
        _state.update { it.copy(openCategory = category) }
    }

    /** Escape: closes the innermost thing; hides the window when nothing is open. */
    fun onEscape() {
        val s = _state.value
        when {
            assistant?.state?.value?.open == true -> assistant.close()
            s.restore != null -> cancelRestore()
            s.settingsOpen -> _state.update { it.copy(settingsOpen = false) }
            s.openCategory != null -> _state.update { it.copy(openCategory = null) }
            s.query.isNotEmpty() -> onQueryChange("")
            else -> hide()
        }
    }

    // ------------------------------------------------------------ visibility

    fun show(focusSearch: Boolean = false) {
        _state.update { s ->
            s.copy(
                visible = true,
                page = if (s.visible) s.page else 0,
                focusSearchTick = if (focusSearch || !s.visible) s.focusSearchTick + 1 else s.focusSearchTick,
            )
        }
        readSystemMotion()
    }

    private fun readSystemMotion() {
        scope.launch {
            val off = withContext(io) { systemMotion.isOff() }
            _state.update { it.copy(systemStill = off) }
        }
    }

    fun hide() {
        assistant?.close()
        _state.update { it.copy(visible = false, query = "", results = emptyList(), settingsOpen = false, openCategory = null, restore = null) }
    }

    fun toggle() {
        if (_state.value.visible) hide() else show(focusSearch = true)
    }

    fun requestQuit() {
        scope.launch { _events.send(LauncherEvent.Quit) }
    }

    // ------------------------------------------------------------- favorites

    fun toggleFavorite(app: DesktopApp) {
        updateSettings { s ->
            if (app.id in s.favorites) {
                s.copy(favorites = s.favorites - app.id)
            } else if (s.favorites.size >= LauncherSettings.MAX_FAVORITES) {
                scope.launch { _events.send(LauncherEvent.Message("Dock en fazla ${LauncherSettings.MAX_FAVORITES} uygulama alır")) }
                s
            } else {
                s.copy(favorites = s.favorites + app.id)
            }
        }
    }

    // ------------------------------------------------------------- home page

    fun toggleHome(app: DesktopApp) {
        val current = _state.value.settings.homeApps.orEmpty()
        if (app.id in current) {
            updateSettings { it.copy(homeApps = current - app.id) }
            scope.launch { _events.send(LauncherEvent.Message("${app.name} ana ekrandan kaldırıldı; Kütüphane'de duruyor")) }
        } else if (current.size >= LauncherSettings.MAX_HOME_APPS) {
            scope.launch { _events.send(LauncherEvent.Message("Ana ekran dolu")) }
        } else {
            updateSettings { it.copy(homeApps = current + app.id) }
            val s = _state.value
            val page = (s.homeApps.indexOfFirst { it.id == app.id }.coerceAtLeast(0)) / s.pageSize
            _state.update { it.copy(page = page) }
            scope.launch { _events.send(LauncherEvent.Message("${app.name} ana ekrana eklendi")) }
        }
    }

    /** Back to the starting system apps. Apps are not uninstalled. */
    fun resetHome() {
        updateSettings { it.copy(homeApps = HomeApps.starting(_state.value.apps)) }
        _state.update { it.copy(page = 0) }
    }

    fun moveFavorite(app: DesktopApp, delta: Int) {
        updateSettings { s ->
            val list = s.favorites.toMutableList()
            val from = list.indexOf(app.id)
            if (from < 0) return@updateSettings s
            val to = (from + delta).coerceIn(0, list.size - 1)
            list.add(to, list.removeAt(from))
            s.copy(favorites = list)
        }
    }

    // -------------------------------------------------------------- settings

    fun openSettings(open: Boolean) {
        _state.update { it.copy(settingsOpen = open, restore = null) }
    }

    /** Safe from any thread: Tini changes settings while it answers. */
    @Synchronized
    fun updateSettings(transform: (LauncherSettings) -> LauncherSettings) {
        val before = _state.value.settings
        var after = transform(before).sanitized()
        if (after == before) return
        // A new theme or wallpaper could not be seen behind code mode, so choosing one ends it.
        if (before.codeMode && (after.theme != before.theme || after.wallpaperPath != before.wallpaperPath)) {
            after = after.copy(codeMode = false)
        }
        _state.update { recompute(it.copy(settings = after, assistantAvailable = assistant != null && after.assistantEnabled)) }
        settingsWrites.trySend(after)
        val keep = after.keepsTini()
        if (keep != before.keepsTini() && tini != null) {
            scope.launch(io) { tini.server.onKeepLoadedChanged() }
            if (keep) assistant?.warmUp()
        }
        if (after.blurRadius != before.blurRadius || after.wallpaperPath != before.wallpaperPath || after.theme != before.theme) {
            reloadWallpaper()
        }
        if (after.codeMode && after.blurRadius != before.blurRadius) prepareCodeWallpaper()
        if (before.codeMode && !after.codeMode) releaseCodeWallpaper()
    }

    // ---------------------------------------------------------------- backup

    fun pickBackupFile(save: Boolean) {
        scope.launch { _events.send(LauncherEvent.PickBackupFile(save)) }
    }

    /** The file dialog's answer: writes a backup there, or reads it and asks before restoring. */
    fun onBackupFilePicked(save: Boolean, file: File?, appVersion: String) {
        if (file == null) return
        scope.launch {
            val s = _state.value
            try {
                if (save) {
                    withContext(io) { DesktopBackup.save(DesktopBackup.create(s.settings, s.apps, appVersion), file) }
                    _events.send(LauncherEvent.Message("Yedek kaydedildi: ${file.path}"))
                } else {
                    val preview = withContext(io) { DesktopBackup.preview(DesktopBackup.load(file), s.settings, s.apps) }
                    _state.update { it.copy(restore = preview) }
                }
            } catch (e: BackupException) {
                _events.send(LauncherEvent.Message(e.message.orEmpty()))
            } catch (e: IOException) {
                _events.send(LauncherEvent.Message(if (save) "Yedek bu klasöre yazılamadı" else "Yedek dosyası açılamadı"))
            }
        }
    }

    fun cancelRestore() {
        _state.update { it.copy(restore = null) }
    }

    fun confirmRestore() {
        val backup = _state.value.restore?.backup ?: return
        cancelRestore()
        updateSettings { DesktopBackup.apply(backup, it) }
        scope.launch { _events.send(LauncherEvent.Message("Yedek geri yüklendi")) }
    }

    // ------------------------------------------------------------- code mode

    /** Security and coding tools over a page of code; everything the user set up stays stored as it is. */
    fun enterCodeMode() {
        if (_state.value.settings.codeMode) return
        prepareCodeWallpaper()
        onQueryChange("")
        updateSettings { it.copy(codeMode = true) }
    }

    fun exitCodeMode() {
        onQueryChange("")
        updateSettings { it.copy(codeMode = false) }
    }

    private fun prepareCodeWallpaper() {
        codeWallpaperJob?.cancel()
        codeWallpaperJob = scope.launch {
            val page = withContext(io) { paintCode(_state.value.settings.blurRadius) }
            _state.update { it.copy(codeWallpaper = page) }
        }
    }

    /** Frees the page once the mode has folded away on the screen. */
    private fun releaseCodeWallpaper() {
        codeWallpaperJob?.cancel()
        codeWallpaperJob = scope.launch {
            delay(CODE_PAGE_LINGER_MS)
            _state.update { if (it.settings.codeMode) it else it.copy(codeWallpaper = null) }
        }
    }

    /** The page a missing tool can be installed from. */
    fun openSuggestion(tool: CodeSuggestion) {
        scope.launch {
            if (!withContext(io) { openUrl(tool.url) }) {
                _events.send(LauncherEvent.Message("Tarayıcı açılamadı. Adres: ${tool.url}"))
            } else if (_state.value.settings.hideOnLaunch) {
                hide()
            }
        }
    }

    fun setTheme(theme: ThemeMode) = updateSettings { it.copy(theme = theme) }

    fun pickWallpaper() {
        scope.launch { _events.send(LauncherEvent.PickWallpaper) }
    }

    fun onWallpaperPicked(path: String?) {
        if (path == null) return
        val ext = File(path).extension.lowercase()
        if (ext !in WallpaperLocator.IMAGE_EXTENSIONS) {
            scope.launch { _events.send(LauncherEvent.Message("Desteklenmeyen görsel türü: .$ext")) }
            return
        }
        updateSettings { it.copy(wallpaperPath = path) }
    }

    fun resetWallpaper() = updateSettings { it.copy(wallpaperPath = null) }

    fun setAutostart(enabled: Boolean) {
        scope.launch {
            val ok = withContext(io) { autostart.setEnabled(enabled, selfCommand()) }
            val actual = withContext(io) { autostart.isEnabled() }
            _state.update { it.copy(autostart = actual) }
            if (!ok) _events.send(LauncherEvent.Message("Otomatik başlatma ayarı yazılamadı"))
        }
    }

    fun mediaPlayPause() = mediaCommand { mediaSource.playPause() }
    fun mediaNext() = mediaCommand { mediaSource.next() }
    fun mediaPrevious() = mediaCommand { mediaSource.previous() }

    private fun mediaCommand(block: () -> Unit) {
        scope.launch {
            withContext(io) { block() }
            delay(250)
            val m = withContext(io) { mediaSource.read() }
            _state.update { it.copy(media = m) }
        }
    }

    private fun reloadWallpaper() {
        wallpaperJob?.cancel()
        wallpaperJob = scope.launch {
            val settings = _state.value.settings
            val images = withContext(io) {
                val custom = settings.wallpaperPath?.let(::File)?.takeIf { it.isFile }
                val file = custom ?: wallpaperLocator.locate(settings.theme == ThemeMode.DARK)
                file?.let { WallpaperProcessor.process(it, settings.blurRadius) }
            }
            _state.update { it.copy(wallpaper = images) }
            if (settings.wallpaperPath != null && images?.source != File(settings.wallpaperPath).absolutePath) {
                _events.send(LauncherEvent.Message("Duvar kağıdı okunamadı, sistem duvar kağıdı kullanılıyor"))
            }
        }
    }
}

/** Longer than the circle takes to close, in every window that shows it. */
private const val CODE_PAGE_LINGER_MS = 1_200L
