package com.liquidglass.launcher.ui.screens.home

import com.liquidglass.launcher.model.UnusedApps
import com.liquidglass.launcher.model.UnusedApp
import com.liquidglass.launcher.data.apps.ScreenTime
import com.liquidglass.launcher.ai.ScreenTalk
import com.liquidglass.launcher.ui.widgets.ScreenTimeShown
import com.liquidglass.launcher.model.LessonReminders
import com.liquidglass.tini.Words
import com.liquidglass.launcher.model.Habits
import com.liquidglass.launcher.model.Person
import com.liquidglass.launcher.model.People
import android.provider.ContactsContract.CommonDataKinds.Phone
import com.liquidglass.launcher.model.StudyTime
import com.liquidglass.launcher.model.BackdropSource
import com.liquidglass.launcher.customize.GlassWallpaper
import com.liquidglass.launcher.reminder.TodoReminder
import com.liquidglass.launcher.data.search.HomeNote
import com.liquidglass.launcher.model.FocusMode
import android.os.SystemClock
import java.time.ZonedDateTime
import com.liquidglass.tini.DeviceControls
import com.liquidglass.tini.DeviceCommand
import com.liquidglass.tini.ControlResult
import com.liquidglass.launcher.model.TodoList
import com.liquidglass.launcher.ai.HomeLists
import com.liquidglass.launcher.update.isMetered
import com.liquidglass.launcher.ui.screens.assistant.ModelDownload
import com.liquidglass.launcher.model.DoubleTapAction
import com.liquidglass.launcher.lock.TorchController
import com.liquidglass.launcher.model.Timetable
import com.liquidglass.launcher.data.apps.AppShortcuts
import com.liquidglass.launcher.model.AccentColor
import android.content.pm.LauncherApps
import java.time.LocalDateTime
import com.liquidglass.launcher.ui.widgets.AppSuggestions
import com.liquidglass.launcher.data.apps.AppHabits
import com.liquidglass.launcher.data.notifications.NotificationButton
import com.liquidglass.launcher.data.notifications.LockNotification
import com.liquidglass.launcher.model.SwipeDownAction
import android.provider.AlarmClock
import android.app.KeyguardManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Rect
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.liquidglass.launcher.ai.PhoneTini
import com.liquidglass.backup.Backup
import com.liquidglass.backup.BackupException
import com.liquidglass.backup.BackupFormat
import com.liquidglass.backup.BackupPlatform
import com.liquidglass.code.CodeApp
import com.liquidglass.code.CodeSuggestion
import com.liquidglass.code.CodeSuggestions
import com.liquidglass.code.CodeToolbox
import com.liquidglass.code.CodeTools
import com.liquidglass.tini.AiApp
import com.liquidglass.tini.AiEngine
import com.liquidglass.tini.AssistantViewModel
import com.liquidglass.tini.TiniServerException
import com.liquidglass.launcher.AppContainer
import com.liquidglass.launcher.BuildConfig
import com.liquidglass.launcher.data.backup.LocalBackup
import com.liquidglass.launcher.data.backup.PhoneBackup
import com.liquidglass.launcher.customize.PhoneCustomizer
import com.liquidglass.launcher.customize.WallpaperPainter
import com.liquidglass.launcher.lock.LockScreenCustomizer
import com.liquidglass.launcher.lock.ScreenLockService
import com.liquidglass.launcher.data.apps.turkishOrder
import com.liquidglass.launcher.model.HomePage
import com.liquidglass.launcher.data.apps.AppLibraryBuilder
import com.liquidglass.launcher.data.apps.AppSearchEngine
import com.liquidglass.launcher.data.search.DirectAction
import com.liquidglass.launcher.data.search.LauncherSetting
import com.liquidglass.launcher.data.search.PhoneSetting
import com.liquidglass.launcher.data.search.SettingsSection
import com.liquidglass.launcher.data.search.SearchAnswer
import com.liquidglass.launcher.data.search.SearchAnswers
import com.liquidglass.launcher.data.apps.AppShortcut
import com.liquidglass.launcher.data.apps.PinnedItem
import com.liquidglass.launcher.data.apps.AppsSnapshot
import com.liquidglass.launcher.data.apps.IconPackInfo
import com.liquidglass.launcher.data.apps.LibraryState
import com.liquidglass.launcher.data.apps.SearchResults
import com.liquidglass.launcher.data.widgets.WidgetProviderEntry
import com.liquidglass.launcher.model.AppCategory
import com.liquidglass.launcher.model.AppInfo
import com.liquidglass.launcher.model.BuiltInWidgetType
import com.liquidglass.launcher.model.GridConfig
import com.liquidglass.launcher.model.HomeItem
import com.liquidglass.launcher.model.isWidget
import com.liquidglass.launcher.model.singleWidgets
import com.liquidglass.launcher.model.appKeys
import com.liquidglass.launcher.model.LauncherLayout
import com.liquidglass.launcher.model.LauncherSettings
import com.liquidglass.launcher.model.WorldCity
import com.liquidglass.launcher.model.toConfig
import com.liquidglass.launcher.ui.theme.CodeWallpaper
import com.liquidglass.launcher.ui.theme.WallpaperState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.liquidglass.launcher.data.apps.OwnIcon
import com.liquidglass.launcher.data.apps.OwnPictures
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream

/** Transient top-level layers. Folders are tracked separately (they stack under search). */
sealed interface Overlay {
    data object None : Overlay
    data object Search : Overlay
    data object Settings : Overlay
    /** [app]: only the widgets of that app. */
    data class WidgetPicker(val app: AppInfo? = null) : Overlay
    data class RemoveConfirm(val itemId: String) : Overlay
    data object ResetConfirm : Overlay
    data object SettingsResetConfirm : Overlay
    /** Tini's model takes over a gigabyte to fetch again. */
    data object ModelDeleteConfirm : Overlay
    /** A backup was picked; [text] says what restoring it would do. */
    data class RestoreConfirm(val backup: Backup, val text: String) : Overlay
    /** Why locking by a double tap needs an accessibility service, before Android asks for it. */
    data class ScreenLockAccess(val fromSettings: Boolean) : Overlay
    data object Assistant : Overlay
    /** Which cities the world clock shows. */
    data object WorldCities : Overlay
    /** Writing a note, or setting up a countdown. */
    data class EditWidget(val itemId: String) : Overlay
    /** The widgets of a stack, to order, take out or remove. */
    data class WidgetStack(val itemId: String) : Overlay
    data class RenameApp(val appKey: String) : Overlay
    /** Answering notification [key] with its button number [button]. */
    data class Reply(val key: String, val button: Int, val to: String, val message: String) : Overlay
    data class ChangeCategory(val appKey: String) : Overlay
    data class ChangeIcon(val appKey: String) : Overlay
    /** The hidden apps, to bring them back. */
    data object HiddenApps : Overlay
    data object LockedApps : Overlay
    /** Choosing what else goes into an open folder. */
    data class FolderApps(val folderId: String) : Overlay
    data object Wallpapers : Overlay
    data class FocusApps(val fromSettings: Boolean = true) : Overlay
    data object LockPrivateApps : Overlay
    data object ScreenTime : Overlay
    data object UnusedApps : Overlay
    /** The focus mode holds back [app]. */
    data class FocusAsk(val app: String, val why: String) : Overlay
    data object Tips : Overlay
    data class WhatsNew(val fromSettings: Boolean) : Overlay
    /** The order of the home pages. */
    data object Pages : Overlay
    /** The home screens the launcher remembered by itself, newest first. */
    data class LocalBackups(val list: List<LocalBackup>) : Overlay
    /** Menu of an app, opened by holding its icon anywhere. */
    data class AppActions(
        val appKey: String,
        val fromSearch: Boolean = false,
        /** The icon that was held, when it is on a page or in the dock. */
        val itemId: String? = null,
        /** The open folder it was held in. */
        val folderId: String? = null,
    ) : Overlay
}

/** Each opening of the settings, and where it starts. */
@Immutable
data class SettingsVisit(val number: Int = 0, val section: SettingsSection? = null)

@Immutable
data class HomeUiState(
    val isReady: Boolean = false,
    val layout: LauncherLayout = LauncherLayout.Empty,
    val apps: Map<String, AppInfo> = emptyMap(),
    val allApps: List<AppInfo> = emptyList(),
    val settings: LauncherSettings = LauncherSettings(),
    val isJiggleMode: Boolean = false,
    /** Ids of the icons picked to be handled together in edit mode, in the order they were picked. */
    val selected: List<String> = emptyList(),
    val openFolderId: String? = null,
    val overlay: Overlay = Overlay.None,
    val searchQuery: String = "",
    val searchResults: SearchResults = SearchResults.Empty,
    val library: LibraryState = LibraryState.Empty,
    /** The apps opened last, as they were when search was opened. */
    val recentApps: List<AppInfo> = emptyList(),
    /** Quick actions of the app whose menu is open; they arrive just after the menu does. */
    val appShortcuts: List<AppShortcut> = emptyList(),
    /** The app whose menu is open has widgets to add. */
    val appHasWidgets: Boolean = false,
    /** Tells what was just done to the home screen, while it can still be undone. */
    val removed: String? = null,
    /** Coming back to the settings from a question they asked is the same visit. */
    val settingsVisit: SettingsVisit = SettingsVisit(),
    val iconPacks: List<IconPackInfo> = emptyList(),
    val widgetProviders: List<WidgetProviderEntry> = emptyList(),
    /** What code mode shows, kept ready so the mode opens at once. */
    val codeTools: CodeToolbox<AppInfo> = CodeToolbox(),
) {
    val isCodeMode: Boolean get() = settings.codeMode
    val grid: GridConfig get() = settings.gridPreset.toConfig()

    /** What the pages, the App Library and the dock depend on; the rest changes with every letter typed in search. */
    fun forHome(): HomeUiState = HomeUiState(
        isReady = isReady,
        layout = layout,
        apps = apps,
        allApps = allApps,
        settings = settings,
        isJiggleMode = isJiggleMode,
        selected = selected,
        openFolderId = openFolderId,
        // Which one it is makes no difference there.
        overlay = if (overlay == Overlay.None) Overlay.None else Overlay.Settings,
        library = library,
    )

    /** What a single icon or widget depends on. */
    fun forCells(): HomeUiState = forHome().copy(
        allApps = emptyList(),
        openFolderId = null,
        overlay = Overlay.None,
        library = LibraryState.Empty,
        settings = settings.copy(searchWeb = true, searchAnswers = true, searchRecents = true, searchPhoneSettings = true, searchShortcuts = true),
    )
}

/** One-shot effects; delivered exactly once through a Channel. */
sealed interface LauncherEvent {
    data class LaunchApp(val app: AppInfo, val sourceBounds: Rect?) : LauncherEvent
    data class LaunchPinned(val item: HomeItem.Shortcut, val sourceBounds: Rect?) : LauncherEvent
    data class LaunchShortcut(val shortcut: AppShortcut) : LauncherEvent
    /** Asks for the phone's own screen lock, for [HomeViewModel.ownerConfirmed]; [why] is shown with it. */
    data class AskOwner(val why: String) : LauncherEvent
    data class Uninstall(val app: AppInfo) : LauncherEvent
    data class OpenAppDetails(val app: AppInfo) : LauncherEvent
    data class ScrollToPage(val page: Int, val animate: Boolean) : LauncherEvent
    data class StartWidgetBinding(val provider: ComponentName, val page: Int, /** The widget it is for, when it is on the home screen already. */ val itemId: String? = null, /** Another app offered it. */ val request: LauncherApps.PinItemRequest? = null) : LauncherEvent
    /** For the reminders; [HomeViewModel.onMayNotify] gets the answer. */
    data object AskToNotify : LauncherEvent
    data class ConfigureWidget(val appWidgetId: Int) : LauncherEvent
    data class WebSearch(val query: String) : LauncherEvent
    data class StoreSearch(val query: String) : LauncherEvent
    data class CopyText(val text: String) : LauncherEvent
    data class Message(val text: String) : LauncherEvent
    data class StartIntent(val intent: Intent, val failure: String) : LauncherEvent
    data object OpenDefaultLauncherSettings : LauncherEvent
    data object OpenWallpaperPicker : LauncherEvent
    data object RequestWallpaperAccess : LauncherEvent
    /** Lock screen was switched on: ask for whatever it still needs. */
    data object LockScreenSetup : LauncherEvent
    data object OpenOverlayPermission : LauncherEvent
    data object OpenBackgroundStartPermission : LauncherEvent
    data object OpenBatteryOptimization : LauncherEvent
    data object OpenNotificationAccess : LauncherEvent
    data object OpenScreenLockAccess : LauncherEvent
    data object PreviewLockScreen : LauncherEvent
    data object HideKeyboard : LauncherEvent
    data object ShowNotifications : LauncherEvent
    data class OpenUrl(val url: String) : LauncherEvent
    data class SaveBackupAs(val fileName: String) : LauncherEvent
    data object PickBackup : LauncherEvent
    data object PickIconPicture : LauncherEvent
    data object PickPerson : LauncherEvent
}

/**
 * Single source of truth for the home screen (UDF): UI sends intents, state flows out as an
 * immutable [HomeUiState], one-time effects as [LauncherEvent]s. Layout mutations are applied
 * on the main thread (they are tiny) and persisted with a debounce on IO; heavy recomputation
 * (sync, reflow, search, library) runs on Dispatchers.Default.
 */
class HomeViewModel(private val container: AppContainer) : ViewModel() {

    private val prefs = container.preferences
    private val appRepository = container.appRepository
    private val widgetHost = container.widgetHostManager
    private val wallpaperPainter = WallpaperPainter(container.application)

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    val wallpaper: StateFlow<WallpaperState> = container.wallpaperRepository.state

    private val _codeWallpaper = MutableStateFlow<WallpaperState?>(null)
    /** Code mode's own backdrop; painted when the mode is about to open and freed after it closes. */
    val codeWallpaper: StateFlow<WallpaperState?> = _codeWallpaper.asStateFlow()
    private var codeWallpaperJob: Job? = null

    /** Notifications/media bridge (badges, media widget). */
    val notificationHub = container.notificationHub

    /** Lock screen permission status for the settings screen. */
    val lockPermissions = container.lockScreenController.permissions
    val lockStatus = container.lockScreenController.status

    /** Self-update state, for the home banner and the settings section. */
    val update: StateFlow<com.liquidglass.launcher.update.UpdateState> = container.updateManager.state
    val dismissedUpdate: StateFlow<Int> = container.updateManager.dismissedVersion

    fun checkForUpdate() = container.updateManager.checkNow()
    fun downloadUpdate() = container.updateManager.download()
    val hasNews: StateFlow<Boolean> = container.updateManager.hasNews
    /** What the last crash left behind; it goes nowhere unless the user sends it. */
    val crashReport: StateFlow<String?> = container.crashGuard.report
    fun forgetCrashReport() = container.crashGuard.forgetReport()
    fun sendCrashReport() {
        val text = crashReport.value ?: return
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, "Liquid Glass çökme raporu").putExtra(Intent.EXTRA_TEXT, text)
        _events.trySend(LauncherEvent.StartIntent(Intent.createChooser(send, "Çökme raporu"), "Paylaşılacak uygulama bulunamadı"))
    }
    fun endCarefulStart() = container.crashGuard.tryAgain(container.appScope)
    fun closeNews() = container.updateManager.newsSeen()
    fun dismissUpdateBanner() = container.updateManager.dismissBanner()
    fun installUpdate() {
        val permission = container.updateManager.install() ?: return
        _events.trySend(LauncherEvent.StartIntent(permission, "Ayar ekranı açılamadı"))
        _events.trySend(LauncherEvent.Message("Liquid Glass'ın güncelleme yüklemesine izin ver, sonra geri dön."))
    }

    private val _events = Channel<LauncherEvent>(Channel.BUFFERED)
    val events: Flow<LauncherEvent> = _events.receiveAsFlow()

    private val layoutWrites = MutableSharedFlow<LauncherLayout>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private val settingsWrites = MutableSharedFlow<LauncherSettings>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    /** One writer each, or an older state could be stored after a newer one. */
    private val recentWrites = Channel<List<String>>(Channel.CONFLATED)
    private val habitWrites = Channel<AppHabits>(Channel.CONFLATED)
    private val query = MutableStateFlow("")

    /** What the phone lets Tini do, and what the home screen adds to it. */
    private val homeControls = object : DeviceControls {
        private fun call(command: DeviceCommand.Call): ControlResult? {
            val people = HomeNote.called(command.who, LayoutEngine.widgets(_uiState.value.layout))
            return when (people.size) {
                0 -> container.phoneControls.run(command)
                1 -> {
                    val person = people.single()
                    viewModelScope.launch { callPerson(person) }
                    ControlResult("${person.name} için telefonu açtım; aramak için yeşil düğmeye bas.")
                }
                else -> ControlResult("Hangisi: ${people.joinToString(", ") { it.name }}? Adını tam yaz.")
            }
        }

        override fun run(command: DeviceCommand): ControlResult? = when {
            command is DeviceCommand.Call && command.who.none { it.isDigit() } -> call(command)
            command != DeviceCommand.LockScreen || !ScreenLockService.SUPPORTED -> container.phoneControls.run(command)
            ScreenLockService.lock() -> ControlResult("Ekranı kilitledim.")
            else -> ControlResult("Ekranı kilitleyebilmem için izin gerekiyor: Ayarlar › Ana ekran › Çift dokununca bölümünde Kilitle'yi bir kez seçip izni ver.")
        }

        override fun answer(text: String): ControlResult? {
            if (StudyTime.isAsked(Words.fold(text).trim('?', '.', '!', ' '))) {
                val settings = _uiState.value.settings
                val done = StudyTime.summary(settings.studied, StudyTime.minutesLeft(settings.studyUntil, System.currentTimeMillis()), java.time.LocalDate.now().toEpochDay())
                return ControlResult(if (done == null) "Bu hafta Çalışma widget'ıyla tuttuğum bir süre yok." else "$done çalıştın.")
            }
            HomeLists.focusAsked(text)?.let { mode ->
                updateSettings { it.copy(focusMode = mode) }
                return ControlResult(
                    when {
                        mode == FocusMode.OFF -> "Odak modunu kapattım."
                        _uiState.value.settings.focusApps.isEmpty() -> "Odak modunu açtım, ama hangi uygulamalar için soracağımı seçmemişsin: Ayarlar › Ana Ekran › Odakta sorulacak uygulamalar."
                        mode == FocusMode.LESSONS -> "Tamam, ders saatlerinde soracağım."
                        else -> "Odak modunu açtım. Kapatmak için \"odak modunu kapat\" de."
                    },
                )
            }
            ScreenTalk.asked(text)?.let { asked -> screenAnswer(asked)?.let { return ControlResult(it) } }
            val answer = HomeLists.answer(text, LayoutEngine.widgets(_uiState.value.layout), ZonedDateTime.now()) ?: return null
            if (answer.listId != null && answer.added != null) {
                // The engine runs elsewhere; the layout is changed on the main thread only.
                viewModelScope.launch {
                    mutateLayout { LayoutEngine.changeBuiltIn(it, answer.listId) { widget -> widget.copy(text = TodoList.with(widget.text, answer.added)) } }
                }
            }
            if (answer.listId != null && answer.habit != null) {
                val today = java.time.LocalDate.now().toEpochDay()
                viewModelScope.launch {
                    mutateLayout { LayoutEngine.changeBuiltIn(it, answer.listId) { widget -> widget.copy(text = Habits.done(widget.text, answer.habit, today)) } }
                }
            }
            return ControlResult(answer.text)
        }
    }

    /** Tini, on the phone; launches it asks for go through the same LaunchApp event as a tap. */
    val assistant = AssistantViewModel(
        scope = viewModelScope,
        model = container.tiniModel,
        apps = {
            _uiState.value.allApps.map { AiApp(id = it.key, name = it.label, description = it.category.displayName) }
        },
        openApp = { id ->
            val app = _uiState.value.apps[id]
            if (app == null) {
                null
            } else {
                send(LauncherEvent.LaunchApp(app, null))
                app.label
            }
        },
        onClose = {
            if (_uiState.value.overlay == Overlay.Assistant) _uiState.update { it.copy(overlay = Overlay.None) }
            _events.trySend(LauncherEvent.HideKeyboard)
        },
        engine = AiEngine(
            device = PhoneTini,
            controls = homeControls,
            endpoint = { isActive ->
                val file = container.tiniModel.file ?: throw TiniServerException("Model dosyası bulunamadı. Modeli yeniden indir.")
                container.tiniServer.ensureRunning(file, isActive)
            },
            onTurnEnd = container.tiniServer::done,
        ),
        // Settings state is a StateFlow updated atomically, so the engine thread may change it.
        lockScreen = LockScreenCustomizer(read = { _uiState.value.settings }, update = { transform -> updateSettings(transform) }),
        look = PhoneCustomizer(
            read = { _uiState.value.settings },
            update = { transform -> updateSettings(transform) },
            // Code mode hides the wallpaper, so a new one shows itself by ending the mode.
            setWallpaper = { top, bottom -> wallpaperPainter.paint(top, bottom).also { if (it) exitCodeMode() } },
        ),
        keepLoaded = { _uiState.value.settings.tiniKeepLoaded },
    )

    // Where the pager rests. Not part of the UI state: nothing draws it, and a change there would
    // recompose every icon at the end of each swipe.
    private var currentPage = 0
    private var isLibraryVisible = false

    /** Newest first. Not part of the UI state either: an app opening must not redraw the home screen behind it. */
    private var recentKeys: List<String> = emptyList()
    private var habits = AppHabits()

    /** How much each app is opened, as of the last return to the launcher: the library holds still while one opens. */
    private val use = MutableStateFlow<Map<String, Float>>(emptyMap())

    /** Kept out of [uiState], which every icon follows. */
    private val _suggestions = MutableStateFlow(AppSuggestions())
    val suggestions: StateFlow<AppSuggestions> = _suggestions.asStateFlow()

    /** Read anew each time search opens. */
    private val searchedShortcuts = MutableStateFlow<List<AppShortcut>>(emptyList())
    private var searchedShortcutsJob: Job? = null

    /** What the App Library, search and code mode show. */
    private val visibleApps: Flow<List<AppInfo>> = combine(
        appRepository.state.map { it.apps }.distinctUntilChanged(),
        _uiState.map { it.settings.hiddenApps }.distinctUntilChanged(),
        ::visible,
    ).distinctUntilChanged()

    private fun visible(apps: List<AppInfo>, hidden: List<String>): List<AppInfo> =
        if (hidden.isEmpty()) apps else hidden.toHashSet().let { keys -> apps.filterNot { it.key in keys } }

    init {
        assistant.start()
        viewModelScope.launch { bootstrap() }
        viewModelScope.launch { layoutWrites.debounce(300).collect { prefs.saveLayout(it) } }
        viewModelScope.launch { for (keys in recentWrites) prefs.saveRecentApps(keys) }
        viewModelScope.launch { for (new in habitWrites) prefs.saveHabits(new) }
        viewModelScope.launch { settingsWrites.debounce(250).collect { prefs.saveSettings(it) } }
        viewModelScope.launch {
            combine(query, visibleApps, searchedShortcuts, ::Triple)
                .mapLatest { (q, apps, shortcuts) ->
                    withContext(Dispatchers.Default) {
                        val found = if (shortcuts.isEmpty()) emptyList() else AppShortcuts.matching(q, shortcuts)
                        search(q, apps).copy(shortcuts = found.map { container.appShortcuts.withIcon(it) })
                    }
                }
                .collect { results -> _uiState.update { it.copy(searchResults = results) } }
        }
        viewModelScope.launch {
            combine(visibleApps, use) { apps, use -> apps to use }
                .mapLatest { (apps, use) -> withContext(Dispatchers.Default) { AppLibraryBuilder.build(apps, use = use) } }
                .collect { library -> _uiState.update { it.copy(library = library) } }
        }
        viewModelScope.launch {
            visibleApps
                .mapLatest { apps -> withContext(Dispatchers.Default) { buildCodeTools(apps) } }
                .collect { tools -> _uiState.update { it.copy(codeTools = tools) } }
        }
        refreshIconPacks()
        viewModelScope.launch { rememberDaily() }
        viewModelScope.launch {
            _uiState.first { it.isReady }
            container.pinned.collect { asked ->
                if (asked.isEmpty()) return@collect
                container.pinned.update { it - asked.toSet() }
                asked.forEach(::place)
            }
        }
    }

    /** Puts what the user agreed to in another app on the page last in view. */
    private fun place(pinned: PinnedItem) {
        when (pinned) {
            is PinnedItem.Widget -> send(LauncherEvent.StartWidgetBinding(pinned.provider, homePage(), request = pinned.request))
            is PinnedItem.Shortcut -> pinToHome(pinned.packageName, pinned.id, pinned.label, announce = false)
            is PinnedItem.Words -> writeDown(pinned)
        }
    }

    /** At the end of the first list or note with room for it, else in a new one. */
    private fun writeDown(new: PinnedItem.Words) {
        val there = LayoutEngine.widgets(_uiState.value.layout).filterIsInstance<HomeItem.BuiltInWidget>()
            .firstOrNull { it.type == new.type && it.text.length + 1 + new.text.length <= HomeItem.BuiltInWidget.MAX_NOTE }
        if (there != null) {
            setWidgetText(there.id, TodoList.with(there.text, new.text).trimStart())
        } else {
            val grid = _uiState.value.grid
            val widget = HomeItem.BuiltInWidget(LayoutEngine.newId("widget"), new.type, spanX = minOf(4, grid.columns), spanY = minOf(2, grid.rows), text = new.text)
            mutateLayout { LayoutEngine.placeAnywhere(it, widget, grid, homePage()) }
            scrollToItem(widget.id)
        }
    }

    fun shareText(text: String) {
        val share = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        send(LauncherEvent.StartIntent(Intent.createChooser(share, null), "Paylaşılacak uygulama bulunamadı"))
    }

    private fun pinToHome(packageName: String, id: String, label: String, announce: Boolean = true) {
        val there = LayoutEngine.shortcuts(_uiState.value.layout).firstOrNull { it.packageName == packageName && it.shortcutId == id }
        val item = there ?: HomeItem.Shortcut(LayoutEngine.newId("shortcut"), packageName, id, label)
        if (there == null) mutateLayout { LayoutEngine.placeAnywhere(it, item, _uiState.value.grid, homePage()) }
        scrollToItem(item.id)
        if (announce) send(LauncherEvent.Message(if (there == null) "“$label” ana ekrana eklendi" else "“$label” zaten ana ekranda"))
    }

    /** One of the entries at the top of an app's menu, kept on the home screen. */
    fun pinShortcut(shortcut: AppShortcut) {
        closeAppMenu()
        closeFolder()
        val info = shortcut.info
        viewModelScope.launch {
            val onHome = LayoutEngine.shortcuts(_uiState.value.layout).filter { it.packageName == info.`package` }.map { it.shortcutId }
            if (container.appShortcuts.setPinned(info.`package`, (onHome + info.id).distinct())) {
                pinToHome(info.`package`, info.id, info.shortLabel?.toString()?.trim().orEmpty().ifEmpty { shortcut.label })
            } else {
                send(LauncherEvent.Message("Kısayol eklenemedi"))
            }
        }
    }

    /** Android lets go of the shortcuts that left the home screen. */
    private fun releaseShortcuts(old: LauncherLayout, new: LauncherLayout) {
        val before = LayoutEngine.shortcuts(old)
        if (before.isEmpty()) return
        val now = LayoutEngine.shortcuts(new)
        val kept = now.mapTo(HashSet()) { it.packageName to it.shortcutId }
        val changed = before.filter { (it.packageName to it.shortcutId) !in kept }.mapTo(HashSet()) { it.packageName }
        for (pkg in changed) {
            viewModelScope.launch { container.appShortcuts.setPinned(pkg, now.filter { it.packageName == pkg }.map { it.shortcutId }) }
        }
    }

    private fun search(query: String, apps: List<AppInfo>): SearchResults {
        val settings = _uiState.value.settings
        val answer = if (settings.searchAnswers) SearchAnswers.answer(query) else null
        return AppSearchEngine.search(query, apps, use.value).copy(
            answer = answer,
            // "2026-1990" is a sum, not a number to call.
            direct = listOfNotNull(DirectAction.ofTime(query)).ifEmpty { if (answer == null) DirectAction.of(query) else emptyList() } +
                HomeNote.people(query, LayoutEngine.widgets(_uiState.value.layout)).map { DirectAction.Dial(it.number, it.name) },
            phoneSettings = if (settings.searchPhoneSettings) PhoneSetting.search(query) else emptyList(),
            launcherSettings = LauncherSetting.search(query),
            notes = HomeNote.search(query, LayoutEngine.widgets(_uiState.value.layout)),
        )
    }

    private suspend fun bootstrap() {
        recentKeys = prefs.recentApps.first()
        habits = prefs.habits()
        val settings = prefs.settings.first()
        container.keepTiniLoaded = settings.tiniKeepLoaded
        container.iconCache.setIconShape(settings.iconShape)
        container.iconCache.setIconLook(settings.iconLook)
        _uiState.update { it.copy(settings = settings) }
        if (settings.codeMode) prepareCodeWallpaper()
        val snapshot = appRepository.state.first { it.loaded }
        val stored = prefs.layout.first()
        val grid = settings.gridPreset.toConfig()
        val installedOrdered = snapshot.apps.map { it.key }
        val initial = withContext(Dispatchers.Default) {
            if (stored == null || stored.pages.isEmpty() && stored.dock.isEmpty()) {
                LayoutEngine.defaultLayout(snapshot.apps, snapshot.defaultDockPackages, grid)
            } else {
                // Older stores without knownAppKeys must not re-add every app.
                val known = stored.knownAppKeys.ifEmpty { installedOrdered.toSet() }
                val current = LayoutEngine.migrate(stored, snapshot.apps, snapshot.defaultDockPackages, grid)
                LayoutEngine.sync(LayoutEngine.reflow(current.copy(knownAppKeys = known), grid), installedOrdered, grid, settings.addNewApps)
            }
        }
        _uiState.update {
            it.copy(isReady = true, layout = initial, apps = snapshot.byKey, allApps = visible(snapshot.apps, it.settings.hiddenApps))
        }
        layoutWrites.tryEmit(initial)
        refreshSuggestions()
        withContext(Dispatchers.IO) { widgetHost.cleanupOrphans { LayoutEngine.widgetIds(_uiState.value.layout) } }

        appRepository.state.filter { it.loaded }.collect { onAppsChanged(it) }
    }

    private suspend fun onAppsChanged(snapshot: AppsSnapshot) {
        // An app stays hidden, and keeps the name it was given, when its launcher entry is renamed.
        val own = _uiState.value.settings
        val heirs = LayoutEngine.heirsOf(own.hiddenApps + own.lockedApps + own.focusApps + own.appLimits.keys + own.lockPrivateApps + own.appNames.keys + own.appIcons.keys + own.appCategories.keys, _uiState.value.layout.knownAppKeys, snapshot.byKey.keys)
        if (heirs.isNotEmpty()) {
            updateSettings {
                it.copy(
                    hiddenApps = it.hiddenApps.map { key -> heirs[key] ?: key },
                    lockedApps = it.lockedApps.map { key -> heirs[key] ?: key },
                    focusApps = it.focusApps.map { key -> heirs[key] ?: key },
                    lockPrivateApps = it.lockPrivateApps.map { key -> heirs[key] ?: key },
                    appLimits = it.appLimits.entries.sortedBy { entry -> entry.key !in heirs }.associate { (key, limit) -> (heirs[key] ?: key) to limit },
                    appNames = it.appNames.entries.sortedBy { entry -> entry.key !in heirs }.associate { (key, name) -> (heirs[key] ?: key) to name },
                    appCategories = it.appCategories.entries.sortedBy { entry -> entry.key !in heirs }.associate { (key, category) -> (heirs[key] ?: key) to category },
                    appIcons = it.appIcons.entries.sortedBy { entry -> entry.key !in heirs }.associate { (key, icon) -> (heirs[key] ?: key) to icon },
                )
            }
        }
        _uiState.update { it.copy(apps = snapshot.byKey, allApps = visible(snapshot.apps, it.settings.hiddenApps)) }
        refreshSuggestions()
        val keys = snapshot.apps.map { it.key }
        mutateLayoutAsync { layout -> LayoutEngine.sync(layout, keys, _uiState.value.grid, _uiState.value.settings.addNewApps) }
        // A folder whose apps vanished may have been collapsed or removed.
        val openFolder = _uiState.value.openFolderId
        if (openFolder != null && LayoutEngine.findFolder(_uiState.value.layout, openFolder) == null) {
            _uiState.update { it.copy(openFolderId = null) }
        }
    }

    // ------------------------------------------------------------------ layout plumbing

    private fun commitLayout(layout: LauncherLayout, release: Boolean = true) {
        if (layout == _uiState.value.layout) return
        if (release) releaseShortcuts(_uiState.value.layout, layout)
        _uiState.update { state -> state.copy(layout = layout, selected = state.selected.filter { LayoutEngine.findItem(layout, it) != null }) }
        layoutWrites.tryEmit(layout)
        // The page in view is gone: the pager would be left standing on the App Library.
        if (!isLibraryVisible && currentPage > layout.pages.lastIndex) {
            currentPage = layout.pages.lastIndex.coerceAtLeast(0)
            send(LauncherEvent.ScrollToPage(currentPage, animate = false))
        }
    }

    private fun mutateLayout(transform: (LauncherLayout) -> LauncherLayout) {
        commitLayout(transform(_uiState.value.layout))
    }

    /** Computes off the main thread; retries if the layout changed meanwhile (optimistic). */
    private suspend fun mutateLayoutAsync(transform: (LauncherLayout) -> LauncherLayout) {
        repeat(5) {
            val before = _uiState.value.layout
            val after = withContext(Dispatchers.Default) { transform(before) }
            if (_uiState.value.layout === before) {
                commitLayout(after)
                return
            }
        }
        mutateLayout(transform)
    }

    private fun folderNameFor(appKey: String): String =
        _uiState.value.apps[appKey]?.category?.displayName ?: "Klasör"

    private fun send(event: LauncherEvent) {
        if (heldBack(event)) return
        val locked = appOpenedBy(event, _uiState.value.settings.lockedApps)
        if (locked == null) _events.trySend(event) else askOwner("$locked kilitli") { _events.trySend(event) }
    }

    /** What the focus mode holds back until [openDespiteFocus]; a later app replaces it. */
    private var afterFocus: (() -> Unit)? = null

    /** The app let through last, and until when it is not asked about again. */
    private var focusPass: Pair<String, Long>? = null

    /** The app that [event] opens and what speaks against it now. */
    private fun whyAsk(event: LauncherEvent, settings: LauncherSettings): Pair<String, String>? {
        val studying = StudyTime.minutesLeft(settings.studyUntil, System.currentTimeMillis())
        if (settings.focusMode != FocusMode.OFF || studying > 0) {
            val why = if (studying > 0) "Çalışmanın bitmesine $studying dk var" else if (settings.focusMode == FocusMode.ON) "Odak modu açık" else lessonNow()?.let { "Şu an $it dersindesin" }
            if (why != null) appOpenedBy(event, settings.focusApps)?.let { return it to why }
        }
        return appOpenedBy(event, overLimit(settings.appLimits))?.let { it to "Bugünkü süren doldu" }
    }

    private fun heldBack(event: LauncherEvent): Boolean {
        val settings = _uiState.value.settings
        val (app, why) = whyAsk(event, settings) ?: return false
        if (focusPass?.let { (name, until) -> name == app && SystemClock.elapsedRealtime() < until } == true) return false
        afterFocus = {
            focusPass = app to SystemClock.elapsedRealtime() + FOCUS_PASS_MS
            send(event)
        }
        closeSearch()
        _uiState.update { it.copy(overlay = Overlay.FocusAsk(app, why)) }
        return true
    }

    /** Today's milliseconds of each package when the launcher last came to the front, and which day that was. */
    private var usedToday: Pair<java.time.LocalDate, Map<String, Long>>? = null

    private fun overLimit(limits: Map<String, Int>): List<String> {
        if (limits.isEmpty()) return emptyList()
        val used = usedToday?.takeIf { it.first == java.time.LocalDate.now() }?.second ?: return emptyList()
        return limits.filter { (key, minutes) -> (used[AppInfo.packageOf(key)] ?: 0) >= minutes * 60_000L }.keys.toList()
    }

    /** What Tini says to [asked]; null when it is not about an app of this phone after all. Not for the main thread. */
    private fun screenAnswer(asked: ScreenTalk.Asked): String? {
        val state = _uiState.value
        val apps = visible(state.allApps, state.settings.hiddenApps).filter { it.user == 0L }
        fun meant(said: String) = ScreenTalk.meant(said, apps.map { it.label })?.let(apps::get)
        val app = when (asked) {
            is ScreenTalk.Asked.Of -> meant(asked.app) ?: return null
            is ScreenTalk.Asked.Limit -> meant(asked.app) ?: return null
            else -> null
        }
        if (asked is ScreenTalk.Asked.Limit && app != null && asked.minutes == 0) {
            if (app.key !in state.settings.appLimits) return "${app.label} için bir sınır yoktu."
            limitApp(app, 0)
            return "${app.label} için sınırı kaldırdım."
        }
        if (!container.screenTime.isAllowed()) return "Ekran süresini görmem için izin gerekiyor: ana ekrana Ekran Süresi widget'ını ekle, ona dokun ve listeden Liquid Glass'a izin ver."
        if (asked is ScreenTalk.Asked.Limit && app != null) {
            limitApp(app, asked.minutes)
            viewModelScope.launch { refreshScreenTime() }
            return "Tamam, ${app.label} günde ${StudyTime.written(asked.minutes)} dolunca ana ekrandan açmadan önce soracağım."
        }
        val used = kotlinx.coroutines.runBlocking { container.screenTime.on(java.time.LocalDate.now()) }
        if (app != null) return "Bugün ${app.label}: ${ScreenTime.written(used[app.packageName] ?: 0)}." + state.settings.appLimits[app.key]?.let { " Günlük sınırın ${StudyTime.written(it)}." }.orEmpty()
        val launchable = state.allApps.mapTo(HashSet()) { it.packageName }
        val most = apps.distinctBy { it.packageName }.map { it.label to (used[it.packageName] ?: 0) }.filter { it.second >= 60_000 }.sortedByDescending { it.second }.take(3)
        val told = most.joinToString(", ") { (name, ms) -> "$name ${ScreenTime.written(ms)}" }
        return when {
            asked == ScreenTalk.Asked.Most && most.isEmpty() -> "Bugün daha hiçbir uygulamaya bir dakika bile bakmadın."
            asked == ScreenTalk.Asked.Most -> "Bugün en çok: $told."
            else -> "Bugün ekran süren ${ScreenTime.written(used.filterKeys { it in launchable }.values.sum())}." + if (most.isEmpty()) "" else " En çok: $told."
        }
    }

    /** 0 [minutes] is no limit. */
    fun limitApp(app: AppInfo, minutes: Int) = updateSettings { it.copy(appLimits = if (minutes == 0) it.appLimits - app.key else it.appLimits + (app.key to minutes)) }

    /** The clock app keeps the time too and rings at the end; the launcher may not be running then. */
    fun startStudy(minutes: Int) {
        val today = java.time.LocalDate.now().toEpochDay()
        updateSettings { it.copy(studyUntil = StudyTime.endOf(minutes, System.currentTimeMillis()), studied = StudyTime.started(it.studied, minutes, today)) }
        val ring = DirectAction.Timer(minutes * 60).intent().putExtra(AlarmClock.EXTRA_SKIP_UI, true).putExtra(AlarmClock.EXTRA_MESSAGE, "Çalışma")
        send(LauncherEvent.StartIntent(ring, "Saat uygulaması bulunamadı; süre bitince zil çalmaz"))
    }

    fun stopStudy() {
        val now = System.currentTimeMillis()
        updateSettings { it.copy(studyUntil = 0, studied = StudyTime.stopped(it.studied, StudyTime.minutesLeft(it.studyUntil, now))) }
        send(LauncherEvent.Message("Zil çalmasın dersen saat uygulamasındaki zamanlayıcıyı da durdur"))
    }

    private fun lessonNow(): String? {
        val now = LocalDateTime.now()
        return LayoutEngine.widgets(_uiState.value.layout).filterIsInstance<HomeItem.BuiltInWidget>().filter { it.type == BuiltInWidgetType.TIMETABLE }
            .firstNotNullOfOrNull { Timetable.current(it.text, now.dayOfWeek, now.hour * 60 + now.minute) }?.name
    }

    fun openDespiteFocus() {
        val then = afterFocus
        afterFocus = null
        _uiState.update { it.copy(overlay = Overlay.None) }
        then?.invoke()
    }

    fun toggleFocusApp(app: AppInfo) = updateSettings { it.copy(focusApps = if (app.key in it.focusApps) it.focusApps - app.key else it.focusApps + app.key) }

    /** The name of the app among [keys] that [event] would open. */
    private fun appOpenedBy(event: LauncherEvent, keys: List<String>): String? {
        if (keys.isEmpty()) return null
        fun of(packageKey: String) = keys.firstOrNull { AppInfo.packageKeyOf(it) == packageKey }?.let { _uiState.value.apps[it]?.label ?: "Uygulama" }
        return when (event) {
            is LauncherEvent.LaunchApp -> event.app.label.takeIf { event.app.key in keys }
            is LauncherEvent.LaunchPinned -> of(event.item.packageName)
            is LauncherEvent.LaunchShortcut -> of(event.shortcut.packageKey)
            else -> null
        }
    }

    /** What waits for the owner's yes; a later question replaces it. */
    private var forOwner: (() -> Unit)? = null

    private fun askOwner(why: String, then: () -> Unit) {
        forOwner = then
        _events.trySend(LauncherEvent.AskOwner(why))
    }

    /** The phone's screen lock was opened for the last [LauncherEvent.AskOwner], or not. */
    fun ownerConfirmed(yes: Boolean) {
        val then = forOwner ?: return
        forOwner = null
        if (yes) then()
    }

    fun lockApp(app: AppInfo) {
        closeAppMenu()
        if (container.application.getSystemService(KeyguardManager::class.java)?.isDeviceSecure != true) {
            send(LauncherEvent.Message("Önce telefonun ayarlarından bir ekran kilidi (PIN, desen ya da şifre) koy"))
            return
        }
        updateSettings { it.copy(lockedApps = it.lockedApps + app.key) }
        send(LauncherEvent.Message("“${app.label}” buradan açılırken ekran kilidini soracak"))
    }

    fun unlockApp(app: AppInfo) {
        closeAppMenu()
        unlockListed(app)
    }

    /** From the list in the settings, which stays open. */
    fun unlockListed(app: AppInfo) {
        askOwner("${app.label}: kilidi kaldır") { updateSettings { it.copy(lockedApps = it.lockedApps - app.key) } }
    }

    // ------------------------------------------------------------------ item interaction

    fun onItemTap(item: HomeItem, bounds: Rect?) {
        val state = _uiState.value
        when (item) {
            is HomeItem.App -> {
                if (state.isJiggleMode) return toggleSelected(item)
                val app = state.apps[item.appKey] ?: return
                send(LauncherEvent.LaunchApp(app, bounds))
                rememberOpened(app)
            }
            is HomeItem.Folder -> {
                _uiState.update { it.copy(openFolderId = item.id) }
            }
            is HomeItem.Shortcut -> if (state.isJiggleMode) toggleSelected(item) else send(LauncherEvent.LaunchPinned(item, bounds))
            is HomeItem.BuiltInWidget -> if (!state.isJiggleMode) onWidgetTap(item)
            is HomeItem.AndroidWidget -> if (!state.isJiggleMode && widgetHost.providerInfo(item.appWidgetId) == null) setUpWidget(item)
            is HomeItem.WidgetStack -> item.front?.let { onItemTap(it, bounds) }
        }
    }

    private fun onWidgetTap(widget: HomeItem.BuiltInWidget) = when (widget.type) {
        BuiltInWidgetType.CLOCK_DATE -> send(LauncherEvent.StartIntent(Intent(AlarmClock.ACTION_SHOW_ALARMS), "Saat uygulaması bulunamadı"))
        BuiltInWidgetType.BATTERY_SEARCH -> send(LauncherEvent.StartIntent(Intent(Intent.ACTION_POWER_USAGE_SUMMARY), "Pil ayarı açılamadı"))
        BuiltInWidgetType.CALENDAR, BuiltInWidgetType.TODAY ->
            send(LauncherEvent.StartIntent(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALENDAR), "Takvim uygulaması bulunamadı"))
        BuiltInWidgetType.WORLD_CLOCK -> _uiState.update { it.copy(overlay = Overlay.WorldCities) }
        BuiltInWidgetType.NOTE, BuiltInWidgetType.TODO, BuiltInWidgetType.HABITS, BuiltInWidgetType.PEOPLE, BuiltInWidgetType.TIMETABLE, BuiltInWidgetType.MARKS, BuiltInWidgetType.CARDS, BuiltInWidgetType.COUNTDOWN -> _uiState.update { it.copy(overlay = Overlay.EditWidget(widget.id)) }
        BuiltInWidgetType.PHOTO -> pickPhoto(widget.id)
        BuiltInWidgetType.SCREEN_TIME -> openScreenTime()
        BuiltInWidgetType.PHONE_STATE -> send(LauncherEvent.StartIntent(Intent(android.provider.Settings.ACTION_INTERNAL_STORAGE_SETTINGS), "Depolama ayarı açılamadı"))
        BuiltInWidgetType.MEDIA, BuiltInWidgetType.SUGGESTIONS, BuiltInWidgetType.CONTROLS, BuiltInWidgetType.TIMERS, BuiltInWidgetType.STUDY -> Unit
    }

    /** Adds a city to the world clock or takes it off; a full clock takes no more. */
    fun toggleWorldCity(city: WorldCity) = updateSettings {
        val shown = it.worldCities
        it.copy(worldCities = if (city.name in shown) shown - city.name else if (shown.size < WorldCity.MAX_SHOWN) shown + city.name else shown)
    }

    fun setWidgetText(itemId: String, text: String) = mutateLayout { LayoutEngine.changeBuiltIn(it, itemId) { widget -> widget.copy(text = text) } }

    fun setLessons(itemId: String, day: java.time.DayOfWeek, written: String) =
        mutateLayout { LayoutEngine.changeBuiltIn(it, itemId) { widget -> widget.copy(text = Timetable.withDay(widget.text, day, written)) } }

    fun setWidgetDay(itemId: String, day: java.time.LocalDate) = mutateLayout { LayoutEngine.changeBuiltIn(it, itemId) { widget -> widget.copy(day = day.toEpochDay()) } }

    fun showInStack(stackId: String, index: Int) = mutateLayout { LayoutEngine.showInStack(it, stackId, index) }

    fun moveInStack(stackId: String, widgetId: String, by: Int) = mutateLayout { LayoutEngine.moveInStack(it, stackId, widgetId, by) }

    /** The widget stands on the page by itself again. */
    fun takeFromStack(stackId: String, widgetId: String) {
        val grid = _uiState.value.grid
        mutateLayout { LayoutEngine.takeFromStack(it, stackId, widgetId, grid) }
        closeEmptiedStack(stackId)
        scrollToItem(widgetId)
    }

    fun removeFromStack(stackId: String, widgetId: String) {
        val before = _uiState.value.layout
        val widget = LayoutEngine.widgets(before).firstOrNull { it.id == widgetId } ?: return
        commitLayout(LayoutEngine.removeFromStack(before, stackId, widgetId), release = false)
        offerUndo(listOf(widget), before, removedText(widget))
        closeEmptiedStack(stackId)
    }

    private fun closeEmptiedStack(stackId: String) {
        if (LayoutEngine.findItem(_uiState.value.layout, stackId) !is HomeItem.WidgetStack) dismissOverlay()
    }

    fun resizeWidget(itemId: String, spanX: Int, spanY: Int) {
        val grid = _uiState.value.grid
        mutateLayout { LayoutEngine.resizeWidget(it, itemId, spanX, spanY, grid) }
    }

    fun onAppTap(app: AppInfo, bounds: Rect?) {
        send(LauncherEvent.LaunchApp(app, bounds))
        rememberOpened(app)
        if (_uiState.value.overlay == Overlay.Search) closeSearch()
    }

    private fun rememberOpened(app: AppInfo) {
        if (!_uiState.value.settings.searchRecents) return
        setHabits(habits.withOpened(app.key, LocalDateTime.now()))
        if (recentKeys.firstOrNull() == app.key) return
        setRecentKeys((listOf(app.key) + (recentKeys - app.key)).take(MAX_RECENT))
    }

    private fun setHabits(new: AppHabits) {
        if (new == habits) return
        habits = new
        habitWrites.trySend(new)
    }

    private val _screenTime = MutableStateFlow(ScreenTimeShown(refresh = ::refreshScreenTime))
    /** For the widget; looked up only while there is one. */
    val screenTime: StateFlow<ScreenTimeShown> = _screenTime.asStateFlow()
    private var screenTimeJob: Job? = null

    fun refreshScreenTime() {
        screenTimeJob?.cancel()
        screenTimeJob = viewModelScope.launch {
            val time = container.screenTime
            if (!withContext(Dispatchers.IO) { time.isAllowed() }) {
                _screenTime.value = ScreenTimeShown(allowed = false, refresh = ::refreshScreenTime)
                return@launch
            }
            val day = java.time.LocalDate.now()
            val today = time.on(day)
            usedToday = day to today
            val yesterday = time.on(day.minusDays(1))
            val state = _uiState.value
            // What stands for several entries of one app is its first.
            val known = visible(state.allApps, state.settings.hiddenApps).filter { it.user == 0L }.distinctBy { it.packageName }.associateBy { it.packageName }
            // The rest is Android's own: the lock screen, the menus over everything.
            val launchable = state.allApps.mapTo(HashSet()) { it.packageName }
            _screenTime.value = ScreenTimeShown(
                allowed = true,
                today = today.filterKeys { it in launchable }.values.sum(),
                yesterday = yesterday.filterKeys { it in launchable }.values.sum(),
                top = today.entries.filter { it.value >= 60_000 }.mapNotNull { (name, ms) -> known[name]?.let { it to ms } }.sortedByDescending { it.second }.take(5),
                refresh = ::refreshScreenTime,
            )
        }
    }

    private fun openScreenTime() {
        if (_screenTime.value.allowed != true) {
            send(LauncherEvent.StartIntent(Intent(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS), "Kullanım erişimi ayarı açılamadı"))
            send(LauncherEvent.Message("Listeden Liquid Glass'ı bulup izin ver"))
            return
        }
        _screenWeek.value = null
        _uiState.update { it.copy(overlay = Overlay.ScreenTime) }
        refreshScreenTime()
        viewModelScope.launch {
            val today = java.time.LocalDate.now()
            val days = (6L downTo 0L).map { back -> today.minusDays(back).let { it to container.screenTime.on(it) } }
            val state = _uiState.value
            val launchable = state.allApps.mapTo(HashSet()) { it.packageName }
            val week = HashMap<String, Long>()
            days.forEach { (_, used) -> used.forEach { (name, ms) -> week[name] = (week[name] ?: 0) + ms } }
            val limited = state.settings.appLimits.keys
            _screenWeek.value = ScreenWeek(
                days = days.map { (day, used) -> day to used.filterKeys { it in launchable }.values.sum() },
                apps = visible(state.allApps, state.settings.hiddenApps).filter { it.user == 0L }.distinctBy { it.packageName }
                    .filter { (week[it.packageName] ?: 0) >= 60_000 || it.key in limited }
                    .sortedByDescending { week[it.packageName] ?: 0 }.take(WEEK_APPS).map { it to (days.last().second[it.packageName] ?: 0) },
            )
        }
    }

    private val _screenWeek = MutableStateFlow<ScreenWeek?>(null)
    /** For [Overlay.ScreenTime]; null while it is looked up. */
    val screenWeek: StateFlow<ScreenWeek?> = _screenWeek.asStateFlow()

    private val _unusedApps = MutableStateFlow<List<UnusedApp>?>(null)
    /** For [Overlay.UnusedApps]; null while it is looked up. */
    val unusedApps: StateFlow<List<UnusedApp>?> = _unusedApps.asStateFlow()

    fun openUnusedApps() {
        _unusedApps.value = null
        _uiState.update { it.copy(overlay = Overlay.UnusedApps) }
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val state = _uiState.value
            val left = UnusedApps.of(visible(state.allApps, state.settings.hiddenApps), container.screenTime.lastOpened(now), now)
            _unusedApps.value = left.map { (app, last) -> UnusedApp(app, last, container.screenTime.sizeOf(app.packageName)) }
        }
    }

    /** Android asks; the list stays open for the next one. */
    fun removeUnused(app: AppInfo) = send(LauncherEvent.Uninstall(app))

    private fun phoneScreenTime(): Intent? = WELLBEING.firstNotNullOfOrNull { container.application.packageManager.getLaunchIntentForPackage(it) }

    fun hasPhoneScreenTime(): Boolean = phoneScreenTime() != null

    fun openPhoneScreenTime() {
        phoneScreenTime()?.let { send(LauncherEvent.StartIntent(it, "Açılamadı")) }
    }

    /**
     * Works out the suggestions for now. Asked for on each return to the launcher and not at an
     * opening, so that no icon moves under the finger.
     */
    fun refreshSuggestions() {
        // The limits need to know what was used just now.
        if (_uiState.value.settings.appLimits.isNotEmpty()) refreshScreenTime()
        val state = _uiState.value
        if (!state.isReady) return
        use.value = habits.use()
        // The dock is always in sight.
        val docked = state.layout.dock.mapNotNull { (it as? HomeItem.App)?.appKey }.toSet()
        val likely = if (state.settings.searchRecents) (habits.likelyAt(LocalDateTime.now().hour) + recentKeys).distinct() else emptyList()
        _suggestions.value = AppSuggestions(
            apps = likely.filter { it !in docked && it !in state.settings.hiddenApps }.mapNotNull(state.apps::get).take(MAX_SUGGESTED),
            on = state.settings.searchRecents,
            onTap = ::onAppTap,
        )
    }

    private fun setRecentKeys(keys: List<String>) {
        recentKeys = keys
        recentWrites.trySend(keys)
    }

    fun enterJiggle() {
        val state = _uiState.value
        if (state.isJiggleMode) return
        if (state.settings.lockLayout) {
            send(LauncherEvent.Message("Ana ekran kilitli. Kilidi Ayarlar › Ana Ekran'dan açabilirsin."))
            return
        }
        _uiState.update { it.copy(isJiggleMode = true) }
    }

    fun exitJiggle() {
        if (!_uiState.value.isJiggleMode) return
        _uiState.update { it.copy(isJiggleMode = false, selected = emptyList()) }
        mutateLayout { LayoutEngine.removeEmptyPages(it) }
    }

    private fun toggleSelected(item: HomeItem) {
        // A new page to bring them to, as when dragging.
        mutateLayout { LayoutEngine.ensureTrailingEmptyPage(it) }
        _uiState.update { it.copy(selected = if (item.id in it.selected) it.selected - item.id else it.selected + item.id) }
    }

    fun clearSelection() = _uiState.update { it.copy(selected = emptyList()) }

    /** A tap next to the icons in edit mode: a near miss must not end a selection and the mode at once. */
    fun onEditSpaceTap() = if (_uiState.value.selected.isNotEmpty()) clearSelection() else exitJiggle()

    fun folderFromSelected() {
        val state = _uiState.value
        val grouped = LayoutEngine.groupIntoFolder(state.layout, state.selected, ::folderNameFor)
            ?: return send(LauncherEvent.Message("Klasör için en az iki uygulama seç"))
        finishSelection(state, grouped, "Klasör oluşturuldu")
    }

    /** Brings the selected icons to the page in view. */
    fun gatherSelected() {
        val state = _uiState.value
        val gathered = LayoutEngine.gatherOnPage(state.layout, state.selected, homePage(), state.grid)
        if (gathered == state.layout) return send(LauncherEvent.Message("Seçilenler zaten bu sayfada; önce başka bir sayfaya geç"))
        finishSelection(state, gathered, "${state.selected.size} öğe taşındı")
    }

    fun removeSelected() {
        val state = _uiState.value
        val items = state.selected.mapNotNull { LayoutEngine.findItem(state.layout, it) }
        val without = items.fold(state.layout) { rest, item -> LayoutEngine.removeItem(rest, item.id) }
        finishSelection(state, without, if (items.size == 1) removedText(items[0]) else "${items.size} öğe kaldırıldı", items)
    }

    private fun finishSelection(state: HomeUiState, layout: LauncherLayout, done: String, removed: List<HomeItem> = emptyList()) {
        commitLayout(LayoutEngine.ensureTrailingEmptyPage(layout), release = false)
        clearSelection()
        offerUndo(removed, state.layout, done)
    }

    /** An item was held and let go where it was: an app shows its menu, anything else is there to be arranged. */
    fun onHeldInPlace(payload: DragPayload) {
        val app = payload.item as? HomeItem.App
        when (val source = payload.source) {
            is DragSource.Folder -> app?.let { openAppMenu(Overlay.AppActions(it.appKey, folderId = source.folderId)) }
            else -> if (app != null) openAppMenu(Overlay.AppActions(app.appKey, itemId = app.id)) else enterJiggle()
        }
    }

    fun onDragStarted(payload: DragPayload) {
        // A folder stays open for its apps to be arranged; it closes when the finger leaves it.
        enterJiggle()
        mutateLayout { LayoutEngine.ensureTrailingEmptyPage(it) }
    }

    fun onDrop(payload: DragPayload, target: DropTarget) {
        val state = _uiState.value
        val source = payload.source
        // Let go without going anywhere: back into the folder, which is still there to look at.
        if (target == DropTarget.None && source is DragSource.Folder) openFolder(source.folderId)
        if (payload.item.id in state.selected) {
            if (target == DropTarget.RemoveFromHome) return removeSelected()
            LayoutEngine.dropTogether(state.layout, payload, target, state.selected, state.grid, ::folderNameFor)
                ?.let { return finishSelection(state, it, "${state.selected.size} öğe taşındı") }
        }
        val outcome = LayoutEngine.applyDrop(state.layout, payload, target, state.grid, ::folderNameFor)
        var layout = outcome.layout
        layout = if (state.isJiggleMode) LayoutEngine.ensureTrailingEmptyPage(layout) else LayoutEngine.removeEmptyPages(layout)
        val removed = target == DropTarget.RemoveFromHome && outcome.accepted
        commitLayout(layout, release = !removed)
        if (removed) offerUndo(listOf(payload.item), state.layout, removedText(payload.item))
        if (payload.item.isWidget && target.mergeId != null && outcome.accepted) offerUndo(emptyList(), state.layout, "Üst üste: kaydırınca değişir")
        (outcome.effect as? DropEffect.Uninstall)?.let { state.apps[it.appKey] }?.let(::requestUninstall)
    }

    fun onCurrentPageChanged(page: Int, libraryVisible: Boolean) {
        currentPage = page
        isLibraryVisible = libraryVisible
    }

    // ------------------------------------------------------------------ removal

    /** Swiping up on a home page. */
    fun onSwipeUp() {
        if (_uiState.value.settings.swipeUpLibrary) send(LauncherEvent.ScrollToPage(_uiState.value.layout.pages.size, animate = true))
    }

    /** Pulling a home page down, when that is not for search. */
    fun onPullDown() {
        if (_uiState.value.settings.swipeDown == SwipeDownAction.NOTIFICATIONS) send(LauncherEvent.ShowNotifications)
    }

    fun requestRemove(itemId: String) {
        _uiState.update { it.copy(overlay = Overlay.RemoveConfirm(itemId)) }
    }

    fun removeFromHome(itemId: String) {
        val before = _uiState.value.layout
        val item = LayoutEngine.findItem(before, itemId)
        val without = LayoutEngine.removeItem(before, itemId)
        commitLayout(if (_uiState.value.isJiggleMode) without else LayoutEngine.removeEmptyPages(without), release = false)
        if (item != null) offerUndo(listOf(item), before, removedText(item))
        dismissOverlay()
    }

    /** [items] were taken off; none when they were only moved. */
    private class Removal(val items: List<HomeItem>, val before: LauncherLayout, val after: LauncherLayout)
    private var removal: Removal? = null
    private var removalJob: Job? = null

    /** Android gets a removed widget or shortcut back only once it can't be put back any more. */
    private fun offerUndo(items: List<HomeItem>, before: LauncherLayout, done: String) {
        endUndo()
        removal = Removal(items, before, _uiState.value.layout)
        _uiState.update { it.copy(removed = done) }
        removalJob = viewModelScope.launch {
            delay(UNDO_MS)
            endUndo()
        }
    }

    private fun removedText(item: HomeItem): String {
        val name = when (item) {
            is HomeItem.App -> _uiState.value.apps[item.appKey]?.label ?: "Uygulama"
            is HomeItem.Folder -> item.folder.name
            is HomeItem.Shortcut -> item.label
            is HomeItem.BuiltInWidget -> item.type.displayName
            is HomeItem.AndroidWidget -> "Widget"
            is HomeItem.WidgetStack -> "Widget yığını"
        }
        return "“$name” kaldırıldı"
    }

    private fun endUndo() {
        removalJob?.cancel()
        val done = removal ?: return
        removal = null
        _uiState.update { it.copy(removed = null) }
        val now = _uiState.value.layout
        releaseShortcuts(done.before, now)
        val widgets = done.items.flatMap { it.singleWidgets }.filterIsInstance<HomeItem.AndroidWidget>().map { it.appWidgetId } - LayoutEngine.widgetIds(now)
        if (widgets.isNotEmpty()) viewModelScope.launch(Dispatchers.IO) { widgets.forEach(widgetHost::deleteId) }
    }

    fun undoRemoval() {
        val undone = removal ?: return
        val now = _uiState.value.layout
        fun pageOf(item: HomeItem): Int? =
            if (undone.before.dock.any { it.id == item.id }) null else LayoutEngine.pageIndexOf(undone.before, item.id).let { if (it < 0) homePage() else it }
        // Edit mode keeps an empty page at the end, and takes it away when it is left.
        if (LayoutEngine.removeEmptyPages(now) == LayoutEngine.removeEmptyPages(undone.after)) {
            commitLayout(if (_uiState.value.isJiggleMode) undone.before else LayoutEngine.removeEmptyPages(undone.before))
        } else {
            // Something else changed meanwhile, and stays. What was only moved can't be told apart from it.
            if (undone.items.isEmpty()) send(LauncherEvent.Message("Ana ekran bu arada değişti; geri alınamadı"))
            commitLayout(undone.items.fold(now) { layout, item -> LayoutEngine.putBack(layout, item, pageOf(item), _uiState.value.grid) })
        }
        val page = undone.items.firstNotNullOfOrNull(::pageOf)
        if (page != null) send(LauncherEvent.ScrollToPage(page.coerceAtMost(_uiState.value.layout.pages.lastIndex), animate = true))
        endUndo()
    }

    // ------------------------------------------------------------------ app menu

    fun showAppActions(app: AppInfo) {
        val fromSearch = _uiState.value.overlay == Overlay.Search
        if (fromSearch) send(LauncherEvent.HideKeyboard)
        openAppMenu(Overlay.AppActions(app.key, fromSearch))
    }

    private var shortcutsJob: Job? = null

    private fun openAppMenu(menu: Overlay.AppActions) {
        val app = _uiState.value.apps[menu.appKey] ?: return
        _uiState.update { it.copy(overlay = menu, appShortcuts = emptyList(), appHasWidgets = false) }
        shortcutsJob?.cancel()
        shortcutsJob = viewModelScope.launch {
            val shortcuts = container.appShortcuts.load(app)
            // Together, so that the menu grows only once.
            val widgets = app.user == 0L && widgetHost.offersWidgets(app.packageName)
            _uiState.update { if (it.overlay == menu) it.copy(appShortcuts = shortcuts, appHasWidgets = widgets) else it }
        }
    }

    fun openNote(note: HomeNote) {
        closeSearch()
        _uiState.update { it.copy(overlay = Overlay.EditWidget(note.widgetId)) }
    }

    fun openFound(shortcut: AppShortcut) {
        closeSearch()
        send(LauncherEvent.LaunchShortcut(shortcut))
    }

    fun openShortcut(shortcut: AppShortcut) {
        closeAppMenu()
        send(LauncherEvent.LaunchShortcut(shortcut))
    }

    /** A button of a notification in the app's menu. */
    fun pressButton(notification: LockNotification, button: NotificationButton) {
        closeAppMenu()
        if (button.takesText) {
            _uiState.update { it.copy(overlay = Overlay.Reply(notification.key, button.index, notification.title.ifBlank { notification.appLabel }, notification.text)) }
        } else if (!notificationHub.press(notification.key, button.index)) {
            send(LauncherEvent.Message("Bu bildirim artık yok"))
        }
    }

    fun sendReply(text: String) {
        val ask = _uiState.value.overlay as? Overlay.Reply ?: return
        // The sheet stays, with nothing lost, until there is something to send.
        val answer = text.trim().ifEmpty { return }
        dismissOverlay()
        send(LauncherEvent.HideKeyboard)
        send(LauncherEvent.Message(if (notificationHub.press(ask.key, ask.button, answer)) "Yanıt gönderildi" else "Yanıt gönderilemedi; bildirim artık yok"))
    }

    fun openAppDetails(app: AppInfo) {
        dismissOverlay()
        send(LauncherEvent.OpenAppDetails(app))
    }

    fun askNewName(app: AppInfo) {
        closeAppMenu()
        _uiState.update { it.copy(overlay = Overlay.RenameApp(app.key)) }
    }

    /** Blank, or the app's own name: back to that. */
    fun renameApp(app: AppInfo, name: String) {
        dismissOverlay()
        send(LauncherEvent.HideKeyboard)
        val wanted = name.trim()
        updateSettings { it.copy(appNames = if (wanted.isEmpty() || wanted == app.ownLabel) it.appNames - app.key else it.appNames + (app.key to wanted)) }
    }

    fun askNewCategory(app: AppInfo) {
        closeAppMenu()
        _uiState.update { it.copy(overlay = Overlay.ChangeCategory(app.key)) }
    }

    /** Null: back to the category the launcher finds itself. */
    fun changeCategory(app: AppInfo, category: AppCategory?) {
        dismissOverlay()
        updateSettings { it.copy(appCategories = if (category == null) it.appCategories - app.key else it.appCategories + (app.key to category.name)) }
    }

    fun askNewIcon(app: AppInfo) {
        closeAppMenu()
        refreshIconPacks()
        _uiState.update { it.copy(overlay = Overlay.ChangeIcon(app.key)) }
    }

    /** Null: back to the icon the app has like all others. */
    fun changeIcon(app: AppInfo, icon: OwnIcon?) {
        dismissOverlay()
        send(LauncherEvent.HideKeyboard)
        updateSettings { it.copy(appIcons = if (icon == null) it.appIcons - app.key else it.appIcons + (app.key to icon.text)) }
    }

    /** The app a picture is being picked for, outside the launcher. */
    private var pictureFor: String? = null

    fun pickIconPicture(app: AppInfo) {
        pictureFor = app.key
        photoFor = null
        send(LauncherEvent.PickIconPicture)
    }

    /** The photo widget a picture is being chosen for. */
    private var photoFor: String? = null

    val photos get() = container.photos

    private fun pickPhoto(widgetId: String) {
        photoFor = widgetId
        send(LauncherEvent.PickIconPicture)
    }

    private fun usePhoto(widgetId: String, source: Uri) {
        val used = LayoutEngine.widgets(_uiState.value.layout).filterIsInstance<HomeItem.BuiltInWidget>().filter { it.type == BuiltInWidgetType.PHOTO }.mapTo(HashSet()) { it.text }
        viewModelScope.launch {
            val id = withContext(Dispatchers.IO) { readPicture(source) { container.photos.save(it, used) } }
            if (id == null) send(LauncherEvent.Message("Bu resim açılamadı; başka birini dene")) else setWidgetText(widgetId, id)
        }
    }

    /** The widget someone is being chosen for. */
    private var personFor: String? = null

    fun pickPerson(widgetId: String) {
        personFor = widgetId
        send(LauncherEvent.PickPerson)
    }

    /** Android lets the launcher read the one number that was chosen, so it needs no permission for the contacts. */
    fun usePerson(source: Uri) {
        val widgetId = personFor ?: return send(LauncherEvent.Message("Kişi alınamadı; yeniden dene"))
        personFor = null
        viewModelScope.launch {
            val person = withContext(Dispatchers.IO) {
                try {
                    val columns = arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER)
                    container.application.contentResolver.query(source, columns, null, null, null)?.use { row ->
                        if (row.moveToFirst()) row.getString(0).orEmpty() to row.getString(1).orEmpty() else null
                    }
                } catch (e: RuntimeException) { // whatever the contacts app throws across
                    null
                }
            }
            if (person == null || person.second.isBlank()) return@launch send(LauncherEvent.Message("Bu kişinin numarası okunamadı"))
            mutateLayout { LayoutEngine.changeBuiltIn(it, widgetId) { widget -> widget.copy(text = People.with(widget.text, person.first, person.second)) } }
        }
    }

    fun callPerson(person: Person) = openDirect(DirectAction.Dial(person.number, person.name))

    /** What [keep] makes of the picture; null when it cannot be read. */
    private fun <T> readPicture(source: Uri, keep: (ByteArray) -> T): T? = try {
        val input = container.application.contentResolver.openInputStream(source) ?: throw IOException("no stream")
        keep(input.use { it.readAtMost(OwnPictures.MAX_BYTES) } ?: throw IOException("too big"))
    } catch (e: IOException) {
        null
    } catch (e: RuntimeException) { // whatever the gallery throws across
        null
    } catch (e: OutOfMemoryError) {
        null
    }

    /** The user chose a picture for the app or the photo widget they were changing. */
    fun useIconPicture(source: Uri) {
        photoFor?.let {
            photoFor = null
            return usePhoto(it, source)
        }
        val key = pictureFor ?: return send(LauncherEvent.Message("Resim alınamadı; yeniden dene"))
        pictureFor = null
        val used = _uiState.value.settings.appIcons.values.mapNotNullTo(HashSet()) { (OwnIcon.of(it) as? OwnIcon.Picture)?.id }
        viewModelScope.launch {
            val icon = withContext(Dispatchers.IO) { readPicture(source) { container.ownPictures.save(it, used) } }
            if (icon == null) return@launch send(LauncherEvent.Message("Bu resim açılamadı; başka birini dene"))
            if (_uiState.value.overlay == Overlay.ChangeIcon(key)) dismissOverlay()
            updateSettings { it.copy(appIcons = it.appIcons + (key to icon.text)) }
        }
    }

    /** Null when there is more than [limit]. */
    private fun InputStream.readAtMost(limit: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val n = read(buffer)
            if (n < 0) return out.toByteArray()
            if (out.size() + n > limit) return null
            out.write(buffer, 0, n)
        }
    }

    /** Takes an app out of sight everywhere; it stays installed. */
    fun hideApp(app: AppInfo) {
        closeAppMenu()
        closeFolder()
        updateSettings { it.copy(hiddenApps = it.hiddenApps + app.key) }
        setRecentKeys(recentKeys - app.key)
        setHabits(habits.without(app.key))
        refreshSuggestions()
        mutateLayout { LayoutEngine.prune(it, _uiState.value.apps.keys - app.key) }
        send(LauncherEvent.Message("“${app.label}” gizlendi. Ayarlar › Gizli uygulamalar'dan geri getirebilirsin."))
    }

    fun unhideApp(app: AppInfo) = updateSettings { it.copy(hiddenApps = it.hiddenApps - app.key) }

    fun openPages() = _uiState.update { it.copy(overlay = Overlay.Pages) }

    fun movePage(from: Int, to: Int) = mutateLayout { LayoutEngine.movePage(it, from, to) }

    /** Apps of one category on a page go into a folder of its name; an app alone in its category stays out. */
    fun folderPage(index: Int) {
        val state = _uiState.value
        val apps = state.layout.pages.getOrNull(index)?.items?.filterIsInstance<HomeItem.App>().orEmpty()
        val groups = apps.filter { it.appKey in state.apps }.groupBy { state.apps.getValue(it.appKey).category }.values.filter { it.size > 1 }
        if (groups.isEmpty()) return send(LauncherEvent.Message("Bu sayfada aynı kategoriden iki uygulama yok"))
        mutateLayout { layout ->
            val grouped = groups.fold(layout) { rest, group -> LayoutEngine.groupIntoFolder(rest, group.map { it.id }, ::folderNameFor) ?: rest }
            LayoutEngine.tidyPage(grouped, index, state.grid)
        }
    }

    fun tidyPage(index: Int, byName: Boolean) {
        val apps = _uiState.value.apps
        fun name(item: HomeItem) = when (item) {
            is HomeItem.App -> apps[item.appKey]?.label
            is HomeItem.Folder -> item.folder.name
            is HomeItem.Shortcut -> item.label
            else -> null
        }.orEmpty()
        val turkish = turkishOrder()
        val order = if (byName) Comparator<HomeItem> { a, b -> turkish.compare(name(a), name(b)) } else null
        mutateLayout { LayoutEngine.tidyPage(it, index, _uiState.value.grid, order) }
    }

    /** Back to how the pages were when their sheet was opened. */
    fun restorePages(pages: List<HomePage>) = mutateLayout { it.copy(pages = pages) }

    fun openNews(fromSettings: Boolean) {
        container.updateManager.newsSeen()
        _uiState.update { it.copy(overlay = Overlay.WhatsNew(fromSettings)) }
    }

    fun openTips() = _uiState.update { it.copy(overlay = Overlay.Tips) }

    fun openHiddenApps() = _uiState.update { it.copy(overlay = Overlay.HiddenApps) }

    fun openWallpapers() = _uiState.update { it.copy(overlay = Overlay.Wallpapers) }

    fun useWallpaper(wallpaper: GlassWallpaper) {
        // To the home screen, where it shows.
        _uiState.update { it.copy(overlay = Overlay.None) }
        viewModelScope.launch {
            if (withContext(Dispatchers.IO) { wallpaperPainter.paint(wallpaper) }) {
                updateSettings { it.copy(backdropSource = BackdropSource.SYSTEM_WALLPAPER, dailyWallpaper = false) }
            } else {
                send(LauncherEvent.Message("Telefon duvar kağıdını değiştirmeye izin vermedi."))
            }
        }
    }

    /** The container paints it. */
    fun setDailyWallpaper(on: Boolean) = updateSettings {
        it.copy(dailyWallpaper = on, backdropSource = if (on) BackdropSource.SYSTEM_WALLPAPER else it.backdropSource)
    }

    fun openLockPrivateApps() = _uiState.update { it.copy(overlay = Overlay.LockPrivateApps) }

    fun toggleLockPrivateApp(app: AppInfo) =
        updateSettings { it.copy(lockPrivateApps = if (app.key in it.lockPrivateApps) it.lockPrivateApps - app.key else it.lockPrivateApps + app.key) }

    fun openFocusApps() = _uiState.update { it.copy(overlay = Overlay.FocusApps()) }

    fun openStudyApps() = _uiState.update { it.copy(overlay = Overlay.FocusApps(fromSettings = false)) }

    fun openLockedApps() = _uiState.update { it.copy(overlay = Overlay.LockedApps) }

    fun editHome() {
        closeAppMenu()
        closeFolder()
        enterJiggle()
    }

    /** Leaves the menu, and the search it may have been opened from. */
    private fun closeAppMenu() {
        query.value = ""
        _uiState.update { it.copy(overlay = Overlay.None, searchQuery = "") }
        send(LauncherEvent.HideKeyboard)
    }

    fun addToDock(menu: Overlay.AppActions) {
        val state = _uiState.value
        val item = menu.itemId?.let { LayoutEngine.findItem(state.layout, it) } ?: HomeItem.App(LayoutEngine.newId("app"), menu.appKey)
        val source = menu.folderId?.let { DragSource.Folder(it) } ?: DragSource.Page(currentPage)
        closeAppMenu()
        closeFolder()
        val outcome = LayoutEngine.applyDrop(
            state.layout, DragPayload(item, source), DropTarget.Dock(state.layout.dock.size), state.grid, ::folderNameFor,
        )
        commitLayout(LayoutEngine.removeEmptyPages(outcome.layout))
    }

    /** From the dock to the page in view, or the next one with room. */
    fun moveOffDock(menu: Overlay.AppActions) {
        val item = menu.itemId?.let { LayoutEngine.findItem(_uiState.value.layout, it) } ?: return
        dismissOverlay()
        mutateLayout { LayoutEngine.placeAnywhere(LayoutEngine.removeItem(it, item.id), item, _uiState.value.grid, homePage()) }
        scrollToItem(item.id)
    }

    fun takeOutOfFolder(menu: Overlay.AppActions) {
        dismissOverlay()
        menu.folderId?.let { moveOutOfFolder(it, menu.appKey) }
    }

    /** The home page in view; the first one from the App Library. */
    private fun homePage(): Int =
        if (isLibraryVisible) 0 else currentPage.coerceIn(0, (_uiState.value.layout.pages.size - 1).coerceAtLeast(0))

    /** Puts [appKey] on the current home page (or the next one with room) and shows it there. */
    fun addToHome(appKey: String) {
        val state = _uiState.value
        val label = state.apps[appKey]?.label ?: "Uygulama"
        if (appKey in LayoutEngine.keysOnHome(state.layout)) {
            dismissOverlay()
            send(LauncherEvent.Message("“$label” zaten ana ekranda"))
            return
        }
        mutateLayout { LayoutEngine.addApp(it, appKey, state.grid, homePage()) }
        val page = _uiState.value.layout.pages.indexOfFirst { p -> p.items.any { appKey in it.appKeys } }.coerceAtLeast(0)
        query.value = ""
        _uiState.update { it.copy(overlay = Overlay.None, searchQuery = "", isJiggleMode = false, selected = emptyList()) }
        send(LauncherEvent.HideKeyboard)
        send(LauncherEvent.ScrollToPage(page, animate = true))
        send(LauncherEvent.Message("“$label” ana ekrana eklendi"))
    }

    fun requestUninstall(app: AppInfo) {
        dismissOverlay()
        if (app.isSystemApp) {
            send(LauncherEvent.Message("Sistem uygulaması kaldırılamaz. Uygulama ayrıntıları açılıyor."))
            send(LauncherEvent.OpenAppDetails(app))
        } else {
            send(LauncherEvent.Uninstall(app))
        }
    }

    // ------------------------------------------------------------------ folders

    fun openFolder(folderId: String) {
        _uiState.update { it.copy(openFolderId = folderId) }
    }

    fun closeFolder() {
        if (_uiState.value.openFolderId != null) _uiState.update { it.copy(openFolderId = null) }
    }

    fun renameFolder(folderId: String, name: String) {
        mutateLayout { LayoutEngine.renameFolder(it, folderId, name.trim().ifEmpty { "Klasör" }.take(40)) }
    }

    fun colorFolder(folderId: String, color: AccentColor?) {
        mutateLayout { LayoutEngine.colorFolder(it, folderId, color) }
    }

    fun chooseForFolder(folderId: String) = _uiState.update { it.copy(overlay = Overlay.FolderApps(folderId)) }

    fun addToFolder(folderId: String, keys: List<String>) {
        dismissOverlay()
        if (keys.isNotEmpty()) mutateLayout { LayoutEngine.addToFolder(it, folderId, keys) }
    }

    fun resizeFolder(folderId: String, big: Boolean) {
        val state = _uiState.value
        val resized = LayoutEngine.resizeFolder(state.layout, folderId, big, state.grid)
            ?: return send(LauncherEvent.Message("Bu sayfada 2×2 boş yer yok; önce yer aç"))
        closeFolder()
        commitLayout(resized)
    }

    /** Edit-mode "–" inside a folder: the app moves back onto the home screen. */
    fun moveOutOfFolder(folderId: String, appKey: String) {
        val state = _uiState.value
        mutateLayout { layout ->
            val removed = LayoutEngine.removeFromFolder(layout, folderId, appKey)
            LayoutEngine.placeAnywhere(removed, HomeItem.App(LayoutEngine.newId("app"), appKey), state.grid, currentPage)
        }
        if (LayoutEngine.findFolder(_uiState.value.layout, folderId) == null) closeFolder()
    }

    // ------------------------------------------------------------------ search

    fun openSearch() {
        closeFolder()
        exitJiggle()
        _uiState.update { state ->
            val recent = if (state.settings.searchRecents) recentKeys.mapNotNull(state.apps::get).take(SHOWN_RECENT) else emptyList()
            state.copy(overlay = Overlay.Search, recentApps = recent)
        }
        val state = _uiState.value
        searchedShortcutsJob?.cancel()
        searchedShortcutsJob = viewModelScope.launch {
            // A chat's name is not shown for an app that only its owner may open.
            val shown = visible(state.allApps, state.settings.hiddenApps + state.settings.lockedApps)
            searchedShortcuts.value = if (state.settings.searchShortcuts) container.appShortcuts.all(shown) else emptyList()
        }
    }

    fun closeSearch() {
        if (_uiState.value.overlay != Overlay.Search) return
        query.value = ""
        _uiState.update { it.copy(overlay = Overlay.None, searchQuery = "") }
        send(LauncherEvent.HideKeyboard)
    }

    fun onQueryChange(text: String) {
        val bounded = text.take(80)
        _uiState.update { it.copy(searchQuery = bounded) }
        query.value = bounded
    }

    fun launchBestMatch() {
        val state = _uiState.value
        // Enter can come before the results of the last letter.
        val results = state.searchResults.takeIf { it.query == state.searchQuery } ?: search(state.searchQuery, state.allApps)
        val best = results.bestMatch
        when {
            results.answer != null -> copyAnswer(results.answer)
            // Enter opens an app before it calls someone of the same name.
            results.direct.isNotEmpty() && (best == null || (results.direct.first() as? DirectAction.Dial)?.name == null) -> openDirect(results.direct.first())
            best != null -> onAppTap(best, null)
            results.shortcuts.isNotEmpty() -> openFound(results.shortcuts.first())
            results.notes.isNotEmpty() -> openNote(results.notes.first())
            results.phoneSettings.isNotEmpty() -> openPhoneSetting(results.phoneSettings.first())
            results.launcherSettings.isNotEmpty() -> openLauncherSetting(results.launcherSettings.first())
            state.searchQuery.isNotBlank() && state.settings.searchWeb -> webSearch()
        }
    }

    fun copyAnswer(answer: SearchAnswer) = send(LauncherEvent.CopyText(answer.value))

    fun openDirect(action: DirectAction) {
        closeSearch()
        send(LauncherEvent.StartIntent(action.intent(), action.failure))
    }

    /** From edit mode: a widget's own setup screen, or the sheet of one of the launcher's own. */
    fun setUpAgain(item: HomeItem) {
        when (item) {
            is HomeItem.BuiltInWidget -> onWidgetTap(item)
            is HomeItem.AndroidWidget -> send(LauncherEvent.ConfigureWidget(item.appWidgetId))
            is HomeItem.WidgetStack -> _uiState.update { it.copy(overlay = Overlay.WidgetStack(item.id)) }
            else -> Unit
        }
    }

    fun openPhoneSetting(setting: PhoneSetting) {
        closeSearch()
        if (setting.action == null) openSettings() else send(LauncherEvent.StartIntent(Intent(setting.action), "${setting.title} ayarı açılamadı"))
    }

    fun openLauncherSetting(setting: LauncherSetting) {
        closeSearch()
        openSettings(setting.section)
    }

    fun webSearch() {
        val q = _uiState.value.searchQuery.trim()
        if (q.isNotEmpty()) send(LauncherEvent.WebSearch(q))
    }

    fun storeSearch() {
        val q = _uiState.value.searchQuery.trim()
        if (q.isNotEmpty()) send(LauncherEvent.StoreSearch(q))
    }

    // ------------------------------------------------------------------ assistant

    /** Opens the assistant sheet, optionally asking [question] right away. */
    fun openAssistant(question: String? = null) {
        if (!_uiState.value.settings.assistantEnabled) return
        if (_uiState.value.overlay == Overlay.Search) closeSearch()
        closeFolder()
        exitJiggle()
        _uiState.update { it.copy(overlay = Overlay.Assistant) }
        assistant.open(question?.trim()?.takeIf { it.isNotEmpty() })
    }

    /** Spotlight's "Asistana sor" row: the query becomes the first question. */
    fun askAssistantFromSearch() = openAssistant(_uiState.value.searchQuery)

    val modelDownload = object : ModelDownload {
        override val isMetered: Boolean get() = isMetered(container.application)

        override fun start(overMobileData: Boolean) {
            container.tiniModel.overMobileData = overMobileData
            assistant.downloadModel()
        }
    }

    /** Removes Tini's model from the phone (over a gigabyte); the assistant then offers to download it again. */
    fun deleteAssistantModel() {
        dismissOverlay()
        assistant.newChat()
        viewModelScope.launch(Dispatchers.IO) {
            container.tiniServer.stop()
            container.tiniModel.delete()
        }
    }

    // ------------------------------------------------------------------ overlays

    /** Opens the settings at the top, or at [section]. */
    fun openSettings(section: SettingsSection? = null) {
        closeFolder()
        refreshIconPacks()
        _uiState.update { it.copy(overlay = Overlay.Settings, settingsVisit = SettingsVisit(it.settingsVisit.number + 1, section)) }
    }

    fun openWidgetPicker(of: AppInfo? = null) {
        closeFolder()
        _uiState.update { it.copy(overlay = Overlay.WidgetPicker(of)) }
        viewModelScope.launch {
            val providers = widgetHost.installedProviders()
            _uiState.update { it.copy(widgetProviders = providers) }
        }
    }

    fun requestReset() {
        _uiState.update { it.copy(overlay = Overlay.ResetConfirm) }
    }

    fun requestSettingsReset() {
        _uiState.update { it.copy(overlay = Overlay.SettingsResetConfirm) }
    }

    fun requestModelDelete() {
        _uiState.update { it.copy(overlay = Overlay.ModelDeleteConfirm) }
    }

    fun dismissOverlay() {
        val overlay = _uiState.value.overlay
        if (overlay == Overlay.None) return
        when (overlay) {
            Overlay.Search -> closeSearch()
            Overlay.Assistant -> {
                assistant.hide()
                _uiState.update { it.copy(overlay = Overlay.None) }
                send(LauncherEvent.HideKeyboard)
            }
            // Asked from the settings, so "no" goes back there.
            Overlay.SettingsResetConfirm, Overlay.ResetConfirm, Overlay.ModelDeleteConfirm, is Overlay.RestoreConfirm, Overlay.HiddenApps, Overlay.LockedApps, Overlay.LockPrivateApps, Overlay.Wallpapers, Overlay.Tips, is Overlay.LocalBackups -> _uiState.update { it.copy(overlay = Overlay.Settings) }
            is Overlay.WhatsNew -> _uiState.update { it.copy(overlay = if (overlay.fromSettings) Overlay.Settings else Overlay.None) }
            is Overlay.FocusApps -> _uiState.update { it.copy(overlay = if (overlay.fromSettings) Overlay.Settings else Overlay.None) }
            is Overlay.ScreenLockAccess -> _uiState.update { it.copy(overlay = if (overlay.fromSettings) Overlay.Settings else Overlay.None) }
            is Overlay.AppActions -> _uiState.update { it.copy(overlay = if (overlay.fromSearch) Overlay.Search else Overlay.None) }
            else -> _uiState.update { it.copy(overlay = Overlay.None) }
        }
    }

    // ------------------------------------------------------------------ widgets

    fun addBuiltInWidget(type: BuiltInWidgetType, spanX: Int, spanY: Int) {
        val state = _uiState.value
        val grid = state.grid
        val widget = HomeItem.BuiltInWidget(
            id = LayoutEngine.newId("widget"),
            type = type,
            spanX = spanX.coerceIn(1, grid.columns),
            spanY = spanY.coerceIn(1, grid.rows),
        )
        mutateLayout { LayoutEngine.placeAnywhere(it, widget, grid, currentPage) }
        dismissOverlay()
        scrollToItem(widget.id)
        // These say nothing yet.
        if (type == BuiltInWidgetType.PHOTO) pickPhoto(widget.id)
        if (type == BuiltInWidgetType.PEOPLE) pickPerson(widget.id)
        if (type == BuiltInWidgetType.NOTE || type == BuiltInWidgetType.TODO || type == BuiltInWidgetType.HABITS || type == BuiltInWidgetType.TIMETABLE || type == BuiltInWidgetType.MARKS || type == BuiltInWidgetType.CARDS || type == BuiltInWidgetType.COUNTDOWN) _uiState.update { it.copy(overlay = Overlay.EditWidget(widget.id)) }
    }

    fun requestAndroidWidget(entry: WidgetProviderEntry) {
        dismissOverlay()
        send(LauncherEvent.StartWidgetBinding(entry.provider, currentPage))
    }

    /** A widget Android no longer knows: from a backup, or its app was away. */
    fun setUpWidget(item: HomeItem.AndroidWidget) {
        val provider = ComponentName.unflattenFromString(item.provider)
        if (provider == null || !widgetHost.isInstalled(provider)) {
            send(LauncherEvent.Message("Bu widget'ın uygulaması yüklü değil"))
        } else {
            send(LauncherEvent.StartWidgetBinding(provider, currentPage, item.id))
        }
    }

    /** Called by the activity once the widget id is bound (and configured if required); [itemId] is the widget that waited for it. */
    fun onAndroidWidgetReady(appWidgetId: Int, provider: ComponentName, spanX: Int, spanY: Int, page: Int, itemId: String? = null) {
        viewModelScope.launch {
            // Android may have ended the launcher while the widget's setup screen was open.
            val ready = uiState.first { it.isReady }
            val grid = ready.grid
            val waiting = LayoutEngine.widgets(ready.layout).firstOrNull { it.id == itemId } as? HomeItem.AndroidWidget
            if (waiting != null) {
                mutateLayout { LayoutEngine.withWidgetId(it, waiting.id, appWidgetId) }
                widgetHost.release(appWidgetId)
                if (waiting.appWidgetId != LayoutEngine.NO_WIDGET) widgetHost.deleteId(waiting.appWidgetId)
                return@launch
            }
            val widget = HomeItem.AndroidWidget(
                id = LayoutEngine.newId("awidget"),
                appWidgetId = appWidgetId,
                provider = provider.flattenToString(),
                spanX = spanX.coerceIn(1, grid.columns),
                spanY = spanY.coerceIn(1, grid.rows),
            )
            mutateLayout { LayoutEngine.placeAnywhere(it, widget, grid, page) }
            widgetHost.release(appWidgetId)
            scrollToItem(widget.id)
        }
    }

    fun onAndroidWidgetFailed(message: String) {
        send(LauncherEvent.Message(message))
    }

    private fun scrollToItem(itemId: String) {
        val index = LayoutEngine.pageIndexOf(_uiState.value.layout, itemId)
        if (index >= 0) send(LauncherEvent.ScrollToPage(index, animate = true))
    }

    // ------------------------------------------------------------------ settings

    fun updateSettings(transform: (LauncherSettings) -> LauncherSettings) {
        val old = _uiState.value.settings
        val wanted = transform(old).sanitized()
        // Code mode wears its own theme and backdrop, so a change to either ends it to be seen.
        val hidden = wanted.codeMode && old.codeMode &&
            (wanted.themeMode != old.themeMode || wanted.backdropSource != old.backdropSource)
        val new = if (hidden) wanted.copy(codeMode = false) else wanted
        if (new == old) return
        _uiState.update { it.copy(settings = new) }
        settingsWrites.tryEmit(new)
        if (new.tiniKeepLoaded != old.tiniKeepLoaded) {
            container.keepTiniLoaded = new.tiniKeepLoaded
            viewModelScope.launch(Dispatchers.IO) { container.tiniServer.onKeepLoadedChanged() }
            if (new.tiniKeepLoaded) assistant.warmUp()
        }
        if (new.searchRecents != old.searchRecents) {
            if (!new.searchRecents) {
                setRecentKeys(emptyList())
                setHabits(AppHabits())
            }
            refreshSuggestions()
        }
        if (new.gridPreset != old.gridPreset) {
            val grid = new.gridPreset.toConfig()
            viewModelScope.launch { mutateLayoutAsync { LayoutEngine.reflow(it, grid) } }
        }
        if (new.hiddenApps != old.hiddenApps) _uiState.update { it.copy(allApps = visible(it.apps.values.toList(), new.hiddenApps)) }
        if (new.appNames != old.appNames || new.appCategories != old.appCategories) appRepository.setOwn(new.appNames, new.appCategories)
        if (new.lockLayout && !old.lockLayout) exitJiggle()
        if (new.iconPackPackage != old.iconPackPackage) container.iconCache.setIconPack(new.iconPackPackage)
        container.iconCache.setIconShape(new.iconShape)
        container.iconCache.setOwnIcons(new.appIcons)
        container.iconCache.setIconLook(new.iconLook)
        if (new.backdropSource != old.backdropSource) container.wallpaperRepository.setSource(new.backdropSource)
        if (new.blurIntensity != old.blurIntensity) container.wallpaperRepository.setFallbackBlur(new.blurIntensity)
    }

    fun resetLayout() {
        endUndo()
        val state = _uiState.value
        viewModelScope.launch {
            remember(always = true)
            val snapshot = appRepository.state.value
            val fresh = withContext(Dispatchers.Default) {
                LayoutEngine.defaultLayout(snapshot.apps, snapshot.defaultDockPackages, state.grid)
            }
            withContext(Dispatchers.IO) { LayoutEngine.widgetIds(state.layout).forEach(widgetHost::deleteId) }
            commitLayout(fresh)
            _uiState.update { it.copy(overlay = Overlay.None, isJiggleMode = false, selected = emptyList(), openFolderId = null) }
            send(LauncherEvent.ScrollToPage(0, animate = true))
            send(LauncherEvent.Message("Ana ekran sıfırlandı. Eski hâli Ayarlar › Önceki ana ekranlar'da duruyor."))
        }
    }

    fun resetSettings() {
        val before = _uiState.value
        viewModelScope.launch { remember(always = true, before) }
        // Hidden and renamed apps are the user's own work, like the folders; a reset must not show what was hidden.
        updateSettings { LauncherSettings(wallpaperPermissionAsked = it.wallpaperPermissionAsked, hiddenApps = it.hiddenApps, lockedApps = it.lockedApps, focusApps = it.focusApps, appLimits = it.appLimits, lockPrivateApps = it.lockPrivateApps, studied = it.studied, appNames = it.appNames, appIcons = it.appIcons, appCategories = it.appCategories) }
        _uiState.update { it.copy(overlay = Overlay.Settings) }
        send(LauncherEvent.Message("Ayarlar varsayılana döndürüldü"))
    }

    // ------------------------------------------------------------------ backup

    /** Remembers the home screen as it is; [always] before something that replaces it. */
    private suspend fun remember(always: Boolean, state: HomeUiState = _uiState.value) {
        if (!state.isReady) return
        withContext(Dispatchers.IO) {
            val layout = LayoutEngine.removeEmptyPages(state.layout)
            container.localBackups.save(PhoneBackup.create(state.settings, layout, state.apps, BuildConfig.VERSION_NAME, withPeople = true), always)
        }
    }

    private suspend fun rememberDaily() {
        _uiState.first { it.isReady }
        while (true) {
            delay(REMEMBER_AFTER_MS)
            remember(always = false)
            delay(REMEMBER_CHECK_MS)
        }
    }

    fun openLocalBackups() {
        viewModelScope.launch {
            val list = withContext(Dispatchers.IO) { container.localBackups.list() }
            _uiState.update { it.copy(overlay = Overlay.LocalBackups(list)) }
        }
    }

    /** Asks before anything changes, as for a file. */
    fun pickLocalBackup(chosen: LocalBackup) {
        viewModelScope.launch {
            val state = _uiState.value
            val confirm = withContext(Dispatchers.IO) {
                try {
                    container.localBackups.read(chosen.at)?.let { backup ->
                        Overlay.RestoreConfirm(backup, PhoneBackup.plan(backup, state.settings, state.apps, installedIconPacks(), LayoutEngine.shortcuts(state.layout)).text)
                    }
                } catch (e: BackupException) {
                    null
                }
            }
            if (confirm != null) _uiState.update { it.copy(overlay = confirm) } else send(LauncherEvent.Message("Bu kayıt okunamadı"))
        }
    }

    fun saveBackup() = send(LauncherEvent.SaveBackupAs(BackupFormat.fileName()))
    fun pickBackup() = send(LauncherEvent.PickBackup)

    /** The user chose where the backup goes. */
    fun writeBackup(target: Uri) {
        viewModelScope.launch {
            // Android may have ended the launcher while the file picker was open.
            val state = uiState.first { it.isReady }
            val saved = withContext(Dispatchers.IO) {
                try {
                    val text = BackupFormat.write(PhoneBackup.create(state.settings, state.layout, state.apps, BuildConfig.VERSION_NAME))
                    val out = container.application.contentResolver.openOutputStream(target, "wt") ?: throw IOException("no stream")
                    out.use { it.write(text.toByteArray()) }
                    true
                } catch (e: IOException) {
                    false
                } catch (e: RuntimeException) { // whatever the storage app throws across
                    false
                }
            }
            send(LauncherEvent.Message(if (saved) "Yedek kaydedildi" else "Yedek yazılamadı; başka bir klasör dene"))
        }
    }

    /** The user chose a file: reads it and asks before anything changes. */
    fun readBackup(source: Uri) {
        viewModelScope.launch {
            val state = uiState.first { it.isReady }
            try {
                val confirm = withContext(Dispatchers.IO) {
                    val input = container.application.contentResolver.openInputStream(source) ?: throw IOException("no stream")
                    val backup = BackupFormat.read(input.use(BackupFormat::readText), BackupPlatform.ANDROID)
                    Overlay.RestoreConfirm(backup, PhoneBackup.plan(backup, state.settings, state.apps, installedIconPacks(), LayoutEngine.shortcuts(state.layout)).text)
                }
                closeFolder()
                _uiState.update { it.copy(overlay = confirm) }
            } catch (e: BackupException) {
                send(LauncherEvent.Message(e.message.orEmpty()))
            } catch (e: IOException) {
                send(LauncherEvent.Message("Yedek dosyası açılamadı"))
            } catch (e: CancellationException) {
                throw e
            } catch (e: RuntimeException) { // whatever the storage app throws across
                send(LauncherEvent.Message("Yedek dosyası açılamadı"))
            }
        }
    }

    fun restoreBackup() {
        val backup = (_uiState.value.overlay as? Overlay.RestoreConfirm)?.backup ?: return
        _uiState.update { it.copy(overlay = Overlay.None) }
        endUndo()
        exitJiggle()
        viewModelScope.launch {
            remember(always = true)
            val state = _uiState.value
            val plan = withContext(Dispatchers.Default) { PhoneBackup.plan(backup, state.settings, state.apps, installedIconPacks(), LayoutEngine.shortcuts(state.layout)) }
            val bound = plan.layout?.let { withContext(Dispatchers.IO) { bindWidgets(it, state.layout) } }
            // The layout goes first: it is already laid out for the grid the settings switch to.
            if (bound != null) commitLayout(bound.first)
            updateSettings { plan.settings.copy(codeMode = it.codeMode, wallpaperPermissionAsked = it.wallpaperPermissionAsked) }
            if (bound != null) {
                val kept = LayoutEngine.widgetIds(bound.first)
                withContext(Dispatchers.IO) { (LayoutEngine.widgetIds(state.layout) - kept).forEach(widgetHost::deleteId) }
                send(LauncherEvent.ScrollToPage(0, animate = true))
            }
            val lost = bound?.second ?: 0
            send(LauncherEvent.Message(if (lost == 0) "Yedek geri yüklendi" else "Yedek geri yüklendi; $lost widget'ı kurmak için üstüne dokun"))
            if (plan.settings.lockScreenEnabled && !state.settings.lockScreenEnabled) send(LauncherEvent.LockScreenSetup)
        }
    }

    private suspend fun installedIconPacks(): Set<String> =
        container.iconPackManager.discoverPacks().mapTo(HashSet()) { it.packageName }

    /**
     * Widgets already on the home screen keep their id, and with it whatever was set up in them. Those
     * that need the user's yes stay in their place, waiting for a tap; the second value counts them.
     */
    private fun bindWidgets(layout: LauncherLayout, now: LauncherLayout): Pair<LauncherLayout, Int> {
        val free = LayoutEngine.widgets(now).filterIsInstance<HomeItem.AndroidWidget>()
            .filter { widgetHost.providerInfo(it.appWidgetId) != null }.toMutableList()
        var waiting = 0
        return PhoneBackup.withWidgets(layout) { widget ->
            val same = free.filter { it.provider == widget.provider }
            val mine = same.firstOrNull { it.appWidgetId == widget.appWidgetId } ?: same.firstOrNull()
            if (mine != null) {
                free.remove(mine)
                mine.appWidgetId
            } else {
                ComponentName.unflattenFromString(widget.provider)?.takeIf(widgetHost::isInstalled)?.let { provider ->
                    widgetHost.bindSilently(provider) ?: LayoutEngine.NO_WIDGET.also { waiting++ }
                }
            }
        }.first to waiting
    }

    fun markWallpaperPermissionAsked() = updateSettings { it.copy(wallpaperPermissionAsked = true) }

    fun refreshIconPacks() {
        viewModelScope.launch {
            val packs = container.iconPackManager.discoverPacks()
            _uiState.update { it.copy(iconPacks = packs) }
        }
    }

    fun openDefaultLauncherSettings() = send(LauncherEvent.OpenDefaultLauncherSettings)
    fun openWallpaperPicker() = send(LauncherEvent.OpenWallpaperPicker)

    fun setLockScreenEnabled(enabled: Boolean) {
        updateSettings { it.copy(lockScreenEnabled = enabled) }
        if (enabled) send(LauncherEvent.LockScreenSetup)
    }

    fun openOverlayPermission() = send(LauncherEvent.OpenOverlayPermission)
    fun openBackgroundStartPermission() = send(LauncherEvent.OpenBackgroundStartPermission)
    fun openBatteryOptimization() = send(LauncherEvent.OpenBatteryOptimization)

    // ------------------------------------------------------------------ double tap to lock

    fun setRemindTodos(on: Boolean) {
        turn(on) { it.copy(remindTodos = on) }
    }

    fun setLessonReminders(which: LessonReminders) = turn(which != LessonReminders.OFF) { it.copy(lessonReminders = which) }

    /** What waits for the permission to notify. */
    private var onceAllowed: (LauncherSettings) -> LauncherSettings = { it.copy(remindTodos = true) }

    private fun turn(on: Boolean, change: (LauncherSettings) -> LauncherSettings) {
        if (on && !TodoReminder.mayNotify(container.application)) {
            onceAllowed = change
            send(LauncherEvent.AskToNotify)
        } else {
            updateSettings(change)
        }
    }

    fun onMayNotify(yes: Boolean) {
        if (yes) updateSettings(onceAllowed) else send(LauncherEvent.Message("Hatırlatma için Android ayarlarından bildirim izni gerekli."))
    }

    fun setDoubleTap(action: DoubleTapAction) {
        updateSettings { it.withDoubleTap(action) }
        if (action == DoubleTapAction.LOCK && !ScreenLockService.isAllowed(container.application)) explainScreenLockAccess()
    }

    fun explainScreenLockAccess() = _uiState.update { it.copy(overlay = Overlay.ScreenLockAccess(fromSettings = it.overlay == Overlay.Settings)) }

    fun openScreenLockAccess() {
        dismissOverlay()
        send(LauncherEvent.OpenScreenLockAccess)
    }

    /** Two quick taps on an empty spot of a home page. */
    fun onEmptySpaceDoubleTap() {
        val state = _uiState.value
        if (state.isJiggleMode || state.isCodeMode || state.overlay != Overlay.None || state.openFolderId != null) return
        when (state.settings.onDoubleTap) {
            DoubleTapAction.NONE -> Unit
            DoubleTapAction.LOCK -> if (ScreenLockService.SUPPORTED) lockNow()
            DoubleTapAction.TORCH -> toggleTorch()
            DoubleTapAction.TINI -> openAssistant()
        }
    }

    private var torch: TorchController? = null
    private var torchJob: Job? = null

    private fun toggleTorch() {
        if (torchJob?.isActive == true) return
        torchJob = viewModelScope.launch {
            val known = torch ?: withContext(Dispatchers.IO) { TorchController(container.application) }.also {
                torch = it
                it.start()
                // Android tells whether it is lit already only a moment after being asked.
                delay(TORCH_STATE_MS)
            }
            when {
                !known.isAvailable -> send(LauncherEvent.Message("Bu telefonda fener yok."))
                !known.toggle() -> send(LauncherEvent.Message("Fener açılamadı; kamera kullanılıyor olabilir."))
            }
        }
    }

    fun lockNow() {
        when {
            ScreenLockService.lock() -> Unit
            ScreenLockService.isAllowed(container.application) ->
                send(LauncherEvent.Message("Kilitleme hizmeti yanıt vermiyor. Erişilebilirlik ayarlarından kapatıp yeniden aç."))
            else -> explainScreenLockAccess()
        }
    }

    fun openNotificationAccess() = send(LauncherEvent.OpenNotificationAccess)

    fun previewLockScreen() = send(LauncherEvent.PreviewLockScreen)
    fun requestWallpaperAccess() = send(LauncherEvent.RequestWallpaperAccess)

    // ------------------------------------------------------------------ code mode

    /**
     * Opens code mode over the home screen. The press that got here has already started edit mode
     * (and a drag, on an icon) after its first half second; both are undone, so the layout under the
     * mode is the one from before the press. Nothing but the mode's own flag is saved.
     */
    fun enterCodeMode() {
        if (_uiState.value.isCodeMode || _uiState.value.overlay != Overlay.None) return
        prepareCodeWallpaper()
        closeFolder()
        exitJiggle()
        updateSettings { it.copy(codeMode = true) }
    }

    /** Back to the user's own home screen, exactly as it was left. */
    fun exitCodeMode() = updateSettings { it.copy(codeMode = false) }

    /** Paints the mode's backdrop ahead of time, while the finger is still being held. */
    fun prepareCodeWallpaper() {
        if (_codeWallpaper.value != null || codeWallpaperJob?.isActive == true) return
        codeWallpaperJob = viewModelScope.launch {
            _codeWallpaper.value = withContext(Dispatchers.Default) { CodeWallpaper.create(container.application) }
        }
    }

    /** Frees the backdrop (about 12 MB) once the mode is off the screen. */
    fun releaseCodeWallpaper() {
        if (_uiState.value.isCodeMode) return
        codeWallpaperJob?.cancel()
        _codeWallpaper.value = null
    }

    fun openSuggestion(suggestion: CodeSuggestion) = send(LauncherEvent.OpenUrl(suggestion.url))

    private fun buildCodeTools(apps: List<AppInfo>): CodeToolbox<AppInfo> =
        CodeTools.build(apps.filter { it.user == 0L }, CodeSuggestions.android) { app ->
            CodeApp(id = app.packageName, name = app.label, isGame = app.category == AppCategory.GAMES)
        }

    // ------------------------------------------------------------------ system navigation

    /**
     * Home button / onNewIntent: close every transient layer, leave edit mode and return to
     * the first page (animated when the user is already looking at the launcher).
     */
    fun onHomePressed(alreadyOnHome: Boolean) {
        val state = _uiState.value
        val hadLayers = state.overlay != Overlay.None || state.openFolderId != null || state.isJiggleMode
        if (state.overlay == Overlay.Search) closeSearch()
        if (state.overlay == Overlay.Assistant) assistant.hide()
        _uiState.update { it.copy(overlay = Overlay.None, openFolderId = null) }
        exitJiggle()
        send(LauncherEvent.HideKeyboard)
        if (!hadLayers || !alreadyOnHome) send(LauncherEvent.ScrollToPage(0, animate = alreadyOnHome))
    }

    /** Back: Search → other overlays → Folder → App Library → edit mode. Never finishes. */
    fun onBack() {
        val state = _uiState.value
        when {
            state.overlay == Overlay.Search -> closeSearch()
            state.overlay != Overlay.None -> dismissOverlay()
            state.openFolderId != null -> closeFolder()
            isLibraryVisible -> send(LauncherEvent.ScrollToPage((state.layout.pages.size - 1).coerceAtLeast(0), animate = true))
            state.selected.isNotEmpty() -> clearSelection()
            state.isJiggleMode -> exitJiggle()
        }
    }

    override fun onCleared() {
        torch?.stop()
        assistant.dispose()
        super.onCleared()
    }

    companion object {
        private const val WEEK_APPS = 25
        /** Where phones show the screen time themselves. */
        private val WELLBEING = listOf("com.google.android.apps.wellbeing", "com.samsung.android.forest")

        /** An app let through the focus mode opens without a question for this long. */
        const val FOCUS_PASS_MS = 5 * 60 * 1000L
        const val TORCH_STATE_MS = 150L
        private const val MAX_RECENT = 16
        private const val MAX_SUGGESTED = 18
        private const val REMEMBER_AFTER_MS = 60_000L
        private const val REMEMBER_CHECK_MS = 3L * 60 * 60 * 1000
        /** How long something taken off the home screen can be put back. */
        private const val UNDO_MS = 6_000L
        private const val SHOWN_RECENT = 8

        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { HomeViewModel(container) }
        }
    }
}
