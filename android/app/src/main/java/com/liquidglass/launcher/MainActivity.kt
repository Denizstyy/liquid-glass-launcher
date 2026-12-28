package com.liquidglass.launcher

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.CompositionLocalProvider
import com.liquidglass.launcher.data.LocalCarefulStart
import android.provider.ContactsContract
import com.liquidglass.launcher.data.search.WebSearch
import androidx.core.os.BundleCompat
import android.content.pm.LauncherApps
import android.annotation.SuppressLint
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.filter
import com.liquidglass.launcher.ui.applyOrientation
import android.content.res.Configuration
import android.Manifest
import com.liquidglass.launcher.data.notifications.LauncherNotificationListener
import com.liquidglass.launcher.lock.ScreenLockService
import androidx.core.net.toUri
import android.app.ActivityOptions
import android.app.KeyguardManager
import android.app.WallpaperManager
import android.appwidget.AppWidgetManager
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.IBinder
import android.provider.Settings
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import com.liquidglass.launcher.model.AppInfo
import com.liquidglass.launcher.ui.screens.home.HomeScreen
import com.liquidglass.launcher.ui.screens.home.HomeViewModel
import com.liquidglass.launcher.ui.screens.home.LauncherEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    private val container: AppContainer by lazy { (application as LauncherApplication).container }

    private val viewModel: HomeViewModel by viewModels { HomeViewModel.factory(container) }

    /** Widget being bound/configured; survives process death via the saved instance state. */
    private var pendingWidget: PendingWidget? = null

    private var cellWidthPx = 0f
    private var cellHeightPx = 0f
    private var autoRotate = false
    private var lastSystemBarsLight: Boolean? = null

    private class WallpaperOffset(val token: IBinder, val fraction: Float, val step: Float)
    private val wallpaperOffsets = Channel<WallpaperOffset>(Channel.CONFLATED)

    private val bindWidgetLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val pending = pendingWidget ?: return@registerForActivityResult
        if (result.resultCode == RESULT_OK) {
            continueWidgetSetup(pending)
        } else {
            abandonWidget(pending, "Widget izni verilmedi")
        }
    }

    private val storagePermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        viewModel.markWallpaperPermissionAsked()
        if (granted) {
            container.wallpaperRepository.refresh()
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            openAllFilesAccessSettings()
        } else {
            toast("Duvar kağıdı erişimi reddedildi; cam yarı saydam modda kalacak")
        }
    }

    private val postNotificationsLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        container.lockScreenController.refreshPermissions()
        continueLockScreenSetup()
    }

    private val reminderLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { yes -> viewModel.onMayNotify(yes) }

    private val ownerLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        viewModel.ownerConfirmed(result.resultCode == RESULT_OK)
    }

    private val saveBackupLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) viewModel.writeBackup(uri)
    }

    private val pickIconLauncher = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.useIconPicture(uri)
    }

    private val pickPersonLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = result.data?.data
        if (result.resultCode == RESULT_OK && uri != null) viewModel.usePerson(uri)
    }

    private val pickBackupLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.readBackup(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        requestHighestRefreshRate()
        pendingWidget = savedInstanceState?.let(PendingWidget::fromBundle)?.also { container.widgetHostManager.hold(it.appWidgetId) }

        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                // A launcher never finishes on back: close the top-most layer instead.
                override fun handleOnBackPressed() = viewModel.onBack()
            },
        )

        lifecycleScope.launch { moveWallpaper() }
        lifecycleScope.launch {
            viewModel.uiState.filter { it.isReady }.map { it.settings.autoRotate }.distinctUntilChanged().collect {
                autoRotate = it
                applyOrientation(it)
            }
        }

        setContent {
            val careful by container.crashGuard.careful.collectAsStateWithLifecycle()
            CompositionLocalProvider(LocalCarefulStart provides careful) {
                HomeScreen(
                    viewModel = viewModel,
                    iconCache = container.iconCache,
                    widgetHost = container.widgetHostManager,
                    onExternalEvent = ::handleEvent,
                    onWallpaperScroll = ::updateWallpaperOffset,
                    onSystemBarsLight = ::applySystemBars,
                    onGridCellSize = { w, h ->
                        cellWidthPx = w
                        cellHeightPx = h
                    },
                )
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // A foldable becomes a tablet and back.
        applyOrientation(autoRotate)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        pendingWidget?.writeTo(outState)
    }

    override fun onStart() {
        super.onStart()
        container.widgetHostManager.startListening()
    }

    override fun onResume() {
        super.onResume()
        container.wallpaperRepository.refreshIfUnreadable()
        container.iconCache.refreshDay()
        // Foreground is where Android allows (re)starting the lock screen service.
        container.lockScreenController.refreshPermissions()
        container.updateManager.onReturnToLauncher()
        container.lockScreenController.ensureRunning()
    }

    override fun onStop() {
        super.onStop()
        container.widgetHostManager.stopListening()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val isHome = intent.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_HOME)
        if (isHome) {
            val broughtToFront = intent.flags and Intent.FLAG_ACTIVITY_BROUGHT_TO_FRONT != 0
            viewModel.onHomePressed(alreadyOnHome = hasWindowFocus() && !broughtToFront)
        }
    }

    // ---------------------------------------------------------------- events

    /** Android has no public call for this; launchers have used this one since Android 4.2. */
    @SuppressLint("WrongConstant", "PrivateApi")
    private fun showNotifications() {
        try {
            val statusBar = getSystemService("statusbar") ?: throw NoSuchMethodException("statusbar")
            Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel").invoke(statusBar)
        } catch (e: ReflectiveOperationException) {
            Log.w(TAG, "Notifications could not be opened", e)
            toast("Bu telefon bildirimleri buradan açtırmıyor")
        }
    }

    private fun handleEvent(event: LauncherEvent) {
        when (event) {
            is LauncherEvent.LaunchApp -> launchApp(event.app, event.sourceBounds)
            is LauncherEvent.LaunchPinned -> {
                val bounds = event.sourceBounds?.takeIf { it.width > 0f && it.height > 0f }
                if (!container.appShortcuts.startPinned(event.item.packageName, event.item.shortcutId, bounds?.let(::androidRect), bounds?.let(::growFrom))) {
                    toast("“${event.item.label}” artık açılamıyor; uygulaması onu kaldırmış olabilir")
                }
            }
            is LauncherEvent.AskOwner -> askOwner(event.why)
            is LauncherEvent.LaunchShortcut -> if (!container.appShortcuts.start(event.shortcut)) toast("Kısayol açılamadı")
            is LauncherEvent.Uninstall -> safeStart(
                Intent(Intent.ACTION_DELETE, Uri.fromParts("package", event.app.packageName, null))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .apply { if (event.app.user != 0L) putExtra(Intent.EXTRA_USER, container.profiles.handleOf(event.app)) },
                "Kaldırma ekranı açılamadı",
            )
            is LauncherEvent.OpenAppDetails -> if (event.app.user != 0L) {
                if (!container.profiles.showDetails(event.app)) toast("Uygulama bilgisi açılamadı")
            } else {
                safeStart(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", event.app.packageName, null)),
                    "Uygulama bilgisi açılamadı",
                )
            }
            is LauncherEvent.StartWidgetBinding -> startWidgetBinding(event.provider, event.page, event.itemId, event.request)
            is LauncherEvent.ConfigureWidget ->
                if (!container.widgetHostManager.startConfigure(this, event.appWidgetId, REQUEST_CONFIGURE_AGAIN)) toast("Widget'ın ayarı açılamadı")
            is LauncherEvent.WebSearch -> webSearch(event.query)
            is LauncherEvent.OpenUrl -> safeStart(Intent(Intent.ACTION_VIEW, event.url.toUri()), "Tarayıcı bulunamadı")
            is LauncherEvent.StoreSearch -> storeSearch(event.query)
            is LauncherEvent.SaveBackupAs -> chooseFile { saveBackupLauncher.launch(event.fileName) }
            // Storage apps disagree on the type of a .json file, so every file is offered; the reader checks.
            LauncherEvent.PickBackup -> chooseFile { pickBackupLauncher.launch(arrayOf("*/*")) }
            LauncherEvent.PickPerson -> try {
                pickPersonLauncher.launch(Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI))
            } catch (e: ActivityNotFoundException) {
                toast("Kişiler uygulaması bulunamadı")
            }
            LauncherEvent.PickIconPicture -> chooseFile { pickIconLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
            is LauncherEvent.CopyText -> copyText(event.text)
            is LauncherEvent.Message -> toast(event.text)
            is LauncherEvent.StartIntent -> safeStart(event.intent, event.failure)
            LauncherEvent.ShowNotifications -> showNotifications()
            LauncherEvent.OpenDefaultLauncherSettings -> openDefaultLauncherSettings()
            LauncherEvent.OpenWallpaperPicker -> safeStart(
                Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), "Duvar kağıdı seç"),
                "Duvar kağıdı seçici bulunamadı",
            )
            LauncherEvent.RequestWallpaperAccess -> requestWallpaperAccess()
            LauncherEvent.LockScreenSetup -> startLockScreenSetup()
            LauncherEvent.OpenOverlayPermission -> openOverlayPermission()
            LauncherEvent.OpenBackgroundStartPermission -> openBackgroundStartPermission()
            LauncherEvent.OpenBatteryOptimization -> openBatteryOptimization()
            LauncherEvent.OpenNotificationAccess -> openNotificationAccess()
            LauncherEvent.OpenScreenLockAccess -> safeStart(ScreenLockService.settingsIntent(this), "Erişilebilirlik ayarları açılamadı")
            LauncherEvent.PreviewLockScreen -> container.lockScreenController.showLockScreen(preview = true)
            LauncherEvent.AskToNotify -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) reminderLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) else viewModel.onMayNotify(true)
            // Handled inside the composition.
            is LauncherEvent.ScrollToPage, LauncherEvent.HideKeyboard -> Unit
        }
    }

    private fun androidRect(r: androidx.compose.ui.geometry.Rect) =
        android.graphics.Rect(r.left.toInt(), r.top.toInt(), r.right.toInt(), r.bottom.toInt())

    /** What opens grows out of its icon. */
    private fun growFrom(r: androidx.compose.ui.geometry.Rect): Bundle? =
        ActivityOptions.makeScaleUpAnimation(window.decorView, r.left.toInt(), r.top.toInt(), r.width.toInt(), r.height.toInt()).toBundle()

    private fun launchApp(app: AppInfo, bounds: androidx.compose.ui.geometry.Rect?) {
        if (app.user != 0L) {
            val from = bounds?.takeIf { it.width > 0f && it.height > 0f }
            if (!container.profiles.start(app, from?.let(::androidRect), from?.let(::growFrom))) {
                toast("${app.label} açılamadı")
                container.appRepository.onProfilesChanged()
            }
            return
        }
        val intent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setComponent(app.componentName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        val options = bounds?.takeIf { it.width > 0f && it.height > 0f }?.let { rect ->
            intent.sourceBounds = androidRect(rect)
            growFrom(rect)
        }
        try {
            startActivity(intent, options)
        } catch (e: ActivityNotFoundException) {
            toast("${app.label} açılamadı")
            lifecycleScope.launch { container.appRepository.refreshAll() }
        } catch (e: SecurityException) {
            toast("${app.label} başlatma izni yok")
        }
    }

    /** The phone's own question for fingerprint, PIN or pattern; without a screen lock there is nothing to ask. */
    @Suppress("DEPRECATION") // Its successor needs one path more for each of three Android versions.
    private fun askOwner(why: String) {
        val question = getSystemService(KeyguardManager::class.java)?.createConfirmDeviceCredentialIntent(why, "Devam etmek için ekran kilidini aç")
        if (question == null) return viewModel.ownerConfirmed(true)
        try {
            ownerLauncher.launch(question)
        } catch (e: ActivityNotFoundException) {
            viewModel.ownerConfirmed(false)
            toast("Ekran kilidi sorulamadı")
        }
    }

    private fun copyText(text: String) {
        val clipboard = getSystemService(ClipboardManager::class.java) ?: return
        clipboard.setPrimaryClip(ClipData.newPlainText("Liquid Glass", text))
        // Newer versions show what was copied themselves.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) toast("Kopyalandı: $text")
    }

    private fun webSearch(query: String) {
        val ways = WebSearch.intents(viewModel.uiState.value.settings.webEngine, query)
        if (ways.dropLast(1).none(::tryStart)) safeStart(ways.last(), "Tarayıcı bulunamadı")
    }

    private fun storeSearch(query: String) {
        val market = Intent(Intent.ACTION_VIEW, ("market://search?q=" + Uri.encode(query) + "&c=apps").toUri())
        if (tryStart(market)) return
        safeStart(
            Intent(Intent.ACTION_VIEW, ("https://play.google.com/store/search?c=apps&q=" + Uri.encode(query)).toUri()),
            "Uygulama mağazası bulunamadı",
        )
    }

    private fun openDefaultLauncherSettings() {
        if (tryStart(Intent(Settings.ACTION_HOME_SETTINGS))) return
        if (tryStart(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))) return
        safeStart(Intent(Settings.ACTION_SETTINGS), "Ayarlar açılamadı")
    }

    // ----------------------------------------------------------- lock screen

    private fun startLockScreenSetup() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            // Only for the service's silent notification; denial does not block the lock screen.
            postNotificationsLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            continueLockScreenSetup()
        }
    }

    private fun continueLockScreenSetup() {
        container.lockScreenController.ensureRunning()
        if (!Settings.canDrawOverlays(this)) {
            toast("Kilit ekranı için \"Diğer uygulamaların üzerinde göster\" iznini aç")
            openOverlayPermission()
        }
    }

    private fun openOverlayPermission() {
        val specific = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, "package:$packageName".toUri())
        if (tryStart(specific)) return
        safeStart(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION), "İzin ekranı açılamadı")
    }

    /**
     * OEM builds (MIUI/HyperOS, ColorOS, Funtouch…) add their own switches for starting
     * activities from the background and for showing them on the lock screen. Open the
     * vendor's permission editor when it exists, otherwise the app's system info page.
     */
    private fun openBackgroundStartPermission() {
        val maker = Build.MANUFACTURER.lowercase()
        val vendorIntents = buildList {
            if (maker.contains("xiaomi") || maker.contains("redmi") || maker.contains("poco")) {
                add(
                    Intent("miui.intent.action.APP_PERM_EDITOR")
                        .setClassName("com.miui.securitycenter", "com.miui.permcenter.permissions.PermissionsEditorActivity")
                        .putExtra("extra_pkgname", packageName),
                )
                add(Intent("miui.intent.action.APP_PERM_EDITOR").putExtra("extra_pkgname", packageName))
            }
            if (maker.contains("oppo") || maker.contains("realme") || maker.contains("oneplus")) {
                add(Intent().setClassName("com.coloros.safecenter", "com.coloros.safecenter.permission.PermissionManagerActivity"))
            }
            if (maker.contains("vivo")) {
                add(
                    Intent().setClassName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.SoftPermissionDetailActivity")
                        .putExtra("packagename", packageName),
                )
            }
        }
        for (intent in vendorIntents) {
            if (tryStart(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))) return
        }
        safeStart(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri()),
            "Uygulama ayarları açılamadı",
        )
    }

    @android.annotation.SuppressLint("BatteryLife")
    private fun openBatteryOptimization() {
        val power = getSystemService(android.os.PowerManager::class.java)
        if (power?.isIgnoringBatteryOptimizations(packageName) != true) {
            val request = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, "package:$packageName".toUri())
            if (tryStart(request)) return
        }
        safeStart(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS), "Pil ayarları açılamadı")
    }

    private fun openNotificationAccess() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val detail = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .putExtra(
                    Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                    ComponentName(this, LauncherNotificationListener::class.java).flattenToString(),
                )
            if (tryStart(detail)) return
        }
        safeStart(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS), "Bildirim erişimi ayarı açılamadı")
    }

    // ------------------------------------------------------------- wallpaper

    private fun requestWallpaperAccess() {
        when {
            Build.VERSION.SDK_INT <= Build.VERSION_CODES.S_V2 &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED -> {
                storagePermissionLauncher.launch(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager() -> {
                viewModel.markWallpaperPermissionAsked()
                openAllFilesAccessSettings()
            }
            else -> {
                viewModel.markWallpaperPermissionAsked()
                container.wallpaperRepository.refresh()
                if (!container.wallpaperRepository.state.value.systemWallpaperReadable) {
                    toast("Sistem duvar kağıdı okunamıyor; Liquid Aurora arka planını dene")
                }
            }
        }
    }

    private fun openAllFilesAccessSettings() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val specific = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.fromParts("package", packageName, null))
        if (tryStart(specific)) return
        safeStart(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION), "Erişim ayarı açılamadı")
    }

    private fun updateWallpaperOffset(fraction: Float, pageCount: Int) {
        val token = window.decorView.windowToken ?: return
        val step = if (pageCount > 1) 1f / (pageCount - 1) else 0f
        wallpaperOffsets.trySend(WallpaperOffset(token, fraction.coerceIn(0f, 1f), step))
    }

    /** Each move is a call into the system, so a page swipe makes them off the main thread, newest first. */
    private suspend fun moveWallpaper() = withContext(Dispatchers.Default) {
        val wm = WallpaperManager.getInstance(this@MainActivity)
        for (offset in wallpaperOffsets) {
            try {
                wm.setWallpaperOffsetSteps(offset.step, 0f)
                wm.setWallpaperOffsets(offset.token, offset.fraction, 0.5f)
            } catch (e: RuntimeException) {
                Log.w(TAG, "setWallpaperOffsets failed", e)
            }
        }
    }

    private fun applySystemBars(light: Boolean) {
        if (lastSystemBarsLight == light) return
        lastSystemBarsLight = light
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.isAppearanceLightStatusBars = light
        controller.isAppearanceLightNavigationBars = light
    }

    @Suppress("DEPRECATION")
    private fun requestHighestRefreshRate() {
        try {
            val display = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) display else windowManager.defaultDisplay
            display ?: return
            val current = display.mode
            val best = display.supportedModes
                .filter { it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight }
                .maxByOrNull { it.refreshRate }
                ?: return
            if (best.modeId != current.modeId || window.attributes.preferredDisplayModeId != best.modeId) {
                window.attributes = window.attributes.apply { preferredDisplayModeId = best.modeId }
            }
        } catch (e: RuntimeException) {
            Log.w(TAG, "refresh rate request failed", e)
        }
    }

    // ---------------------------------------------------------------- widgets

    private fun startWidgetBinding(provider: ComponentName, page: Int, itemId: String?, request: LauncherApps.PinItemRequest?) {
        val host = container.widgetHostManager
        val id = try {
            host.allocateId()
        } catch (e: RuntimeException) {
            viewModel.onAndroidWidgetFailed("Widget için yer ayrılamadı")
            return
        }
        val pending = PendingWidget(id, provider, page, itemId, request)
        pendingWidget = pending
        if (host.bindIfAllowed(id, provider)) {
            continueWidgetSetup(pending)
        } else {
            try {
                bindWidgetLauncher.launch(host.bindIntent(id, provider))
            } catch (e: ActivityNotFoundException) {
                abandonWidget(pending, "Widget bağlama ekranı bulunamadı")
            }
        }
    }

    private fun continueWidgetSetup(pending: PendingWidget) {
        val host = container.widgetHostManager
        val info = host.providerInfo(pending.appWidgetId)
        if (info == null) {
            abandonWidget(pending, "Widget sağlayıcısı kullanılamıyor")
            return
        }
        if (host.needsConfiguration(info)) {
            if (!host.startConfigure(this, pending.appWidgetId, REQUEST_CONFIGURE)) {
                abandonWidget(pending, "Widget yapılandırması açılamadı")
            }
        } else {
            completeWidget(pending)
        }
    }

    @Deprecated("AppWidgetHost configuration still reports through onActivityResult")
    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_CONFIGURE) return
        val pending = pendingWidget ?: return
        val returnedId = data?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pending.appWidgetId) ?: pending.appWidgetId
        if (resultCode == RESULT_OK && returnedId == pending.appWidgetId) {
            completeWidget(pending)
        } else {
            abandonWidget(pending, null)
        }
    }

    private fun completeWidget(pending: PendingWidget) {
        pendingWidget = null
        val host = container.widgetHostManager
        val info = host.providerInfo(pending.appWidgetId)
        val grid = viewModel.uiState.value.grid
        val metrics = resources.displayMetrics
        val cellW = cellWidthPx.takeIf { it > 0f } ?: (metrics.widthPixels / grid.columns.toFloat())
        val cellH = cellHeightPx.takeIf { it > 0f } ?: (metrics.heightPixels * 0.7f / grid.rows)
        val (spanX, spanY) = if (info != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && info.targetCellWidth > 0 && info.targetCellHeight > 0) {
                info.targetCellWidth.coerceAtMost(grid.columns) to info.targetCellHeight.coerceAtMost(grid.rows)
            } else {
                host.spanFor(info.minWidth, info.minHeight, cellW, cellH, grid.columns, grid.rows)
            }
        } else {
            2 to 2
        }
        pending.request?.let { tellPinned(it, pending.appWidgetId) }
        viewModel.onAndroidWidgetReady(pending.appWidgetId, pending.provider, spanX, spanY, pending.page, pending.itemId)
    }

    /** The app that offered the widget may wait for this, for example to say that it worked. */
    private fun tellPinned(request: LauncherApps.PinItemRequest, appWidgetId: Int) {
        try {
            if (request.isValid) request.accept(Bundle().apply { putInt(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId) })
        } catch (e: RuntimeException) {
            Log.w(TAG, "The app could not be told of its widget", e)
        }
    }

    private fun abandonWidget(pending: PendingWidget, message: String?) {
        pendingWidget = null
        container.widgetHostManager.deleteId(pending.appWidgetId)
        if (message != null) viewModel.onAndroidWidgetFailed(message)
    }

    // ---------------------------------------------------------------- helpers

    private fun tryStart(intent: Intent): Boolean = try {
        startActivity(intent)
        true
    } catch (e: ActivityNotFoundException) {
        false
    } catch (e: SecurityException) {
        false
    }

    private fun chooseFile(open: () -> Unit) = try {
        open()
    } catch (e: ActivityNotFoundException) {
        toast("Dosya seçici bulunamadı")
    }

    private fun safeStart(intent: Intent, failure: String) {
        if (!tryStart(intent)) toast(failure)
    }

    private fun toast(text: String) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
    }

    private data class PendingWidget(val appWidgetId: Int, val provider: ComponentName, val page: Int, val itemId: String?, val request: LauncherApps.PinItemRequest? = null) {
        fun writeTo(bundle: Bundle) {
            bundle.putInt(KEY_ID, appWidgetId)
            bundle.putString(KEY_PROVIDER, provider.flattenToString())
            bundle.putInt(KEY_PAGE, page)
            bundle.putString(KEY_ITEM, itemId)
            bundle.putParcelable(KEY_REQUEST, request)
        }

        companion object {
            private const val KEY_ID = "pending_widget_id"
            private const val KEY_PROVIDER = "pending_widget_provider"
            private const val KEY_PAGE = "pending_widget_page"
            private const val KEY_ITEM = "pending_widget_item"
            private const val KEY_REQUEST = "pending_widget_request"

            fun fromBundle(bundle: Bundle): PendingWidget? {
                val id = bundle.getInt(KEY_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
                if (id == AppWidgetManager.INVALID_APPWIDGET_ID) return null
                val provider = bundle.getString(KEY_PROVIDER)?.let(ComponentName::unflattenFromString) ?: return null
                return PendingWidget(id, provider, bundle.getInt(KEY_PAGE, 0), bundle.getString(KEY_ITEM), BundleCompat.getParcelable(bundle, KEY_REQUEST, LauncherApps.PinItemRequest::class.java))
            }
        }
    }

    private companion object {
        const val TAG = "MainActivity"
        const val REQUEST_CONFIGURE = 0x51
        /** Its answer changes nothing: the widget is in place already. */
        const val REQUEST_CONFIGURE_AGAIN = 0x52
    }
}
