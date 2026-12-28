package com.liquidglass.launcher.ui.screens.settings

import com.liquidglass.launcher.model.WebEngine
import com.liquidglass.launcher.model.FocusMode
import com.liquidglass.launcher.model.DoubleTapAction
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.filterNotNull
import com.liquidglass.launcher.ui.components.glassTapTarget
import com.liquidglass.launcher.data.search.SettingsSection
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.background
import androidx.compose.foundation.ScrollState
import com.liquidglass.launcher.model.SwipeDownAction
import com.liquidglass.launcher.ui.components.sheetWidth
import androidx.compose.foundation.layout.wrapContentWidth
import android.os.Build
import com.liquidglass.launcher.lock.LockLaunchResult
import com.liquidglass.launcher.lock.LockScreenPermissions
import com.liquidglass.launcher.lock.LockScreenStatus
import com.liquidglass.launcher.lock.ScreenLockService
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.liquidglass.launcher.BuildConfig
import com.liquidglass.launcher.data.apps.IconPackInfo
import com.liquidglass.launcher.model.BackdropSource
import com.liquidglass.launcher.model.BadgeStyle
import com.liquidglass.launcher.model.DockStyle
import com.liquidglass.launcher.model.PlainGlass
import com.liquidglass.launcher.model.GlassThemeMode
import com.liquidglass.launcher.model.GridPreset
import com.liquidglass.launcher.model.IconLook
import com.liquidglass.launcher.model.IconShape
import com.liquidglass.launcher.model.LabelColor
import com.liquidglass.launcher.model.LauncherSettings
import com.liquidglass.launcher.model.LockNotificationPrivacy
import com.liquidglass.launcher.model.MotionLevel
import com.liquidglass.launcher.model.PageTransition
import com.liquidglass.launcher.model.AccentColor
import com.liquidglass.launcher.ui.components.GlassActionRow
import com.liquidglass.launcher.ui.components.GlassPillButton
import com.liquidglass.launcher.ui.components.GlassSection
import com.liquidglass.launcher.ui.components.GlassSegmentedControl
import com.liquidglass.launcher.ui.components.GlassSliderRow
import com.liquidglass.launcher.ui.components.GlassSwitchRow
import com.liquidglass.launcher.ui.components.Glyph
import com.liquidglass.launcher.ui.glass.GlassRenderMode
import com.liquidglass.launcher.ui.glass.GlassSurface
import com.liquidglass.launcher.ui.glass.LocalGlassBackdrop
import com.liquidglass.launcher.ui.glass.resolveGlassMode
import com.liquidglass.launcher.ui.theme.LocalGlassStyle
import com.liquidglass.launcher.ui.theme.WallpaperState
import com.liquidglass.tini.ModelState
import com.liquidglass.tini.TiniModelInfo
import kotlin.math.roundToInt

/** Full-height glass settings sheet. Every control applies live through [onUpdate]. */
@Composable
fun LauncherSettingsScreen(
    settings: LauncherSettings,
    iconPacks: List<IconPackInfo>,
    wallpaper: WallpaperState,
    onUpdate: ((LauncherSettings) -> LauncherSettings) -> Unit,
    onClose: () -> Unit,
    onSetDefaultLauncher: () -> Unit,
    onChangeWallpaper: () -> Unit,
    onRequestWallpaperAccess: () -> Unit,
    onAddWidget: () -> Unit,
    onHiddenApps: () -> Unit = {},
    onLockedApps: () -> Unit = {},
    onFocusApps: () -> Unit = {},
    onLockPrivateApps: () -> Unit = {},
    onWallpapers: () -> Unit = {},
    onTips: () -> Unit = {},
    onNews: () -> Unit = {},
    hasCrashReport: Boolean = false,
    onSendCrashReport: () -> Unit = {},
    onDeleteCrashReport: () -> Unit = {},
    onResetLayout: () -> Unit,
    onResetSettings: () -> Unit,
    lockPermissions: LockScreenPermissions,
    onLockScreenEnabled: (Boolean) -> Unit,
    onDoubleTap: (DoubleTapAction) -> Unit,
    onScreenLockAccess: () -> Unit,
    onOpenOverlayPermission: () -> Unit,
    onOpenNotificationAccess: () -> Unit,
    onPreviewLockScreen: () -> Unit,
    lockStatus: LockScreenStatus = LockScreenStatus(),
    onOpenBackgroundStart: () -> Unit = {},
    onOpenBatteryOptimization: () -> Unit = {},
    assistantModel: ModelState = ModelState.Missing,
    onOpenAssistant: () -> Unit = {},
    onAssistantModel: () -> Unit = {},
    onDeleteAssistantModel: () -> Unit = {},
    onSaveBackup: () -> Unit = {},
    onPickBackup: () -> Unit = {},
    onLocalBackups: () -> Unit = {},
    update: com.liquidglass.launcher.update.UpdateState = com.liquidglass.launcher.update.UpdateState.Idle,
    updateActions: UpdateActions? = null,
    scroll: ScrollState = rememberScrollState(),
    /** Where to start a visit that has not been scrolled yet. */
    startAt: SettingsSection? = null,
) {
    val tops = remember { mutableStateMapOf<SettingsSection, Int>() }
    fun place(section: SettingsSection) = Modifier.onPlaced { tops[section] = it.positionInParent().y.roundToInt() }
    val scope = rememberCoroutineScope()
    val gap = with(LocalDensity.current) { 10.dp.roundToPx() }
    suspend fun goTo(section: SettingsSection) {
        val top = snapshotFlow { tops[section] }.filterNotNull().first()
        scroll.animateScrollTo((top - gap).coerceAtLeast(0))
    }
    LaunchedEffect(scroll) { if (startAt != null && scroll.value == 0) goTo(startAt) }
    val style = LocalGlassStyle.current
    val mode = resolveGlassMode(LocalGlassBackdrop.current)
    GlassSurface(
        modifier = Modifier
            .fillMaxSize()
            .wrapContentWidth()
            .sheetWidth()
            .statusBarsPadding()
            .padding(top = 12.dp),
        shape = RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp),
        borderHighlightWidth = 1.2.dp,
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 22.dp, end = 14.dp, top = 16.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Ayarlar", style = MaterialTheme.typography.headlineMedium, color = style.content, modifier = Modifier.weight(1f))
                GlassPillButton(onClick = onClose, text = "Bitti", accent = true)
            }
            val shown by remember(scroll) {
                derivedStateOf {
                    // At the very end the last one counts, though it cannot reach the top.
                    val end = scroll.value > 0 && scroll.value == scroll.maxValue
                    SettingsSection.entries.lastOrNull { s -> tops[s]?.let { end || it <= scroll.value + 3 * gap } == true } ?: SettingsSection.GLASS
                }
            }
            SectionBar(SettingsSection.entries.filter { it != SettingsSection.UPDATES || updateActions != null }, shown) { scope.launch { goTo(it) } }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    // Ends the list above the keyboard, so the text field being typed in scrolls into view.
                    .imePadding()
                    .verticalScroll(scroll)
                    .padding(horizontal = 14.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                Spacer(Modifier.height(2.dp))
                GlassSection(title = SettingsSection.GLASS.title, modifier = place(SettingsSection.GLASS)) {
                    GlassSliderRow("Bulanıklık", settings.blurIntensity, { v -> onUpdate { it.copy(blurIntensity = v) } })
                    GlassSliderRow("Kırılma şiddeti", settings.refractionStrength, { v -> onUpdate { it.copy(refractionStrength = v) } })
                    GlassSliderRow("Cam yoğunluğu", settings.glassAlpha, { v -> onUpdate { it.copy(glassAlpha = v) } })
                    GlassSliderRow("Kenar parlaklığı", settings.rimIntensity, { v -> onUpdate { it.copy(rimIntensity = v) } })
                    GlassSwitchRow(
                        label = "Gürültü dokusu",
                        subtitle = "Cama ince film greni ekler",
                        checked = settings.enableNoise,
                        onCheckedChange = { v -> onUpdate { it.copy(enableNoise = v) } },
                    )
                    val plain = PlainGlass.entries
                    Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 2.dp)) {
                        Text("Sade cam", style = MaterialTheme.typography.bodyLarge, color = style.content)
                        Text("Bulanıklık ve kırılma yok, telefon az yorulur", style = MaterialTheme.typography.bodySmall, color = style.secondaryContent)
                    }
                    GlassSegmentedControl(
                        options = plain.map { it.displayName },
                        selectedIndex = plain.indexOf(settings.plainGlass),
                        onSelect = { i -> onUpdate { it.copy(plainGlass = plain[i]) } },
                    )
                }

                GlassSection(title = SettingsSection.LOOK.title, modifier = place(SettingsSection.LOOK)) {
                    val themes = GlassThemeMode.entries
                    GlassSegmentedControl(
                        options = themes.map { it.displayName },
                        selectedIndex = themes.indexOf(settings.themeMode),
                        onSelect = { i -> onUpdate { it.copy(themeMode = themes[i]) } },
                    )
                    Text(
                        "Vurgu rengi",
                        style = MaterialTheme.typography.bodyLarge,
                        color = style.content,
                        modifier = Modifier.padding(start = 18.dp, top = 8.dp),
                    )
                    SwatchRow(
                        swatches = AccentColor.entries.mapNotNull { a -> a.hex?.let { a.displayName to it } },
                        selected = settings.accentColor.hex,
                        noneLabel = AccentColor.WALLPAPER.displayName.takeIf { Build.VERSION.SDK_INT >= Build.VERSION_CODES.S },
                        onSelect = { hex -> onUpdate { it.copy(accentColor = AccentColor.entries.first { a -> a.hex == hex }) } },
                    )
                    val sources = BackdropSource.entries
                    GlassSegmentedControl(
                        options = sources.map { it.displayName },
                        selectedIndex = sources.indexOf(settings.backdropSource),
                        onSelect = { i -> onUpdate { it.copy(backdropSource = sources[i]) } },
                    )
                    if (settings.backdropSource == BackdropSource.SYSTEM_WALLPAPER && wallpaper.images.sharp == null) {
                        Text(
                            text = if (!wallpaper.systemWallpaperReadable) {
                                "Sistem duvar kağıdına erişim kısıtlı. Cam şu an yarı saydam modda; gerçek kırılma için erişim ver veya Liquid Aurora arka planını seç."
                            } else {
                                "Canlı duvar kağıdı kullanılıyor; cam yarı saydam modda çizilir."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = style.secondaryContent,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp),
                        )
                        if (!wallpaper.systemWallpaperReadable) {
                            GlassActionRow("Duvar kağıdı erişimi ver", onRequestWallpaperAccess, glyph = Glyph.Wallpaper)
                        }
                    }
                    GlassActionRow("Hazır duvar kağıtları", onWallpapers, glyph = Glyph.Sparkle)
                    GlassActionRow("Duvar kağıdını değiştir", onChangeWallpaper, glyph = Glyph.Wallpaper)
                }

                GlassSection(title = SettingsSection.HOME.title, modifier = place(SettingsSection.HOME)) {
                    val grids = GridPreset.entries
                    GlassSegmentedControl(
                        options = grids.map { it.label },
                        selectedIndex = grids.indexOf(settings.gridPreset),
                        onSelect = { i -> onUpdate { it.copy(gridPreset = grids[i]) } },
                    )
                    GlassSliderRow(
                        label = "İkon boyutu",
                        value = settings.iconScale,
                        onValueChange = { v -> onUpdate { it.copy(iconScale = v) } },
                        valueRange = LauncherSettings.MIN_ICON_SCALE..LauncherSettings.MAX_ICON_SCALE,
                        valueText = "%${(settings.iconScale * 100).roundToInt()}",
                    )
                    Text(
                        "İkon görünümü",
                        style = MaterialTheme.typography.bodyLarge,
                        color = style.content,
                        modifier = Modifier.padding(start = 18.dp, top = 8.dp, bottom = 2.dp),
                    )
                    val looks = IconLook.entries
                    GlassSegmentedControl(
                        options = looks.map { it.displayName },
                        selectedIndex = looks.indexOf(settings.iconLook),
                        onSelect = { i -> onUpdate { it.copy(iconLook = looks[i]) } },
                    )
                    IconShapePicker(settings.iconShape, onSelect = { v -> onUpdate { it.copy(iconShape = v) } })
                    if (settings.iconPackPackage != null && settings.iconShape != IconShape.SQUIRCLE) {
                        Text(
                            text = "İkon paketindeki serbest biçimli ikonlar kırpılmaz, paketteki gibi kalır.",
                            style = MaterialTheme.typography.bodySmall,
                            color = style.secondaryContent,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp),
                        )
                    }
                    GlassSwitchRow(
                        label = "Uygulama etiketleri",
                        checked = settings.showLabels,
                        onCheckedChange = { v -> onUpdate { it.copy(showLabels = v) } },
                    )
                    if (settings.showLabels) {
                        val colours = LabelColor.entries
                        GlassSegmentedControl(
                            options = colours.map { it.displayName },
                            selectedIndex = colours.indexOf(settings.labelColor),
                            onSelect = { i -> onUpdate { it.copy(labelColor = colours[i]) } },
                        )
                        GlassSliderRow(
                            label = "Etiket boyutu",
                            value = settings.labelScale,
                            onValueChange = { v -> onUpdate { it.copy(labelScale = v) } },
                            valueRange = LauncherSettings.MIN_LABEL_SCALE..LauncherSettings.MAX_LABEL_SCALE,
                            valueText = "%${(settings.labelScale * 100).roundToInt()}",
                        )
                    }
                    GlassSwitchRow(
                        label = "Bildirim rozetleri",
                        subtitle = if (lockPermissions.notificationAccess) "Bildirimi olan uygulamaların ikonunda" else "Bildirim erişimi gerekir",
                        checked = settings.notificationBadges,
                        onCheckedChange = { v -> onUpdate { it.copy(notificationBadges = v) } },
                    )
                    if (settings.notificationBadges) {
                        val looks = BadgeStyle.entries
                        GlassSegmentedControl(
                            options = looks.map { it.displayName },
                            selectedIndex = looks.indexOf(settings.badgeStyle),
                            onSelect = { i -> onUpdate { it.copy(badgeStyle = looks[i]) } },
                        )
                    }
                    if (settings.notificationBadges && !lockPermissions.notificationAccess) {
                        GlassActionRow("Bildirim erişimi ver", onOpenNotificationAccess, glyph = Glyph.Bell, trailing = "Gerekli")
                    }
                    Text(
                        "Boş yere çift dokununca",
                        style = MaterialTheme.typography.bodyLarge,
                        color = style.content,
                        modifier = Modifier.padding(start = 18.dp, top = 8.dp, bottom = 2.dp),
                    )
                    val taps = DoubleTapAction.entries.filter {
                        (it != DoubleTapAction.LOCK || ScreenLockService.SUPPORTED) && (it != DoubleTapAction.TINI || settings.assistantEnabled)
                    }
                    GlassSegmentedControl(
                        options = taps.map { it.displayName },
                        // Chosen before it went away: nothing happens then either.
                        selectedIndex = taps.indexOf(settings.onDoubleTap).coerceAtLeast(0),
                        onSelect = { i -> onDoubleTap(taps[i]) },
                    )
                    if (ScreenLockService.SUPPORTED && settings.doubleTapLock && !lockPermissions.screenLock) {
                        GlassActionRow("Erişilebilirlik izni ver", onScreenLockAccess, glyph = Glyph.LockClosed, trailing = "Gerekli")
                    }
                    Text(
                        "Aşağı kaydırınca",
                        style = MaterialTheme.typography.bodyLarge,
                        color = style.content,
                        modifier = Modifier.padding(start = 18.dp, top = 8.dp, bottom = 2.dp),
                    )
                    val pulls = SwipeDownAction.entries
                    GlassSegmentedControl(
                        options = pulls.map { it.displayName },
                        selectedIndex = pulls.indexOf(settings.swipeDown),
                        onSelect = { i -> onUpdate { it.copy(swipeDown = pulls[i]) } },
                    )
                    GlassSwitchRow(
                        label = "Yukarı kaydırınca Uygulama Kütüphanesi",
                        checked = settings.swipeUpLibrary,
                        onCheckedChange = { v -> onUpdate { it.copy(swipeUpLibrary = v) } },
                    )
                    GlassSwitchRow(
                        label = "Titreşim",
                        subtitle = "Basılı tutunca, taşırken ve kaydırırken kısa titreşimler",
                        checked = settings.haptics,
                        onCheckedChange = { v -> onUpdate { it.copy(haptics = v) } },
                    )
                    GlassSwitchRow(
                        label = "Düzeni kilitle",
                        subtitle = "Simgeler ve widget'lar yanlışlıkla taşınmaz, silinmez",
                        checked = settings.lockLayout,
                        onCheckedChange = { v -> onUpdate { it.copy(lockLayout = v) } },
                    )
                    GlassSwitchRow(
                        label = "Yeni uygulamaları ana ekrana ekle",
                        checked = settings.addNewApps,
                        onCheckedChange = { v -> onUpdate { it.copy(addNewApps = v) } },
                    )
                    GlassSwitchRow(
                        label = "Ekranı döndür",
                        subtitle = "Telefon yan çevrilince ana ekran da döner",
                        checked = settings.autoRotate,
                        onCheckedChange = { v -> onUpdate { it.copy(autoRotate = v) } },
                    )
                    Text(
                        "Odak modu",
                        style = MaterialTheme.typography.bodyLarge,
                        color = style.content,
                        modifier = Modifier.padding(start = 18.dp, top = 8.dp, bottom = 2.dp),
                    )
                    val focus = FocusMode.entries
                    GlassSegmentedControl(
                        options = focus.map { it.displayName },
                        selectedIndex = focus.indexOf(settings.focusMode),
                        onSelect = { i -> onUpdate { it.copy(focusMode = focus[i]) } },
                    )
                    Text(
                        when (settings.focusMode) {
                            FocusMode.LESSONS -> "Ders Programı widget'ındaki ders saatlerinde, seçtiğin uygulamalar açılmadan önce sorar."
                            else -> "Açıkken, seçtiğin uygulamalar buradan açılmadan önce beş saniye düşündürür."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = style.secondaryContent,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp),
                    )
                    GlassActionRow("Odakta sorulacak uygulamalar", onFocusApps, glyph = Glyph.List, trailing = settings.focusApps.size.takeIf { it > 0 }?.toString() ?: "Seç")
                    GlassActionRow("Gizli uygulamalar", onHiddenApps, glyph = Glyph.Hidden, trailing = settings.hiddenApps.size.takeIf { it > 0 }?.toString())
                    GlassActionRow("Kilitli uygulamalar", onLockedApps, glyph = Glyph.LockClosed, trailing = settings.lockedApps.size.takeIf { it > 0 }?.toString())
                    GlassActionRow("Widget ekle", onAddWidget, glyph = Glyph.Widget)
                }

                GlassSection(title = SettingsSection.DOCK.title, modifier = place(SettingsSection.DOCK)) {
                    val docks = DockStyle.entries
                    GlassSegmentedControl(
                        options = docks.map { it.displayName },
                        selectedIndex = docks.indexOf(settings.dockStyle),
                        onSelect = { i -> onUpdate { it.copy(dockStyle = docks[i]) } },
                    )
                    GlassSliderRow(
                        label = "Dock ikon boyutu",
                        value = settings.dockIconScale,
                        onValueChange = { v -> onUpdate { it.copy(dockIconScale = v) } },
                        valueRange = LauncherSettings.MIN_ICON_SCALE..LauncherSettings.MAX_ICON_SCALE,
                        valueText = "%${(settings.dockIconScale * 100).roundToInt()}",
                    )
                }

                GlassSection(title = SettingsSection.SEARCH.title, modifier = place(SettingsSection.SEARCH)) {
                    GlassSwitchRow(
                        label = "Hesap ve birim çevirme",
                        subtitle = "12*7, karekök 144, 5 mil, 100 f",
                        checked = settings.searchAnswers,
                        onCheckedChange = { v -> onUpdate { it.copy(searchAnswers = v) } },
                    )
                    GlassSwitchRow(
                        label = "Uygulama kısayolları",
                        subtitle = "Yeni sekme, yeni mesaj gibi; simgelerin menüsündekiler",
                        checked = settings.searchShortcuts,
                        onCheckedChange = { v -> onUpdate { it.copy(searchShortcuts = v) } },
                    )
                    GlassSwitchRow(
                        label = "Telefon ayarları",
                        subtitle = "Wi-Fi, pil, ekran gibi ayar sayfaları",
                        checked = settings.searchPhoneSettings,
                        onCheckedChange = { v -> onUpdate { it.copy(searchPhoneSettings = v) } },
                    )
                    GlassSwitchRow(
                        label = "Son kullanılan uygulamalar",
                        subtitle = "Aramada, kütüphanede ve Öneriler widget'ında; yalnızca bu telefonda tutulur, kapatınca silinir",
                        checked = settings.searchRecents,
                        onCheckedChange = { v -> onUpdate { it.copy(searchRecents = v) } },
                    )
                    GlassSwitchRow(
                        label = "Web ve Play Store araması",
                        checked = settings.searchWeb,
                        onCheckedChange = { v -> onUpdate { it.copy(searchWeb = v) } },
                    )
                    if (settings.searchWeb) {
                        val engines = WebEngine.entries
                        GlassSegmentedControl(
                            options = engines.map { it.displayName },
                            selectedIndex = engines.indexOf(settings.webEngine),
                            onSelect = { i -> onUpdate { it.copy(webEngine = engines[i]) } },
                        )
                    }
                }

                GlassSection(title = SettingsSection.LOCK.title, modifier = place(SettingsSection.LOCK)) {
                    GlassSwitchRow(
                        label = "Liquid Glass kilit ekranı",
                        subtitle = "Sistem kilidinin üstünde gösterilir. PIN, desen ve parmak izi sistemde kalır.",
                        checked = settings.lockScreenEnabled,
                        onCheckedChange = onLockScreenEnabled,
                    )
                    if (settings.lockScreenEnabled) {
                        GlassActionRow(
                            label = "Diğer uygulamaların üzerinde göster",
                            onClick = onOpenOverlayPermission,
                            glyph = Glyph.LockClosed,
                            trailing = if (lockPermissions.overlay) "Verildi" else "Gerekli",
                        )
                        GlassActionRow(
                            label = "Bildirim erişimi",
                            onClick = onOpenNotificationAccess,
                            glyph = Glyph.Bell,
                            trailing = if (lockPermissions.notificationAccess) "Verildi" else "Önerilir",
                        )
                        GlassActionRow(
                            label = "Arka planda açılma ve kilit ekranında gösterme",
                            onClick = onOpenBackgroundStart,
                            glyph = Glyph.LockOpen,
                            trailing = "Ayarla",
                        )
                        GlassActionRow(
                            label = "Pil kısıtlaması",
                            onClick = onOpenBatteryOptimization,
                            glyph = Glyph.Alarm,
                            trailing = if (lockPermissions.batteryUnrestricted) "Kapalı" else "Kapat",
                        )
                        LockStatusText(lockStatus)
                        if (!lockPermissions.overlay || !lockPermissions.notificationAccess) {
                            Text(
                                text = "Uygulama Play Store dışından kurulduysa Android 13+ bildirim erişimini engelleyebilir: " +
                                    "Ayarlar › Uygulamalar › Liquid Glass › ⋮ › \"Kısıtlanmış ayarlara izin ver\" seçeneğini aç.",
                                style = MaterialTheme.typography.bodySmall,
                                color = style.secondaryContent,
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp),
                            )
                        }
                        GlassSwitchRow(
                            label = "Bildirimleri göster",
                            checked = settings.lockShowNotifications,
                            onCheckedChange = { v -> onUpdate { it.copy(lockShowNotifications = v) } },
                        )
                        if (settings.lockShowNotifications) {
                            val levels = LockNotificationPrivacy.entries
                            GlassSegmentedControl(
                                options = levels.map { it.displayName },
                                selectedIndex = levels.indexOf(settings.lockNotificationPrivacy),
                                onSelect = { i -> onUpdate { it.copy(lockNotificationPrivacy = levels[i]) } },
                            )
                            Text(
                                text = when (settings.lockNotificationPrivacy) {
                                    LockNotificationPrivacy.FULL -> "Başlık ve metin kilit ekranında okunur; Android'in kendi ayarında gizlediklerin gizli kalır."
                                    LockNotificationPrivacy.HIDDEN -> "Yalnızca uygulamanın adı ve saati görünür."
                                    LockNotificationPrivacy.COUNT -> "Kaç bildirim olduğu yazar; hangi uygulamalardan geldiği görünmez."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = style.secondaryContent,
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp),
                            )
                        }
                        if (settings.lockShowNotifications && settings.lockNotificationPrivacy == LockNotificationPrivacy.FULL) {
                            GlassActionRow("İçeriği gizlenecek uygulamalar", onLockPrivateApps, glyph = Glyph.Hidden, trailing = settings.lockPrivateApps.size.takeIf { it > 0 }?.toString() ?: "Seç")
                        }
                        GlassSwitchRow(
                            label = "Medya kontrollerini göster",
                            checked = settings.lockShowMedia,
                            onCheckedChange = { v -> onUpdate { it.copy(lockShowMedia = v) } },
                        )
                    }
                    // The look can be set up (by hand or with Tini) and previewed before turning it on.
                    GlassActionRow("Kilit ekranını önizle", onPreviewLockScreen, glyph = Glyph.LockOpen)
                    LockLookControls(
                        settings = settings,
                        onUpdate = onUpdate,
                        onAskAssistant = if (settings.assistantEnabled) onOpenAssistant else null,
                    )
                }

                GlassSection(title = SettingsSection.ICON_PACK.title, modifier = place(SettingsSection.ICON_PACK)) {
                    GlassActionRow(
                        label = "Sistem ikonları",
                        onClick = { onUpdate { it.copy(iconPackPackage = null) } },
                        selected = settings.iconPackPackage == null,
                    )
                    if (iconPacks.isEmpty()) {
                        Text(
                            "Yüklü ikon paketi bulunamadı (ADW / GO / Nova uyumlu paketler desteklenir).",
                            style = MaterialTheme.typography.bodySmall,
                            color = style.secondaryContent,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
                        )
                    }
                    iconPacks.forEach { pack ->
                        GlassActionRow(
                            label = pack.label,
                            onClick = { onUpdate { it.copy(iconPackPackage = pack.packageName) } },
                            selected = settings.iconPackPackage == pack.packageName,
                        )
                    }
                }

                GlassSection(title = SettingsSection.MOTION.title, modifier = place(SettingsSection.MOTION)) {
                    val levels = MotionLevel.entries
                    GlassSegmentedControl(
                        options = levels.map { it.displayName },
                        selectedIndex = levels.indexOf(settings.motionLevel),
                        onSelect = { i -> onUpdate { it.copy(motionLevel = levels[i]) } },
                    )
                    Text(
                        text = "Normal: Ubuntu'daki gibi kısa ve akıcı geçişler. Bol: bunlara ek olarak yaylanan ikonlar. Az: yalnızca kısa solmalar " +
                            "(sistemde animasyonlar kapalıysa her zaman Az kullanılır).",
                        style = MaterialTheme.typography.bodySmall,
                        color = style.secondaryContent,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp),
                    )
                    Text(
                        "Sayfa geçişi",
                        style = MaterialTheme.typography.bodyLarge,
                        color = style.content,
                        modifier = Modifier.padding(start = 18.dp, top = 8.dp, bottom = 2.dp),
                    )
                    val turns = PageTransition.entries
                    GlassSegmentedControl(
                        options = turns.map { it.displayName },
                        selectedIndex = turns.indexOf(settings.pageTransition),
                        onSelect = { i -> onUpdate { it.copy(pageTransition = turns[i]) } },
                    )
                }

                GlassSection(title = SettingsSection.TINI.title, modifier = place(SettingsSection.TINI)) {
                    GlassSwitchRow(
                        label = "Tini AI",
                        subtitle = "Ana ekranda sayfa noktalarının yanında ve Spotlight'ta",
                        checked = settings.assistantEnabled,
                        onCheckedChange = { v -> onUpdate { it.copy(assistantEnabled = v) } },
                    )
                    if (settings.assistantEnabled) {
                        when (assistantModel) {
                            ModelState.Ready -> {
                                GlassActionRow("Tini'yi aç", onOpenAssistant, glyph = Glyph.Sparkle)
                                GlassSwitchRow(
                                    label = "Modeli bellekte tut",
                                    subtitle = "Bir kez yüklenir, başlatıcı açık kaldıkça yeniden yüklenmez; yaklaşık 2 GB bellek kullanır",
                                    checked = settings.tiniKeepLoaded,
                                    onCheckedChange = { v -> onUpdate { it.copy(tiniKeepLoaded = v) } },
                                )
                                GlassActionRow("Modeli sil…", onDeleteAssistantModel, glyph = Glyph.Trash, trailing = TiniModelInfo.gb(TiniModelInfo.SIZE))
                            }
                            is ModelState.Downloading -> GlassActionRow(
                                label = if (assistantModel.paused) "Model bağlantı bekliyor" else "Model indiriliyor",
                                onClick = onAssistantModel,
                                glyph = Glyph.Sparkle,
                                trailing = assistantModel.fraction?.let { "%${(it * 100).toInt()}" },
                            )
                            ModelState.Verifying -> GlassActionRow("Model kontrol ediliyor…", onAssistantModel, glyph = Glyph.Sparkle)
                            ModelState.Missing, is ModelState.Failed -> GlassActionRow(
                                label = "Modeli indir…",
                                onClick = onAssistantModel,
                                glyph = Glyph.Sparkle,
                                trailing = TiniModelInfo.gb(TiniModelInfo.SIZE),
                            )
                        }
                    }
                    Text(
                        text = "Tini tamamen bu telefonda çalışır: soruların ve uygulamaların hiçbir yere gönderilmez, ücret yok. " +
                            "Bir kez ${TiniModelInfo.NAME} dil modelini indirir; sonra internetsiz de çalışır.",
                        style = MaterialTheme.typography.bodySmall,
                        color = style.secondaryContent,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp),
                    )
                }

                if (updateActions != null) {
                    UpdateSection(update, settings.autoUpdate, { v -> onUpdate { it.copy(autoUpdate = v) } }, updateActions, place(SettingsSection.UPDATES))
                }

                GlassSection(title = SettingsSection.SYSTEM.title, modifier = place(SettingsSection.SYSTEM)) {
                    GlassActionRow("Varsayılan başlatıcı olarak ayarla", onSetDefaultLauncher, glyph = Glyph.Home)
                    GlassActionRow("İpuçları", onTips, glyph = Glyph.Sparkle)
                    GlassActionRow("Yenilikler", onNews, glyph = Glyph.Bolt)
                    if (hasCrashReport) {
                        GlassActionRow("Son çökme raporu", onSendCrashReport, glyph = Glyph.List, trailing = "Paylaş")
                        GlassActionRow("Çökme raporunu sil", onDeleteCrashReport, glyph = Glyph.Trash)
                    }
                }

                GlassSection(title = SettingsSection.BACKUP.title, modifier = place(SettingsSection.BACKUP)) {
                    GlassActionRow("Yedek al", onSaveBackup, glyph = Glyph.Check)
                    GlassActionRow("Yedekten geri yükle", onPickBackup, glyph = Glyph.List)
                    GlassActionRow("Önceki ana ekranlar", onLocalBackups, glyph = Glyph.Home)
                    Text(
                        text = "Ana ekran düzenin, klasörlerin, kilit ekranın ve görünüm ayarların tek bir dosyaya kaydedilir. " +
                            "Duvar kağıdı, fotoğraf widget'ındaki resim, Kişiler widget'ındaki numaralar, bildirimler ve Tini sohbeti dosyaya girmez. " +
                            "Ana ekranın son hâlleri ayrıca telefonda kendiliğinden saklanır; uygulama silinince onlar da gider.",
                        style = MaterialTheme.typography.bodySmall,
                        color = style.secondaryContent,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp),
                    )
                }

                GlassSection(title = SettingsSection.RESET.title, modifier = place(SettingsSection.RESET)) {
                    GlassActionRow("Ana ekran düzenini sıfırla", onResetLayout, glyph = Glyph.Grid, destructive = true)
                    GlassActionRow("Tüm ayarları sıfırla", onResetSettings, glyph = Glyph.Trash, destructive = true)
                }

                Text(
                    text = "Liquid Glass Launcher ${BuildConfig.VERSION_NAME} · Cam motoru: ${mode.describe()} · API ${Build.VERSION.SDK_INT}",
                    style = MaterialTheme.typography.bodySmall,
                    color = style.secondaryContent,
                    modifier = Modifier.padding(horizontal = 18.dp),
                )
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

/** The names of the parts, to get to one without scrolling there. */
@Composable
private fun SectionBar(sections: List<SettingsSection>, shown: SettingsSection, onSelect: (SettingsSection) -> Unit) {
    val style = LocalGlassStyle.current
    val state = rememberLazyListState()
    LaunchedEffect(shown) { state.animateScrollToItem((sections.indexOf(shown) - 1).coerceAtLeast(0)) }
    LazyRow(
        state = state,
        contentPadding = PaddingValues(horizontal = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
    ) {
        items(sections) { section ->
            Text(
                section.title,
                style = MaterialTheme.typography.labelLarge,
                color = if (section == shown) style.content else style.secondaryContent,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(style.content.copy(alpha = if (section == shown) 0.20f else 0.08f))
                    .semantics { selected = section == shown }
                    .glassTapTarget { onSelect(section) }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
    }
}

private fun GlassRenderMode.describe(): String = when (this) {
    GlassRenderMode.SHADER -> "AGSL kırılma + bulanıklık"
    GlassRenderMode.BLUR -> "RenderEffect bulanıklık"
    GlassRenderMode.PREBLURRED -> "Önceden bulanıklaştırılmış arka plan"
    GlassRenderMode.TRANSLUCENT -> "Yarı saydam katman"
}

@Composable
private fun LockStatusText(status: LockScreenStatus) {
    val style = LocalGlassStyle.current
    val time = if (status.lastAttemptAt > 0L) {
        " (" + java.text.SimpleDateFormat("HH:mm", java.util.Locale.forLanguageTag("tr")).format(java.util.Date(status.lastAttemptAt)) + ")"
    } else {
        ""
    }
    val service = if (status.serviceRunning) "Servis çalışıyor" else "Servis çalışmıyor"
    val hint = when {
        !status.serviceRunning ->
            "\nKilit ekranı servisi durmuş. Bu ekranı kapatıp aç; sorun sürerse pil kısıtlamasını kapat."
        status.lastResult == LockLaunchResult.BLOCKED ->
            "\nTelefon, kilit ekranının arka planda açılmasını engelledi. Xiaomi / Redmi / POCO: \"Arka planda çalışırken " +
                "açılır pencereleri göster\" ve \"Kilit ekranında göster\" izinlerini aç. Oppo / Realme / Vivo: " +
                "\"Kilit ekranında göster\" ve \"Otomatik başlatma\"yı aç. Ardından pil kısıtlamasını kapat."
        status.lastResult == LockLaunchResult.NO_OVERLAY ->
            "\n\"Diğer uygulamaların üzerinde göster\" izni gerekli."
        else -> ""
    }
    Text(
        text = "Durum: $service · Son deneme: ${status.lastResult.label}$time$hint",
        style = MaterialTheme.typography.bodySmall,
        color = style.secondaryContent,
        modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp),
    )
}
