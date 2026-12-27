package com.liquidglass.desktop.state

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
import com.liquidglass.desktop.data.CommandHistory
import com.liquidglass.desktop.state.search.ExternalSearch
import com.liquidglass.desktop.state.search.Providers
import com.liquidglass.desktop.state.search.SearchEngine
import com.liquidglass.desktop.state.search.SearchGroup
import com.liquidglass.desktop.state.search.SearchHit
import com.liquidglass.desktop.state.search.SearchProvider
import com.liquidglass.desktop.state.search.SettingsPage
import com.liquidglass.desktop.state.search.SettingsPages
import com.liquidglass.desktop.system.Autostart
import com.liquidglass.desktop.system.Clipboard
import com.liquidglass.desktop.system.RunCommand
import com.liquidglass.desktop.system.Shell
import com.liquidglass.search.Money
import com.liquidglass.search.QuickAnswer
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
    /** Search results by provider, in the order they are shown. */
    val groups: List<SearchGroup> = emptyList(),
    /** Slower providers are still looking. */
    val searching: Boolean = false,
    /** How many result rows fit on the screen. */
    val resultRows: Int = 12,
    /** Every search provider there is, for Settings. */
    val searchProviders: List<SearchProvider> = Providers.builtIn,
    /** The "run a command" box; null while it is closed. */
    val run: RunState? = null,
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
) {
    /** The results as the arrow keys walk through them. */
    val hits: List<SearchHit> by lazy(LazyThreadSafetyMode.PUBLICATION) { groups.flatMap { it.hits } }

    /** The wallpaper on the screen now. */
    val shownWallpaper: WallpaperImages? get() = if (settings.codeMode) codeWallpaper else wallpaper
    val pageSize: Int get() = settings.columns * settings.rows
    val pageCount: Int get() = if (homeApps.isEmpty()) 1 else (homeApps.size + pageSize - 1) / pageSize
    fun isFavorite(app: DesktopApp): Boolean = app.id in settings.favorites
    fun isOnHome(app: DesktopApp): Boolean = settings.homeApps?.contains(app.id) == true
}

/** Alt+F2: earlier commands, newest last, and why the last one did not start. */
@Immutable
data class RunState(val history: List<String> = emptyList(), val error: String? = null, val overLauncher: Boolean = false)

sealed interface LauncherEvent {
    data class Message(val text: String) : LauncherEvent
    data object PickWallpaper : LauncherEvent
    data class PickBackupFile(val save: Boolean) : LauncherEvent
    data object Quit : LauncherEvent
    /** Alt+F2, "r": the desktop shell starts again; the windows stay open. */
    data object RestartShell : LauncherEvent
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
    /** Files, other apps' results, emoji and exchange rates; null leaves only what needs no waiting (tests). */
    private val searchEngine: SearchEngine? = null,
    private val shell: Shell = Shell.System,
    private val copyText: (String) -> Boolean = Clipboard::copy,
    private val openFile: (File) -> Boolean = FileOpener::open,
) {
    private val _state = MutableStateFlow(LauncherUiState(visible = startVisible))
    val state: StateFlow<LauncherUiState> = _state.asStateFlow()

    private val _events = Channel<LauncherEvent>(Channel.BUFFERED)
    val events: Flow<LauncherEvent> = _events.receiveAsFlow()

    private var usage = UsageData()
    private var pages: List<SettingsPage> = emptyList()
    /** What the slower providers found for the text in the search box, by provider. */
    private var found: Map<String, List<SearchHit>> = emptyMap()
    private var searchJob: Job? = null
    private val runner = RunCommand(shell, launcher::inTerminal, openFile, openUrl)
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
            val external = if (searchEngine == null) emptyList() else withContext(io) { ExternalSearch.installed(apps) }
            pages = withContext(io) { SettingsPages.available(shell) }
            _state.update { recompute(it.copy(apps = apps, codeTools = tools, searchProviders = Providers.builtIn + external, loading = false)) }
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
        val groups = search(s)
        // Results that arrive late must not move the selection to another line.
        val selected = s.hits.getOrNull(s.selectedIndex)?.key?.takeIf { s.selectedIndex > 0 }
        val hits = groups.flatMap { it.hits }
        val kept = if (selected == null) -1 else hits.indexOfFirst { it.key == selected }
        return s.copy(
            favorites = favorites,
            homeApps = homeApps,
            suggestions = suggestions,
            library = library,
            groups = groups,
            selectedIndex = if (kept >= 0) kept else s.selectedIndex.coerceIn(0, (hits.size - 1).coerceAtLeast(0)),
            page = s.page.coerceIn(0, s.copy(homeApps = homeApps).pageCount - 1),
        )
    }

    /** The providers that answer at once, together with what the slower ones [found] so far. */
    private fun search(s: LauncherUiState): List<SearchGroup> {
        if (s.query.isBlank()) return emptyList()
        val on = s.searchProviders.filter { Providers.isOn(it, s.settings) }.mapTo(HashSet()) { it.id }
        val now = HashMap<String, List<SearchHit>>()
        if (Providers.APPS in on) now[Providers.APPS] = Search.rank(s.apps, s.query, usage.launches).map { SearchHit.App(it) }
        if (Providers.PAGES in on) now[Providers.PAGES] = SettingsPages.search(pages, s.query).map { SearchHit.Page(it) }
        if (Providers.ANSWERS in on) QuickAnswer.of(s.query)?.let { now[Providers.ANSWERS] = listOf(SearchHit.Result(it, Providers.ANSWERS)) }
        if (Providers.CURRENCY !in on && Providers.CURRENCY !in s.settings.searchOff && Money.parse(s.query) != null) {
            now[Providers.CURRENCY] = listOf(SearchHit.TurnOn(Providers.CURRENCY, "Kur çevirmeyi aç", "Kapalı. Açarsan günlük kur internetten, Avrupa Merkez Bankası'ndan indirilir"))
        }
        return Providers.groups(s.searchProviders, s.settings.searchOrder, now + found.filterKeys { it in on }, s.resultRows)
    }

    fun launch(app: DesktopApp, newWindow: Boolean = false) {
        scope.launch {
            val outcome = withContext(io) { if (newWindow) launcher.launchNewWindow(app) else launcher.launch(app) }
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
        clearSearch()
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
        clearSearch()
        _state.update { it.copy(settingsOpen = false, openCategory = null) }
        a.open(question)
    }

    // ---------------------------------------------------------------- search

    fun onQueryChange(query: String) {
        val trimmed = query.take(80)
        if (trimmed == _state.value.query) return
        searchJob?.cancel()
        found = emptyMap()
        val engine = searchEngine?.takeIf { trimmed.isNotBlank() }
        _state.update { recompute(it.copy(query = trimmed, selectedIndex = 0, openCategory = null, searching = engine != null)) }
        if (engine != null) searchJob = scope.launch { searchSlowly(engine, trimmed) }
    }

    private suspend fun searchSlowly(engine: SearchEngine, query: String) {
        val s = _state.value
        val arrived = Channel<Pair<String, List<SearchHit>>>(Channel.UNLIMITED)
        kotlinx.coroutines.coroutineScope {
            launch {
                engine.search(query, s.settings, s.searchProviders) { id, hits -> arrived.trySend(id to hits) }
                arrived.close()
            }
            for (group in arrived) {
                found = found + group
                _state.update { if (it.query == query) recompute(it) else it }
            }
        }
        _state.update { if (it.query == query) it.copy(searching = false) else it }
    }

    private fun clearSearch() = onQueryChange("")

    /** The screen says how many rows it has room for. */
    fun setResultRows(rows: Int) {
        if (rows == _state.value.resultRows || rows < 1) return
        _state.update { recompute(it.copy(resultRows = rows)) }
    }

    fun moveSelection(delta: Int) {
        _state.update { s ->
            if (s.hits.isEmpty()) s else s.copy(selectedIndex = (s.selectedIndex + delta).mod(s.hits.size))
        }
    }

    /** Enter in the search field: opens the selected result, or asks the assistant when nothing matched. */
    fun launchSelected(newWindow: Boolean = false) {
        val s = _state.value
        val hit = s.hits.getOrNull(s.selectedIndex)
        when {
            hit != null -> open(hit, newWindow)
            s.query.isNotBlank() && s.assistantAvailable -> askAssistant(s.query)
        }
    }

    fun open(hit: SearchHit, newWindow: Boolean = false) {
        when (hit) {
            is SearchHit.App -> launch(hit.app, newWindow)
            is SearchHit.Result -> copyAndHide(hit.answer.copy)
            is SearchHit.Emoji -> copyAndHide(hit.symbol)
            is SearchHit.TurnOn -> {
                val provider = _state.value.searchProviders.first { it.id == hit.id }
                updateSettings { Providers.choose(provider, true, it) }
                repeatSearch()
            }
            is SearchHit.Page -> if (hit.page.id == SettingsPages.OWN) {
                clearSearch()
                openSettings(true)
            } else {
                openAndHide("${hit.page.title} ayarları açılamadı") { shell.detach(hit.page.command) }
            }
            is SearchHit.FileHit -> openAndHide("Açılamadı: ${hit.file.name}") { openFile(hit.file) }
            is SearchHit.External -> {
                val query = _state.value.query
                hit.clipboard?.let(copyText)
                scope.launch { searchEngine?.activate(hit, query) }
                afterOpening()
            }
        }
    }

    /** A provider's name was clicked: the search goes on inside that application. */
    fun continueSearchIn(group: SearchGroup) {
        val source = group.external ?: return
        val query = _state.value.query
        scope.launch {
            if (searchEngine?.continueIn(source, query) != true) group.app?.let { launch(it) }
        }
        afterOpening()
    }

    fun showInFolder(hit: SearchHit.FileHit) = openAndHide("Klasör açılamadı") { hit.file.parentFile?.let(openFile) == true }

    fun copy(text: String) {
        val message = if (copyText(text)) "Panoya kopyalandı" else "Panoya kopyalanamadı"
        scope.launch { _events.send(LauncherEvent.Message(message)) }
    }

    /** Stays a moment, so that the message can be read. */
    private fun copyAndHide(text: String) {
        if (!copyText(text)) return copy(text)
        scope.launch {
            _events.send(LauncherEvent.Message("Panoya kopyalandı: $text"))
            delay(COPIED_MS)
            afterOpening()
        }
    }

    private fun openAndHide(problem: String, start: () -> Boolean) {
        scope.launch {
            if (withContext(io) { start() }) afterOpening() else _events.send(LauncherEvent.Message(problem))
        }
    }

    private fun afterOpening() {
        clearSearch()
        if (_state.value.settings.hideOnLaunch) hide()
    }

    /** After a change of the providers while something is typed. */
    private fun repeatSearch() {
        val query = _state.value.query
        onQueryChange("")
        onQueryChange(query)
    }

    // --------------------------------------------------------- run a command

    /** Alt+F2. */
    fun openRun() {
        scope.launch {
            val history = withContext(io) { store.loadCommands().commands }
            val overLauncher = _state.value.visible
            show()
            _state.update { it.copy(run = RunState(history, overLauncher = overLauncher), settingsOpen = false) }
        }
    }

    fun closeRun() {
        val run = _state.value.run ?: return
        _state.update { it.copy(run = null) }
        if (!run.overLauncher) hide()
    }

    fun runCommand(line: String, terminal: Boolean = false) {
        val text = line.trim()
        val run = _state.value.run ?: return
        if (text == "r" || text == "restart") {
            scope.launch { _events.send(LauncherEvent.RestartShell) }
            return closeRun()
        }
        scope.launch {
            val problem = withContext(io) { runner.run(text, terminal) }
            if (problem != null) {
                _state.update { it.copy(run = it.run?.copy(error = problem)) }
                return@launch
            }
            if (!_state.value.settings.searchPrivate) {
                withContext(io) { store.saveCommands(CommandHistory(RunCommand.remember(run.history, text))) }
            }
            hide()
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
            s.run != null -> closeRun()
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
    }

    fun hide() {
        assistant?.close()
        clearSearch()
        searchEngine?.release()
        _state.update { it.copy(visible = false, run = null, settingsOpen = false, openCategory = null, restore = null) }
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

private const val COPIED_MS = 900L

/** Longer than the circle takes to close, in every window that shows it. */
private const val CODE_PAGE_LINGER_MS = 1_200L
