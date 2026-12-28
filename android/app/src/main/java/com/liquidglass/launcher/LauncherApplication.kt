package com.liquidglass.launcher

import com.liquidglass.launcher.data.apps.ScreenTime
import com.liquidglass.launcher.reminder.LessonReminder
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.combine
import com.liquidglass.launcher.data.CrashGuard
import com.liquidglass.launcher.model.WebEngine
import com.liquidglass.launcher.customize.DailyWallpaper
import com.liquidglass.launcher.data.registerSystemReceiver
import android.content.IntentFilter
import android.content.Intent
import android.content.Context
import android.content.BroadcastReceiver
import com.liquidglass.launcher.data.Photos
import com.liquidglass.launcher.reminder.TodoReminder
import androidx.compose.ui.graphics.toArgb
import android.app.Application
import android.content.ComponentCallbacks2
import android.content.res.Configuration
import android.util.Log
import com.liquidglass.launcher.ai.PhoneControls
import com.liquidglass.launcher.ai.TiniModelStore
import com.liquidglass.launcher.update.UpdateManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import com.liquidglass.launcher.data.apps.AppRepository
import com.liquidglass.launcher.data.apps.AppShortcuts
import com.liquidglass.launcher.data.apps.IconCache
import com.liquidglass.launcher.data.apps.IconPackManager
import com.liquidglass.launcher.data.apps.OwnPictures
import com.liquidglass.launcher.data.apps.PackageChangeReceiver
import com.liquidglass.launcher.data.apps.Profiles
import com.liquidglass.launcher.data.apps.PinnedItem
import com.liquidglass.launcher.data.backup.LocalBackups
import com.liquidglass.launcher.data.notifications.NotificationHub
import com.liquidglass.launcher.lock.LockScreenController
import com.liquidglass.launcher.data.settings.LauncherPreferencesDataStore
import com.liquidglass.launcher.data.widgets.LauncherWidgetHostManager
import com.liquidglass.launcher.ui.theme.WallpaperRepository
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import com.liquidglass.tini.TiniServer
import java.io.File
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

class LauncherApplication : Application() {

    lateinit var container: AppContainer
        private set

    val isContainerReady: Boolean get() = ::container.isInitialized

    override fun onCreate() {
        super.onCreate()
        languages = resources.configuration.locales.toLanguageTags()
        container = AppContainer(this)
        container.start()
    }

    private var languages: String? = null

    /** Apps are named in the phone's language, and the launcher often outlives a change of it. */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val now = newConfig.locales.toLanguageTags()
        if (languages == now) return
        languages = now
        if (::container.isInitialized) container.appScope.launch { container.appRepository.refreshAll() }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (!::container.isInitialized) return
        container.iconCache.trimMemory(level)
        // The model holds over a gigabyte. It stays loaded when the launcher merely goes to the
        // background (opening an app does that); it is given back only when Android is about to kill
        // apps for memory, and Tini loads it again on the next question.
        @Suppress("DEPRECATION")
        if (level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL || level >= ComponentCallbacks2.TRIM_MEMORY_COMPLETE) {
            container.tiniServer.onMemoryShort()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onLowMemory() {
        @Suppress("DEPRECATION")
        super.onLowMemory()
        if (::container.isInitialized) container.iconCache.trimMemory(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)
    }
}

/** Manual dependency graph; one instance per process, owned by [LauncherApplication]. */
class AppContainer(val application: Application) {

    private val handler = CoroutineExceptionHandler { _, error ->
        Log.e(TAG, "Uncaught launcher coroutine error", error)
    }

    /** Process-lifetime scope for repositories; failures in one child never cancel the others. */
    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default + handler)

    /** Asked before anything that could crash is set up. */
    val crashGuard = CrashGuard(File(application.filesDir, "cokme"), hiddenCrash = { CrashGuard.hiddenCrash(application) }).apply {
        begin()
        install()
    }

    val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
        coerceInputValues = true
    }

    val preferences = LauncherPreferencesDataStore(application, json)
    val iconPackManager = IconPackManager(application)
    val localBackups = LocalBackups(File(application.filesDir, "ana-ekranlar"))
    val ownPictures = OwnPictures(File(application.filesDir, "ikonlar"))
    val photos = Photos(File(application.filesDir, "fotograflar"))
    val profiles = Profiles(application)
    val appShortcuts = AppShortcuts(application, profiles)
    val iconCache = IconCache(application, iconPackManager, appShortcuts, ownPictures, profiles)
    val appRepository = AppRepository(application, appScope, profiles)
    /** Agreed to in PinItemActivity; the home screen places them and takes them off this list. */
    val pinned = MutableStateFlow<List<PinnedItem>>(emptyList())
    val wallpaperRepository = WallpaperRepository(application, appScope)
    val widgetHostManager = LauncherWidgetHostManager(application)
    val notificationHub = NotificationHub(application.packageName)
    val lockScreenController = LockScreenController(application)
    /** Tini's model file and the llama.cpp server that runs it on the phone. */
    val tiniModel = TiniModelStore(application, appScope)
    val tiniServer = File(application.applicationInfo.nativeLibraryDir.orEmpty()).let { libs ->
        TiniServer(
            libDir = libs,
            // Named like a library so that Android installs it where programs may run.
            binary = File(libs, "libllama-server.so"),
            logFile = File(application.cacheDir, "tini-server.log"),
            keepLoaded = { keepTiniLoaded },
            unsupported = "Tini'nin motoru bu telefonun işlemcisine uygun değil (yalnızca 64 bit ARM destekleniyor).",
        )
    }
    val phoneControls = PhoneControls(application, engine = { webEngine })
    val dailyWallpaper = DailyWallpaper(application)
    val screenTime = ScreenTime(application)

    /** Where Tini searches the web, as in the settings. */
    @Volatile private var webEngine = WebEngine.PHONE

    /** Mirror of the "keep Tini loaded" setting, written by the home screen when settings change. */
    @Volatile var keepTiniLoaded: Boolean = true
    val updateManager = UpdateManager(application, appScope, json)

    private val appContext = application.applicationContext

    private val packageReceiver = PackageChangeReceiver { event ->
        // The pack first: icons drawn again before that would still come from its old version.
        appScope.launch {
            iconPackManager.onPackageChanged(event.packageName)
            iconCache.invalidatePackage(event.packageName)
        }
        appRepository.onPackageEvent(event)
    }

    private var started = false

    fun start() {
        if (started) return
        started = true
        crashGuard.watch(appScope)
        PackageChangeReceiver.register(appContext, packageReceiver)
        profiles.watch { packageName ->
            if (packageName != null) iconCache.invalidatePackage(packageName)
            appRepository.onProfilesChanged()
        }
        val newDay = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                iconCache.refreshDay()
                // Alarms stay at the moment they were set for when the clock or the time zone changes.
                appScope.launch {
                    val settings = preferences.settings.first()
                    TodoReminder.schedule(appContext, settings.remindTodos)
                    LessonReminder.schedule(appContext, LessonReminder.timetables(preferences.layout.first()), settings.lessonReminders)
                }
                appScope.launch { dailyWallpaper.refresh() }
            }
        }
        appContext.registerSystemReceiver(
            newDay,
            IntentFilter(Intent.ACTION_DATE_CHANGED).apply {
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
            },
        )
        tiniModel.start()
        appScope.launch {
            preferences.settings.map { it.appNames to it.appCategories }.distinctUntilChanged().collect { (names, categories) -> appRepository.setOwn(names, categories) }
        }
        appScope.launch {
            appRepository.recall()
            appRepository.refreshAll()
        }
        wallpaperRepository.start()
        appScope.launch {
            preferences.settings
                .map { Triple(it.backdropSource, it.blurIntensity, it.iconPackPackage) }
                .distinctUntilChanged()
                .collect { (source, blur, iconPack) ->
                    wallpaperRepository.setSource(source)
                    wallpaperRepository.setFallbackBlur(blur)
                    iconCache.setIconPack(iconPack)
                }
        }
        appScope.launch {
            preferences.settings
                .map { it.iconShape }
                .distinctUntilChanged()
                .collect(iconCache::setIconShape)
        }
        appScope.launch { preferences.settings.map { it.appIcons }.distinctUntilChanged().collect(iconCache::setOwnIcons) }
        appScope.launch { preferences.settings.map { it.webEngine }.distinctUntilChanged().collect { webEngine = it } }
        appScope.launch { preferences.settings.map { it.dailyWallpaper }.distinctUntilChanged().collect(dailyWallpaper::setOn) }
        appScope.launch { preferences.settings.map { it.iconLook }.distinctUntilChanged().collect(iconCache::setIconLook) }
        appScope.launch {
            wallpaperRepository.state.map { it.palette }.distinctUntilChanged().collect { iconCache.setWallpaper(it.dominant.toArgb(), it.isLight) }
        }
        appScope.launch {
            preferences.settings
                .map { it.remindTodos }
                .distinctUntilChanged()
                // Also what sets it again after a restart: that starts the launcher.
                .collect { on -> TodoReminder.schedule(appContext, on) }
        }
        appScope.launch {
            combine(preferences.settings.map { it.lessonReminders }, preferences.layout.map(LessonReminder::timetables)) { which, texts -> which to texts }
                .distinctUntilChanged()
                .collect { (which, texts) -> LessonReminder.schedule(appContext, texts, which) }
        }
        appScope.launch {
            preferences.settings
                .map { it.lockScreenEnabled }
                .distinctUntilChanged()
                .collect { enabled -> lockScreenController.setEnabled(enabled) }
        }
        appScope.launch {
            preferences.settings
                .map { it.autoUpdate }
                .distinctUntilChanged()
                .collectLatest { auto ->
                    if (!auto) return@collectLatest
                    // Wait out startup, then look every few hours; the manager skips checks that are not due.
                    delay(STARTUP_DELAY_MS)
                    while (true) {
                        updateManager.checkIfDue(autoDownload = true)
                        delay(RECHECK_MS)
                    }
                }
        }
    }

    private companion object {
        const val TAG = "LauncherApp"
        const val STARTUP_DELAY_MS = 20_000L
        const val RECHECK_MS = 3L * 60 * 60 * 1000
    }
}
