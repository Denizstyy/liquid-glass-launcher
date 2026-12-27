package com.liquidglass.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.border
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.liquidglass.desktop.model.normalizeHexColor
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liquidglass.desktop.model.LauncherSettings
import com.liquidglass.desktop.model.MotionLevel
import com.liquidglass.desktop.model.ThemeMode
import com.liquidglass.desktop.model.ViewMode
import com.liquidglass.desktop.state.search.Providers
import com.liquidglass.desktop.state.search.SearchProvider
import com.liquidglass.desktop.system.UpdateState
import com.liquidglass.tini.AssistantUiState
import com.liquidglass.tini.ModelState
import com.liquidglass.tini.TiniModelInfo
import kotlin.math.roundToInt

interface SettingsActions {
    fun close()
    fun update(transform: (LauncherSettings) -> LauncherSettings)
    fun pickWallpaper()
    fun resetWallpaper()
    fun setAutostart(enabled: Boolean)
    fun rescan()
    fun quit()
    /** Closes settings and opens Tini, e.g. to describe a look in words. */
    fun openAssistant() = Unit
    fun downloadModel() = Unit
    fun cancelModelDownload() = Unit
    fun deleteModel() = Unit
    fun deleteOldKey() = Unit
    fun checkUpdate() = Unit
    fun installUpdate() = Unit
    fun restartForUpdate() = Unit
    fun saveBackup() = Unit
    fun openBackup() = Unit
    fun confirmRestore() = Unit
    fun cancelRestore() = Unit
}

/** One line on where the updater stands. */
fun UpdateState.describe(): String = when (this) {
    UpdateState.Idle -> "Henüz denetlenmedi"
    UpdateState.Checking -> "Denetleniyor…"
    is UpdateState.UpToDate -> "Güncel"
    is UpdateState.Available -> "${release.linuxVersion} çıktı"
    is UpdateState.Downloading -> if (progress < 0f) "${release.linuxVersion} indiriliyor…" else "${release.linuxVersion} indiriliyor · %${(progress * 100).toInt()}"
    is UpdateState.Installing -> "${release.linuxVersion} kuruluyor…"
    is UpdateState.Installed -> "${release.linuxVersion} kuruldu; yeniden başlatınca açılır"
    is UpdateState.Manual -> "${release.linuxVersion} çıktı. $hint"
    is UpdateState.Failed -> message
}

@Composable
fun SettingsPanel(
    settings: LauncherSettings,
    autostart: Boolean,
    hasBattery: Boolean,
    actions: SettingsActions,
    toggleCommand: String,
    shellMode: Boolean = false,
    /** Tini's state; null where there is no assistant. */
    assistant: AssistantUiState? = null,
    /** An API key saved by a version before Tini is still on disk. */
    hasOldKey: Boolean = false,
    update: UpdateState? = null,
    appVersion: String = "",
    /** What restoring the picked backup would do; null when none is waiting. */
    restoreText: String? = null,
    /** Where the search looks; empty leaves the section out. */
    searchProviders: List<SearchProvider> = emptyList(),
) {
    val palette = LocalPalette.current
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.3f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { actions.close() },
        contentAlignment = Alignment.Center,
    ) {
        GlassSurface(
            Modifier.widthIn(max = 620.dp).fillMaxWidth(0.9f).fillMaxHeight(0.86f)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { },
            shape = RoundedCornerShape(34.dp),
            tintBoost = 0.18f,
        ) {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(start = 28.dp, end = 18.dp, top = 22.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Ayarlar", color = palette.content, fontSize = 28.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Box(Modifier.size(36.dp).clip(CircleShape).background(palette.content.copy(alpha = 0.1f)).clickable { actions.close() }, contentAlignment = Alignment.Center) {
                        GlyphIcon(Glyph.Close, palette.content, size = 16.dp)
                    }
                }
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp)) {
                    Section("Görünüm") {
                        Segmented("Tema", ThemeMode.entries.map { it.displayName }, settings.theme.ordinal) { i -> actions.update { it.copy(theme = ThemeMode.entries[i]) } }
                        SliderRow("Cam yoğunluğu", settings.glassIntensity, 0f..1f, { "%" + (it * 100).roundToInt() }) { v -> actions.update { it.copy(glassIntensity = v) } }
                        SliderRow("Bulanıklık", settings.blurRadius.toFloat(), 0f..120f, { it.roundToInt().toString() }) { v -> actions.update { it.copy(blurRadius = v.roundToInt()) } }
                        SliderRow("Simge boyutu", settings.iconSize.toFloat(), LauncherSettings.MIN_ICON.toFloat()..LauncherSettings.MAX_ICON.toFloat(), { it.roundToInt().toString() + " px" }) { v ->
                            actions.update { it.copy(iconSize = v.roundToInt()) }
                        }
                        Stepper("Sütun", settings.columns, 4..10) { v -> actions.update { it.copy(columns = v) } }
                        Stepper("Satır", settings.rows, 2..7) { v -> actions.update { it.copy(rows = v) } }
                    }
                    Section("Hareket") {
                        Segmented("Animasyonlar", MotionLevel.entries.map { it.displayName }, settings.motion.ordinal) { i -> actions.update { it.copy(motion = MotionLevel.entries[i]) } }
                        Text(
                            "Bol: yaylanan, katmanlı animasyonlar. Az: yalnızca kısa geçişler (hareket hassasiyeti için).",
                            color = palette.secondary,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                    if (searchProviders.isNotEmpty()) {
                        Section("Arama") { SearchSettings(settings, searchProviders, actions) }
                    }
                    if (assistant != null) {
                        Section("Tini AI") {
                            SwitchRow("Tini'yi göster", "Arama sonuçlarında ve sağ üstte; Ctrl+Boşluk da açar", settings.assistantEnabled) { v -> actions.update { it.copy(assistantEnabled = v) } }
                            SwitchRow("Modeli bellekte tut", "Bir kez yüklenir, sorular beklemeden cevaplanır; yaklaşık 2 GB bellek kullanır", settings.tiniKeepLoaded) { v -> actions.update { it.copy(tiniKeepLoaded = v) } }
                            val size = TiniModelInfo.gb(TiniModelInfo.SIZE)
                            val model = assistant.model
                            Text(
                                when (model) {
                                    ModelState.Ready -> "Dil modeli hazır: ${TiniModelInfo.NAME}, $size."
                                    ModelState.Missing -> "Dil modeli henüz indirilmedi (${TiniModelInfo.NAME}, $size)."
                                    is ModelState.Downloading -> "Model indiriliyor" + (model.fraction?.let { ": %${(it * 100).toInt()}" } ?: "") + if (model.paused) " (bağlantı bekleniyor)" else ""
                                    ModelState.Verifying -> "İndirilen model kontrol ediliyor…"
                                    is ModelState.Failed -> model.message
                                },
                                color = palette.secondary,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(8.dp)) {
                                when (model) {
                                    ModelState.Ready -> {
                                        if (settings.assistantEnabled) PillButton("Tini'yi aç", actions::openAssistant)
                                        PillButton("Modeli sil ($size)", actions::deleteModel)
                                    }
                                    ModelState.Missing, is ModelState.Failed -> PillButton("Modeli indir ($size)", actions::downloadModel)
                                    is ModelState.Downloading -> PillButton("İndirmeyi iptal et", actions::cancelModelDownload)
                                    ModelState.Verifying -> Unit
                                }
                                if (hasOldKey) {
                                    var deleted by remember { mutableStateOf(false) }
                                    if (!deleted) {
                                        PillButton("Eski API anahtarını sil", {
                                            actions.deleteOldKey()
                                            deleted = true
                                        })
                                    }
                                }
                            }
                            Text(
                                "Tini tamamen bu bilgisayarda çalışır: soruların ve uygulamaların hiçbir yere gönderilmez, hesap ya da ücret yok. " +
                                    "Modeli bir kez indirir; sonra internetsiz de çalışır." +
                                    if (hasOldKey) " Önceki sürümün istediği API anahtarı artık kullanılmıyor." else "",
                                color = palette.secondary,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }
                    Section("Duvar Kağıdı") {
                        Text(
                            settings.wallpaperPath ?: "Sistem duvar kağıdı kullanılıyor",
                            color = palette.secondary,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(8.dp)) {
                            PillButton("Görsel seç…", actions::pickWallpaper)
                            if (settings.wallpaperPath != null) PillButton("Sistemi kullan", actions::resetWallpaper)
                        }
                    }
                    Section("Ekran Kilidi") {
                        Text(
                            "Masaüstü oturumundaki Kilitle düğmesi ve uykudan önceki kilit bu görünümü kullanır (swaylock ya da i3lock).",
                            color = palette.secondary,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                        ColorRow("Arka plan", LockBackgrounds, settings.lockColor) { hex -> actions.update { it.copy(lockColor = hex) } }
                        ColorRow("Halka rengi", LockAccents, settings.lockAccent) { hex -> actions.update { it.copy(lockAccent = hex) } }
                        SwitchRow("Duvar kağıdını göster", if (settings.wallpaperPath == null) "Önce bir duvar kağıdı görseli seç" else "i3lock yalnızca PNG gösterir", settings.lockUseWallpaper) { v ->
                            actions.update { it.copy(lockUseWallpaper = v) }
                        }
                        SwitchRow("Yazarken halka göster", null, settings.lockShowIndicator) { v -> actions.update { it.copy(lockShowIndicator = v) } }
                        SwitchRow("Hatalı deneme sayısı", null, settings.lockShowFailedAttempts) { v -> actions.update { it.copy(lockShowFailedAttempts = v) } }
                        SwitchRow("Boş parolayı yok say", "Boş Enter hatalı deneme sayılmaz", settings.lockIgnoreEmptyPassword) { v ->
                            actions.update { it.copy(lockIgnoreEmptyPassword = v) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(8.dp)) {
                            if (assistant != null && settings.assistantEnabled) PillButton("Tini'ye tarif ederek özelleştir", actions::openAssistant)
                            PillButton("Varsayılana döndür", { actions.update { it.withDefaultLockLook() } })
                        }
                    }
                    Section("Davranış") {
                        Segmented("Açılış görünümü", ViewMode.entries.map { it.displayName }, settings.defaultView.ordinal) { i -> actions.update { it.copy(defaultView = ViewMode.entries[i]) } }
                        SwitchRow("Widget'ları göster", "Saat${if (hasBattery) ", pil" else ""} ve çalan müzik", settings.showWidgets) { v -> actions.update { it.copy(showWidgets = v) } }
                        SwitchRow("Sık kullanılanlar", "En çok açtığın uygulamalar", settings.showSuggestions) { v -> actions.update { it.copy(showSuggestions = v) } }
                        SwitchRow("Uygulama açılınca gizle", null, settings.hideOnLaunch) { v -> actions.update { it.copy(hideOnLaunch = v) } }
                        SwitchRow("Başka pencereye geçince gizle", null, settings.hideOnFocusLoss) { v -> actions.update { it.copy(hideOnFocusLoss = v) } }
                        if (!shellMode) {
                            SwitchRow("Oturum açılınca başlat", "Arka planda hazır bekler, kısayolla anında açılır", autostart, actions::setAutostart)
                        }
                    }
                    Section("Klavye Kısayolu") {
                        if (shellMode) {
                            Text(
                                "Liquid Glass oturumunda Super (Windows) tuşuna bir kez basmak veya Alt+F1 başlatıcıyı açar. Alt+F2 komut çalıştırma kutusunu açar.",
                                color = palette.secondary,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(8.dp),
                            )
                        } else {
                            Text(
                                "Sistem Ayarları › Klavye › Özel Kısayollar bölümüne aşağıdaki komutu ekle (örneğin Super+Boşluk):",
                                color = palette.secondary,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(8.dp),
                            )
                            SelectionContainer {
                                Text(
                                    "$toggleCommand --toggle",
                                    color = palette.content,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 14.sp,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        .clip(RoundedCornerShape(10.dp)).background(palette.content.copy(alpha = 0.08f)).padding(10.dp),
                                )
                            }
                        }
                        Text(
                            "Esc: kapat · Yazmaya başla: ara · ↑↓ ya da Tab ve Enter: sonuç aç · Ctrl+Enter: yeni pencere · Ctrl+Boşluk: asistan · ←→ / tekerlek: sayfa · Ctrl+,: ayarlar",
                            color = palette.secondary,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(8.dp),
                        )
                    }
                    if (update != null) {
                        Section("Güncellemeler") {
                            SwitchRow("Otomatik güncelle", "Yeni sürümü kendisi bulur ve kurar. Paketle kurulduysa parolanız sorulur.", settings.autoUpdate) { v ->
                                actions.update { it.copy(autoUpdate = v) }
                            }
                            Text(
                                "Yüklü sürüm $appVersion · ${update.describe()}",
                                color = if (update is UpdateState.Failed) Color(0xFFFF6B60) else palette.secondary,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(8.dp)) {
                                when (update) {
                                    is UpdateState.Available -> PillButton("${update.release.linuxVersion} sürümünü kur", actions::installUpdate)
                                    is UpdateState.Installed -> PillButton("Yeniden başlat", actions::restartForUpdate)
                                    is UpdateState.Failed -> PillButton("Tekrar dene", if (update.release != null) actions::installUpdate else actions::checkUpdate)
                                    UpdateState.Checking, is UpdateState.Downloading, is UpdateState.Installing -> Unit
                                    else -> PillButton("Şimdi denetle", actions::checkUpdate)
                                }
                            }
                        }
                    }
                    Section("Yedekleme") {
                        Text(
                            restoreText ?: "Ana ekranın, dock, görünüm ve kilit ayarları tek bir dosyaya kaydedilir. Parola, sohbet ya da kullanım geçmişi girmez.",
                            color = if (restoreText != null) palette.content else palette.secondary,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(8.dp)) {
                            if (restoreText != null) {
                                PillButton("Geri yükle", actions::confirmRestore, destructive = true)
                                PillButton("Vazgeç", actions::cancelRestore)
                            } else {
                                PillButton("Yedek al…", actions::saveBackup)
                                PillButton("Yedekten geri yükle…", actions::openBackup)
                            }
                        }
                    }
                    Section("Diğer") {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(8.dp)) {
                            PillButton("Uygulamaları yeniden tara", actions::rescan)
                            if (!shellMode) PillButton("Başlatıcıyı kapat", actions::quit, destructive = true)
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }
            }
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    val palette = LocalPalette.current
    Text(title.uppercase(java.util.Locale.forLanguageTag("tr")), color = palette.secondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 10.dp, top = 14.dp, bottom = 6.dp))
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(palette.content.copy(alpha = 0.06f)).padding(8.dp),
        content = content,
    )
}

/** Which providers answer, in which order, and how much of the computer they may see. */
@Composable
private fun SearchSettings(settings: LauncherSettings, providers: List<SearchProvider>, actions: SettingsActions) {
    val palette = LocalPalette.current
    SwitchRow("Gizli arama", "Dosyalar, son kullanılanlar ve başka uygulamaların sonuçları gösterilmez; komut geçmişi tutulmaz", settings.searchPrivate) { v ->
        actions.update { it.copy(searchPrivate = v) }
    }
    Segmented("Dosyalar nerede aranır", listOf("Ev klasörünün tümü", "Belgeler, İndirilenler…"), if (settings.searchWholeHome) 0 else 1) { i ->
        actions.update { it.copy(searchWholeHome = i == 0) }
    }
    val ordered = Providers.ordered(providers, settings.searchOrder)
    ordered.forEachIndexed { index, provider ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            MoveButton("↑", "${provider.title}: yukarı taşı", index > 0) { actions.update { Providers.move(providers, provider.id, -1, it) } }
            MoveButton("↓", "${provider.title}: aşağı taşı", index < ordered.lastIndex) { actions.update { Providers.move(providers, provider.id, 1, it) } }
            Box(Modifier.weight(1f)) {
                SwitchRow(provider.title, provider.detail, Providers.isChosen(provider, settings)) { v -> actions.update { Providers.choose(provider, v, it) } }
            }
        }
    }
    Text(
        "Sonuçlar bu sırayla gösterilir. Kur çevirme dışında başlatıcının kendi araması internete bağlanmaz; parola kasaları ve anahtarlık hiç aranmaz.",
        color = palette.secondary,
        fontSize = 12.sp,
        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
    )
}

@Composable
private fun MoveButton(text: String, description: String, enabled: Boolean, onClick: () -> Unit) {
    val palette = LocalPalette.current
    Box(
        Modifier.size(30.dp).clip(CircleShape).clickable(enabled = enabled, onClick = onClick).semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) { Text(text, color = if (enabled) palette.content else palette.content.copy(alpha = 0.25f), fontSize = 15.sp) }
}

@Composable
private fun SwitchRow(label: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    val palette = LocalPalette.current
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, color = palette.content, fontSize = 15.sp)
            if (subtitle != null) Text(subtitle, color = palette.secondary, fontSize = 12.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = Color(0xFF34C759), checkedThumbColor = Color.White, uncheckedTrackColor = palette.content.copy(alpha = 0.15f), uncheckedThumbColor = Color.White, uncheckedBorderColor = Color.Transparent),
        )
    }
}

@Composable
private fun SliderRow(label: String, value: Float, range: ClosedFloatingPointRange<Float>, format: (Float) -> String, onChange: (Float) -> Unit) {
    val palette = LocalPalette.current
    var local by remember(value) { mutableFloatStateOf(value) }
    Column(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
        Row {
            Text(label, color = palette.content, fontSize = 15.sp, modifier = Modifier.weight(1f))
            Text(format(local), color = palette.secondary, fontSize = 13.sp)
        }
        Slider(
            value = local,
            onValueChange = { local = it },
            onValueChangeFinished = { onChange(local) },
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = palette.accent, inactiveTrackColor = palette.content.copy(alpha = 0.15f)),
        )
    }
}

private val LockBackgrounds = listOf(
    "Gece" to "#1B1D2A",
    "Siyah" to "#000000",
    "Lacivert" to "#0B1A3A",
    "Mor" to "#2A1446",
    "Bordo" to "#3A0F1E",
    "Orman" to "#0F2A1E",
)

private val LockAccents = listOf(
    "Mavi" to "#0A84FF",
    "Mor" to "#BF5AF2",
    "Pembe" to "#FF375F",
    "Turuncu" to "#FF9F0A",
    "Yeşil" to "#30D158",
    "Beyaz" to "#FFFFFF",
)

/** Color dots; a custom [selected] color (e.g. one Tini picked) is shown as an extra dot. */
@Composable
private fun ColorRow(label: String, swatches: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) {
    val palette = LocalPalette.current
    val all = if (swatches.any { it.second.equals(selected, ignoreCase = true) }) swatches else swatches + ("Özel" to selected)
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = palette.content, fontSize = 15.sp, modifier = Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            all.forEach { (name, hex) ->
                val isSelected = hex.equals(selected, ignoreCase = true)
                val rgb = normalizeHexColor(hex)?.substring(1)?.toLong(16) ?: 0L
                Box(
                    Modifier.size(26.dp).clip(CircleShape).background(Color(0xFF000000 or rgb))
                        .border(if (isSelected) 3.dp else 1.dp, if (isSelected) palette.accent else palette.content.copy(alpha = 0.3f), CircleShape)
                        .clickable { onSelect(hex) }
                        .semantics { contentDescription = name },
                )
            }
        }
    }
}

@Composable
private fun Stepper(label: String, value: Int, range: IntRange, onChange: (Int) -> Unit) {
    val palette = LocalPalette.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = palette.content, fontSize = 15.sp, modifier = Modifier.weight(1f))
        PillButton("−", { if (value > range.first) onChange(value - 1) })
        Text(value.toString(), color = palette.content, fontSize = 15.sp, modifier = Modifier.width(40.dp).padding(horizontal = 8.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        PillButton("+", { if (value < range.last) onChange(value + 1) })
    }
}

@Composable
private fun Segmented(label: String, options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    val palette = LocalPalette.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = palette.content, fontSize = 15.sp, modifier = Modifier.weight(1f))
        Row(Modifier.clip(RoundedCornerShape(14.dp)).background(palette.content.copy(alpha = 0.08f)).padding(3.dp)) {
            options.forEachIndexed { i, option ->
                Text(
                    option,
                    color = if (i == selected) palette.content else palette.secondary,
                    fontSize = 13.sp,
                    fontWeight = if (i == selected) FontWeight.SemiBold else FontWeight.Normal,
                    modifier = Modifier.clip(RoundedCornerShape(11.dp))
                        .background(if (i == selected) palette.content.copy(alpha = 0.16f) else Color.Transparent)
                        .clickable { onSelect(i) }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun PillButton(text: String, onClick: () -> Unit, destructive: Boolean = false) {
    val palette = LocalPalette.current
    Text(
        text,
        color = if (destructive) Color(0xFFFF453A) else palette.accent,
        fontSize = 14.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(palette.content.copy(alpha = 0.08f)).clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}
