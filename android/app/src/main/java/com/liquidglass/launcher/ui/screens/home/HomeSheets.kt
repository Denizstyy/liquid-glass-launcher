package com.liquidglass.launcher.ui.screens.home

import com.liquidglass.launcher.model.FolderItem
import kotlinx.coroutines.delay
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.dismiss
import com.liquidglass.launcher.ui.components.NotificationButtons
import com.liquidglass.launcher.data.notifications.NotificationButton
import com.liquidglass.launcher.model.AppCategory
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.selectable
import java.util.Locale
import java.time.format.DateTimeFormatter
import java.time.ZoneId
import com.liquidglass.launcher.model.isWidget
import com.liquidglass.launcher.model.HomePage
import com.liquidglass.launcher.data.backup.LocalBackup
import com.liquidglass.launcher.data.notifications.LockNotification
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.runtime.key
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.text.input.maxLengthTrim
import com.liquidglass.launcher.model.LauncherSettings
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.liquidglass.launcher.data.apps.AppShortcut
import com.liquidglass.launcher.model.AppInfo
import com.liquidglass.launcher.model.GridConfig
import com.liquidglass.launcher.model.LauncherLayout
import com.liquidglass.launcher.ui.components.GlassActionRow
import com.liquidglass.launcher.ui.components.GlassGlyph
import com.liquidglass.launcher.ui.components.glassTapTarget
import com.liquidglass.launcher.model.HomeItem
import com.liquidglass.launcher.ui.components.AppIconImage
import android.os.Build
import com.liquidglass.launcher.ui.components.GlassPillButton
import com.liquidglass.launcher.ui.components.GlassSwitchRow
import com.liquidglass.launcher.model.WorldCity
import com.liquidglass.launcher.ui.components.Glyph
import com.liquidglass.launcher.ui.glass.GlassSurface
import com.liquidglass.launcher.ui.theme.LocalGlassStyle

/** Centered glass alert container; tapping outside dismisses. */
@Composable
fun GlassAlert(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures { onDismiss() } },
        contentAlignment = Alignment.Center,
    ) {
        GlassSurface(
            modifier = Modifier
                // Tells a screen reader that something opened, and gives it the way out.
                .semantics {
                    paneTitle = "Pencere"
                    isTraversalGroup = true
                    dismiss("Kapat") { onDismiss(); true }
                }
                .safeDrawingPadding()
                .padding(28.dp)
                .widthIn(max = 360.dp)
                .fillMaxWidth()
                .pointerInput(Unit) { detectTapGestures { } },
            shape = RoundedCornerShape(32.dp),
            borderHighlightWidth = 1.2.dp,
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                content()
            }
        }
    }
}

@Composable
fun RemovalSheet(
    item: HomeItem?,
    apps: Map<String, AppInfo>,
    onRemoveFromHome: () -> Unit,
    onUninstall: (AppInfo) -> Unit,
    onDismiss: () -> Unit,
) {
    val style = LocalGlassStyle.current
    GlassAlert(onDismiss) {
        val app = (item as? HomeItem.App)?.let { apps[it.appKey] }
        val (title, message, removeLabel) = when (item) {
            is HomeItem.App -> Triple(
                "“${app?.label ?: "Uygulama"}” kaldırılsın mı?",
                "Ana ekrandan kaldırmak uygulamayı Uygulama Kütüphanesi'nde tutar.",
                "Ana Ekrandan Kaldır",
            )
            is HomeItem.Folder -> Triple(
                "“${item.folder.name}” klasörü kaldırılsın mı?",
                "İçindeki uygulamalar Uygulama Kütüphanesi'nde kalmaya devam eder.",
                "Klasörü Kaldır",
            )
            is HomeItem.Shortcut -> Triple("“${item.label}” kısayolu kaldırılsın mı?", "Uygulaması yerinde kalır.", "Kısayolu Kaldır")
            is HomeItem.BuiltInWidget -> Triple("“${item.type.displayName}” widget'ı kaldırılsın mı?", null, "Widget'ı Kaldır")
            is HomeItem.AndroidWidget -> Triple("Widget kaldırılsın mı?", null, "Widget'ı Kaldır")
            is HomeItem.WidgetStack -> Triple("Widget yığını kaldırılsın mı?", "İçindeki ${item.widgets.size} widget da kalkar.", "Yığını Kaldır")
            null -> Triple("Öğe bulunamadı", null, "Tamam")
        }
        if (app != null) AppIconImage(app, 56.dp)
        Text(title, style = MaterialTheme.typography.titleMedium, color = style.content, textAlign = TextAlign.Center)
        if (message != null) {
            Text(message, style = MaterialTheme.typography.bodyMedium, color = style.secondaryContent, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(6.dp))
        if (app != null && !app.isSystemApp) {
            GlassPillButton(onClick = { onUninstall(app) }, text = "Uygulamayı Sil", glyph = Glyph.Trash, destructive = true, modifier = Modifier.fillMaxWidth())
        }
        if (item != null) {
            GlassPillButton(onClick = onRemoveFromHome, text = removeLabel, glyph = Glyph.Minus, modifier = Modifier.fillMaxWidth())
        }
        GlassPillButton(onClick = onDismiss, text = "Vazgeç", modifier = Modifier.fillMaxWidth())
    }
}

@Composable
fun ConfirmSheet(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = true,
) {
    val style = LocalGlassStyle.current
    GlassAlert(onDismiss) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = style.content, textAlign = TextAlign.Center)
        Text(message, style = MaterialTheme.typography.bodyMedium, color = style.secondaryContent, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        GlassPillButton(onClick = onConfirm, text = confirmLabel, accent = !destructive, destructive = destructive, modifier = Modifier.fillMaxWidth())
        GlassPillButton(onClick = onDismiss, text = "Vazgeç", modifier = Modifier.fillMaxWidth())
    }
}

@Composable
fun WorldCitiesSheet(shown: List<String>, onToggle: (WorldCity) -> Unit, onDismiss: () -> Unit) {
    val style = LocalGlassStyle.current
    // The chosen ones first; they stay put while the sheet is open.
    val cities = remember { WorldCity.entries.sortedByDescending { it.name in shown } }
    val full = shown.size >= WorldCity.MAX_SHOWN
    GlassAlert(onDismiss) {
        Text("Dünya saati", style = MaterialTheme.typography.titleMedium, color = style.content, textAlign = TextAlign.Center)
        Text(
            if (full) "Dört şehir seçili. Başkasını eklemek için önce birini çıkar." else "En çok dört şehir seçebilirsin.",
            style = MaterialTheme.typography.bodyMedium,
            color = style.secondaryContent,
            textAlign = TextAlign.Center,
        )
        Column(Modifier.fillMaxWidth()) {
            cities.forEach { city ->
                GlassSwitchRow(city.displayName, checked = city.name in shown, onCheckedChange = { onToggle(city) })
            }
        }
        GlassPillButton(onClick = onDismiss, text = "Bitti", accent = true, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
fun ReplySheet(ask: Overlay.Reply, onSend: (String) -> Unit, onDismiss: () -> Unit) {
    val style = LocalGlassStyle.current
    val text = rememberTextFieldState()
    val focus = remember { FocusRequester() }
    LaunchedEffect(ask) { focus.requestFocus() }
    GlassAlert(onDismiss) {
        Text(ask.to, style = MaterialTheme.typography.titleMedium, color = style.content, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (ask.message.isNotBlank()) {
            Text(ask.message, style = MaterialTheme.typography.bodySmall, color = style.secondaryContent, textAlign = TextAlign.Center, maxLines = 4, overflow = TextOverflow.Ellipsis)
        }
        BasicTextField(
            state = text,
            lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 5),
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = style.content),
            cursorBrush = SolidColor(style.accent),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(style.content.copy(alpha = 0.10f))
                .padding(horizontal = 14.dp, vertical = 14.dp)
                .focusRequester(focus)
                .semantics { contentDescription = "Yanıt" },
        )
        GlassPillButton(onClick = { onSend(text.text.toString()) }, text = "Gönder", accent = true, modifier = Modifier.fillMaxWidth())
        GlassPillButton(onClick = onDismiss, text = "Vazgeç", modifier = Modifier.fillMaxWidth())
    }
}

@Composable
fun RenameAppSheet(app: AppInfo, onRename: (String) -> Unit, onDismiss: () -> Unit) {
    val style = LocalGlassStyle.current
    val name = rememberTextFieldState(app.label)
    val focus = remember { FocusRequester() }
    LaunchedEffect(app.key) { focus.requestFocus() }
    GlassAlert(onDismiss) {
        AppIconImage(app, 56.dp)
        Text("Yeniden adlandır", style = MaterialTheme.typography.titleMedium, color = style.content, textAlign = TextAlign.Center)
        BasicTextField(
            state = name,
            lineLimits = TextFieldLineLimits.SingleLine,
            inputTransformation = InputTransformation.maxLengthTrim(LauncherSettings.MAX_APP_NAME),
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = style.content, textAlign = TextAlign.Center),
            cursorBrush = SolidColor(style.accent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            onKeyboardAction = { onRename(name.text.toString()) },
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(style.content.copy(alpha = 0.10f))
                .padding(horizontal = 14.dp, vertical = 14.dp)
                .focusRequester(focus)
                .semantics { contentDescription = "Uygulamanın adı" },
        )
        Text("Yalnızca Liquid Glass'ta görünen ad değişir.", style = MaterialTheme.typography.bodySmall, color = style.secondaryContent, textAlign = TextAlign.Center)
        GlassPillButton(onClick = { onRename(name.text.toString()) }, text = "Kaydet", accent = true, modifier = Modifier.fillMaxWidth())
        if (app.label != app.ownLabel) {
            GlassPillButton(onClick = { onRename("") }, text = "Kendi adına dön: ${app.ownLabel}", modifier = Modifier.fillMaxWidth())
        }
        GlassPillButton(onClick = onDismiss, text = "Vazgeç", modifier = Modifier.fillMaxWidth())
    }
}

/** Where the App Library shows the app; [isOwnChoice] when the user put it there. */
@Composable
fun CategorySheet(app: AppInfo, isOwnChoice: Boolean, onChoose: (AppCategory?) -> Unit, onDismiss: () -> Unit) {
    val style = LocalGlassStyle.current
    GlassAlert(onDismiss) {
        AppIconImage(app, 56.dp)
        Text("“${app.label}” hangi kategoride dursun?", style = MaterialTheme.typography.titleMedium, color = style.content, textAlign = TextAlign.Center)
        Column(Modifier.fillMaxWidth().selectableGroup()) {
            AppCategory.entries.forEach { category ->
                val chosen = category == app.category
                Row(
                    Modifier
                        .fillMaxWidth()
                        .selectable(selected = chosen, role = Role.RadioButton) { onChoose(category) }
                        .padding(horizontal = 18.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(category.displayName, style = MaterialTheme.typography.bodyLarge, color = style.content, modifier = Modifier.weight(1f))
                    if (chosen) GlassGlyph(Glyph.Check, style.accent, size = 18.dp)
                }
            }
        }
        if (isOwnChoice) GlassPillButton(onClick = { onChoose(null) }, text = "Kendi kategorisine dön", modifier = Modifier.fillMaxWidth())
        GlassPillButton(onClick = onDismiss, text = "Vazgeç", modifier = Modifier.fillMaxWidth())
    }
}

@Composable
fun HiddenAppsSheet(apps: List<AppInfo>, onShow: (AppInfo) -> Unit, onDismiss: () -> Unit) = AppsSheet(
    title = "Gizli uygulamalar",
    about = if (apps.isEmpty()) {
        "Gizli uygulama yok. Gizlemek için bir uygulamaya uzun bas, Kişiselleştir'i ve Gizle'yi seç."
    } else {
        "Kütüphane'de ve aramada görünmezler. Bu bir kilit değildir: telefonun ayarlarında ve bildirimlerde görünmeye devam ederler."
    },
    apps = apps,
    button = "Göster",
    describe = { "${it.label} uygulamasını göster" },
    onButton = onShow,
    onDismiss = onDismiss,
)

/** Which apps something holds for, such as the questions of the focus mode. */
@Composable
fun ChosenAppsSheet(title: String, apps: List<AppInfo>, chosen: List<String>, onToggle: (AppInfo) -> Unit, onDismiss: () -> Unit) {
    val style = LocalGlassStyle.current
    // The chosen ones first; nothing moves while the sheet is open.
    val shown = remember { apps.sortedByDescending { it.key in chosen } }
    GlassAlert(onDismiss) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = style.content, textAlign = TextAlign.Center)
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
            items(shown, key = { it.key }) { app -> GlassSwitchRow(app.label, checked = app.key in chosen, onCheckedChange = { onToggle(app) }) }
        }
        GlassPillButton(onClick = onDismiss, text = "Bitti", accent = true, modifier = Modifier.fillMaxWidth())
    }
}

/** Nothing goes into the folder before "Ekle". */
@Composable
fun FolderAppsSheet(folder: FolderItem, apps: List<AppInfo>, onAdd: (List<String>) -> Unit, onDismiss: () -> Unit) {
    val style = LocalGlassStyle.current
    val others = remember { apps.filterNot { it.key in folder.appKeys } }
    var chosen by remember { mutableStateOf(emptyList<String>()) }
    GlassAlert(onDismiss) {
        Text("“${folder.name}” klasörüne ekle", style = MaterialTheme.typography.titleMedium, color = style.content, textAlign = TextAlign.Center)
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
            items(others, key = { it.key }) { app ->
                GlassSwitchRow(app.label, checked = app.key in chosen, onCheckedChange = { on -> chosen = if (on) chosen + app.key else chosen - app.key })
            }
        }
        GlassPillButton(
            onClick = { onAdd(chosen) },
            text = if (chosen.isEmpty()) "Vazgeç" else "Ekle (${chosen.size})",
            accent = chosen.isNotEmpty(),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** In the way of an app that distracts, for a few seconds at least. */
@Composable
fun FocusAskSheet(ask: Overlay.FocusAsk, onOpen: () -> Unit, onDismiss: () -> Unit) {
    val style = LocalGlassStyle.current
    var left by remember(ask) { mutableIntStateOf(FOCUS_WAIT_S) }
    LaunchedEffect(ask) {
        while (left > 0) {
            delay(1000)
            left--
        }
    }
    GlassAlert(onDismiss) {
        Text(ask.why, style = MaterialTheme.typography.titleMedium, color = style.content, textAlign = TextAlign.Center)
        Text("${ask.app} şimdi gerçekten gerekli mi?", style = MaterialTheme.typography.bodyMedium, color = style.secondaryContent, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        GlassPillButton(onClick = onDismiss, text = "Vazgeç", accent = true, modifier = Modifier.fillMaxWidth())
        GlassPillButton(onClick = { if (left == 0) onOpen() }, text = if (left > 0) "Yine de aç ($left)" else "Yine de aç", modifier = Modifier.fillMaxWidth())
    }
}

private const val FOCUS_WAIT_S = 5

@Composable
fun LockedAppsSheet(apps: List<AppInfo>, onUnlock: (AppInfo) -> Unit, onDismiss: () -> Unit) = AppsSheet(
    title = "Kilitli uygulamalar",
    about = if (apps.isEmpty()) {
        "Kilitli uygulama yok. Kilitlemek için bir uygulamaya uzun bas, Kişiselleştir'i ve Kilitle'yi seç."
    } else {
        "Buradan açılırken telefonun ekran kilidini sorarlar, kilit ekranında bildirimlerinin içeriği görünmez. Son uygulamalardan ve bildirimlerden sormadan açılırlar."
    },
    apps = apps,
    button = "Kilidi kaldır",
    describe = { "${it.label} uygulamasının kilidini kaldır" },
    onButton = onUnlock,
    onDismiss = onDismiss,
)

/** Apps with one thing to do to each. */
@Composable
private fun AppsSheet(
    title: String,
    about: String,
    apps: List<AppInfo>,
    button: String,
    describe: (AppInfo) -> String,
    onButton: (AppInfo) -> Unit,
    onDismiss: () -> Unit,
) {
    val style = LocalGlassStyle.current
    GlassAlert(onDismiss) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = style.content, textAlign = TextAlign.Center)
        Text(
            about,
            style = MaterialTheme.typography.bodyMedium,
            color = style.secondaryContent,
            textAlign = TextAlign.Center,
        )
        apps.forEach { app ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                AppIconImage(app, 40.dp)
                Text(
                    app.label,
                    style = MaterialTheme.typography.bodyLarge,
                    color = style.content,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                )
                GlassPillButton(onClick = { onButton(app) }, text = button, contentDescription = describe(app))
            }
        }
        GlassPillButton(onClick = onDismiss, text = "Bitti", accent = true, modifier = Modifier.fillMaxWidth())
    }
}

private val BACKUP_TIME = DateTimeFormatter.ofPattern("d MMMM EEEE HH:mm", Locale.forLanguageTag("tr"))

@Composable
fun LocalBackupsSheet(list: List<LocalBackup>, onPick: (LocalBackup) -> Unit, onDismiss: () -> Unit) {
    val style = LocalGlassStyle.current
    GlassAlert(onDismiss) {
        Text("Önceki ana ekranlar", style = MaterialTheme.typography.titleMedium, color = style.content, textAlign = TextAlign.Center)
        Text(
            if (list.isEmpty()) {
                "Henüz kayıt yok. Ana ekranın değiştikçe günde bir kez, sıfırlamadan önce de her zaman saklanır."
            } else {
                "Geri dönmek istediğin ana ekranı seç. Değiştirmeden önce sorulur."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = style.secondaryContent,
            textAlign = TextAlign.Center,
        )
        list.forEach { backup ->
            Column(Modifier.fillMaxWidth().glassTapTarget { onPick(backup) }.padding(horizontal = 6.dp, vertical = 8.dp)) {
                Text(backup.at.atZone(ZoneId.systemDefault()).format(BACKUP_TIME), style = MaterialTheme.typography.bodyLarge, color = style.content)
                Text("${backup.pages} sayfa, ${backup.items} öğe", style = MaterialTheme.typography.bodySmall, color = style.secondaryContent)
            }
        }
        GlassPillButton(onClick = onDismiss, text = "Kapat", modifier = Modifier.fillMaxWidth())
    }
}

/** The home pages in small, to put them in another order. */
@Composable
fun PagesSheet(
    layout: LauncherLayout,
    grid: GridConfig,
    onMove: (from: Int, to: Int) -> Unit,
    onTidy: (index: Int, byName: Boolean) -> Unit,
    onFolders: (index: Int) -> Unit,
    onUndo: (List<HomePage>) -> Unit,
    onDismiss: () -> Unit,
) {
    val before = remember { layout.pages }
    val style = LocalGlassStyle.current
    // The empty page at the end is only there to drop things on.
    val last = layout.pages.indexOfLast { it.items.isNotEmpty() }
    GlassAlert(onDismiss) {
        Text("Sayfalar", style = MaterialTheme.typography.titleMedium, color = style.content, textAlign = TextAlign.Center)
        for (index in 0..last) {
            val page = layout.pages[index]
            key(page.id) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PageMiniature(page, grid)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("${index + 1}. sayfa · ${page.items.size} öğe", style = MaterialTheme.typography.bodyMedium, color = style.content)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (index > 0) GlassPillButton(onClick = { onMove(index, index - 1) }, glyph = Glyph.Up, contentDescription = "${index + 1}. sayfayı öne al")
                            if (index < last) GlassPillButton(onClick = { onMove(index, index + 1) }, glyph = Glyph.Down, contentDescription = "${index + 1}. sayfayı geri al")
                            if (page.items.count { !it.isWidget } > 1) {
                                GlassPillButton(onClick = { onTidy(index, false) }, text = "Topla", contentDescription = "${index + 1}. sayfadaki boşlukları kapat")
                                GlassPillButton(onClick = { onTidy(index, true) }, text = "A-Z", contentDescription = "${index + 1}. sayfayı ada göre sırala")
                            }
                            if (page.items.count { it is HomeItem.App } > 1) {
                                GlassPillButton(onClick = { onFolders(index) }, text = "Klasörle", contentDescription = "${index + 1}. sayfadaki uygulamaları kategorilerine göre klasörle")
                            }
                        }
                    }
                }
            }
        }
        if (layout.pages != before) GlassPillButton(onClick = { onUndo(before) }, text = "Değişiklikleri geri al", modifier = Modifier.fillMaxWidth())
        GlassPillButton(onClick = onDismiss, text = "Bitti", accent = true, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun PageMiniature(page: HomePage, grid: GridConfig) {
    val style = LocalGlassStyle.current
    Canvas(Modifier.size(width = 48.dp, height = 72.dp).clip(RoundedCornerShape(9.dp)).background(style.content.copy(alpha = 0.10f)).padding(4.dp)) {
        val w = size.width / grid.columns
        val h = size.height / grid.rows
        val gap = 1.dp.toPx()
        for (item in page.items) {
            drawRoundRect(
                color = style.content.copy(alpha = if (item.isWidget) 0.35f else 0.7f),
                topLeft = Offset(item.x * w + gap, item.y * h + gap),
                size = Size(item.spanX * w - gap * 2, item.spanY * h - gap * 2),
                cornerRadius = CornerRadius(2.dp.toPx()),
            )
        }
    }
}

/** Shown before Android's own accessibility screen, which says little about why. */
val SCREEN_LOCK_ACCESS_TEXT: String = "Android, bir uygulamanın ekranı kilitlemesine yalnızca erişilebilirlik hizmeti olarak izin verir. " +
    "Liquid Glass bu izni yalnızca ekranı kilitlemek için kullanır: ekrandakileri okumaz, yazdıklarını görmez. " +
    "Parmak izi ve yüz ile açma çalışmaya devam eder.\n\n" +
    "Açılan ekranda “Liquid Glass: çift dokunup kilitleme” hizmetini aç." +
    (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        " Gri görünüyorsa: telefonun Ayarlar › Uygulamalar › Liquid Glass › ⋮ › “Kısıtlanmış ayarlara izin ver”."
    } else {
        ""
    }) +
    "\n\nBazı banka uygulamaları açık erişilebilirlik hizmetleri için uyarı gösterebilir; istediğin an kapatabilirsin."

/** Where an app is on the home screen, as far as its menu has to know. */
data class AppPlace(
    /** Anywhere on the home screen, folders included. */
    val onHome: Boolean = false,
    /** The menu was opened on its own icon there. */
    val heldOnHome: Boolean = false,
    val inDock: Boolean = false,
    val inFolder: Boolean = false,
    val dockHasRoom: Boolean = false,
    /** The home screen is locked: nothing on it moves or goes. */
    val locked: Boolean = false,
    /** The app opens only with the phone's screen lock. */
    val appLocked: Boolean = false,
)

fun appPlace(layout: LauncherLayout, menu: Overlay.AppActions, grid: GridConfig, locked: Boolean = false): AppPlace = AppPlace(
    onHome = menu.appKey in LayoutEngine.keysOnHome(layout),
    heldOnHome = menu.itemId != null || menu.folderId != null,
    inDock = layout.dock.any { it.id == menu.itemId },
    inFolder = menu.folderId != null,
    dockHasRoom = layout.dock.size < grid.dockCapacity,
    locked = locked,
)

interface AppActions {
    fun open()
    fun openShortcut(shortcut: AppShortcut)
    fun pinShortcut(shortcut: AppShortcut)
    fun openNotification(key: String)
    fun clearNotification(key: String)
    fun pressButton(notification: LockNotification, button: NotificationButton)
    fun addToHome()
    fun addToDock()
    fun moveOffDock()
    fun takeOutOfFolder()
    fun removeFromHome()
    fun editHome()
    fun rename()
    fun changeIcon()
    fun changeCategory()
    fun hide()
    fun lock()
    fun unlock()
    fun widgets()
    fun appDetails()
    fun uninstall()
    fun dismiss()
}

/** The menu of an app: its own shortcuts first, then what the launcher can do with it. */
@Composable
fun AppActionsSheet(app: AppInfo?, place: AppPlace, notifications: List<LockNotification>, shortcuts: List<AppShortcut>, hasWidgets: Boolean, actions: AppActions) {
    val style = LocalGlassStyle.current
    GlassAlert(actions::dismiss) {
        if (app == null) {
            Text("Uygulama bulunamadı", style = MaterialTheme.typography.titleMedium, color = style.content, textAlign = TextAlign.Center)
            GlassPillButton(onClick = actions::dismiss, text = "Tamam", modifier = Modifier.fillMaxWidth())
            return@GlassAlert
        }
        // Seldom wanted, and too many to show at once above an app's own shortcuts.
        var making by remember(app.key) { mutableStateOf(false) }
        AppIconImage(app, 56.dp)
        Text(app.label, style = MaterialTheme.typography.titleMedium, color = style.content, textAlign = TextAlign.Center)
        if (app.user != 0L) {
            Text(
                if (app.copyNumber > 0) "Uygulamanın ayrı hesaplı kopyası" else "Telefonun öteki profilinden",
                style = MaterialTheme.typography.bodySmall,
                color = style.secondaryContent,
                textAlign = TextAlign.Center,
            )
        }
        Column {
            notifications.take(SHOWN_NOTIFICATIONS).forEach { NotificationRow(it, onOpen = { actions.openNotification(it.key) }, onClear = { actions.clearNotification(it.key) }, onPress = { button -> actions.pressButton(it, button) }) }
            if (notifications.isNotEmpty()) MenuDivider()
            shortcuts.forEach { shortcut -> ShortcutRow(shortcut, onClick = { actions.openShortcut(shortcut) }, onPin = { actions.pinShortcut(shortcut) }.takeUnless { place.locked || app.user != 0L }) }
            if (shortcuts.isNotEmpty()) {
                MenuDivider()
            }
            if (!place.heldOnHome) GlassActionRow("Aç", actions::open, glyph = Glyph.Play)
            if (!place.onHome) GlassActionRow("Ana Ekrana Ekle", actions::addToHome, glyph = Glyph.Plus)
            if (place.dockHasRoom && !place.inDock && !(place.locked && place.heldOnHome) && (place.heldOnHome || !place.onHome)) {
                GlassActionRow("Dock'a Ekle", actions::addToDock, glyph = Glyph.Plus)
            }
            if (place.inDock && !place.locked) GlassActionRow("Dock'tan Sayfaya Taşı", actions::moveOffDock, glyph = Glyph.Home)
            if (place.inFolder && !place.locked) GlassActionRow("Klasörden Çıkar", actions::takeOutOfFolder, glyph = Glyph.Minus)
            if (place.heldOnHome && !place.inFolder && !place.locked) GlassActionRow("Ana Ekrandan Kaldır", actions::removeFromHome, glyph = Glyph.Minus)
            if (place.heldOnHome && !place.locked) GlassActionRow("Ana Ekranı Düzenle", actions::editHome, glyph = Glyph.Grid)
            if (hasWidgets && !place.locked) GlassActionRow("Widget'ları", actions::widgets, glyph = Glyph.Widget)
            if (!making) {
                GlassActionRow("Kişiselleştir", { making = true }, glyph = Glyph.Pencil)
            } else {
                GlassActionRow("Yeniden Adlandır", actions::rename, glyph = Glyph.Pencil)
                GlassActionRow("İkonu Değiştir", actions::changeIcon, glyph = Glyph.Wallpaper)
                GlassActionRow("Kategorisini Değiştir", actions::changeCategory, glyph = Glyph.Widget)
                GlassActionRow("Gizle", actions::hide, glyph = Glyph.Hidden)
                if (place.appLocked) {
                    GlassActionRow("Kilidini Kaldır", actions::unlock, glyph = Glyph.LockOpen)
                } else {
                    GlassActionRow("Kilitle", actions::lock, glyph = Glyph.LockClosed)
                }
            }
            GlassActionRow("Uygulama Bilgisi", actions::appDetails, glyph = Glyph.List)
            if (!app.isSystemApp) GlassActionRow("Uygulamayı Sil", actions::uninstall, glyph = Glyph.Trash, destructive = true)
        }
        GlassPillButton(onClick = actions::dismiss, text = "Vazgeç", modifier = Modifier.fillMaxWidth())
    }
}

private const val SHOWN_NOTIFICATIONS = 3

@Composable
private fun MenuDivider() =
    Spacer(Modifier.padding(horizontal = 18.dp, vertical = 4.dp).fillMaxWidth().height(1.dp).background(LocalGlassStyle.current.content.copy(alpha = 0.14f)))

@Composable
private fun NotificationRow(notification: LockNotification, onOpen: () -> Unit, onClear: () -> Unit, onPress: (NotificationButton) -> Unit) = Column {
    val style = LocalGlassStyle.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).glassTapTarget(onOpen).padding(horizontal = 18.dp, vertical = 8.dp)) {
            if (notification.title.isNotBlank()) {
                Text(notification.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = style.content, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (notification.text.isNotBlank()) {
                Text(notification.text, style = MaterialTheme.typography.bodySmall, color = style.secondaryContent, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        Box(
            Modifier.size(44.dp).glassTapTarget(onClear).semantics { contentDescription = "${notification.title.ifBlank { notification.text }} bildirimini temizle" },
            contentAlignment = Alignment.Center,
        ) { GlassGlyph(Glyph.Close, style.secondaryContent, size = 14.dp) }
    }
    NotificationButtons(notification.buttons, onPress, Modifier.padding(horizontal = 18.dp))
}

@Composable
internal fun ShortcutRow(shortcut: AppShortcut, onClick: () -> Unit, onPin: (() -> Unit)? = null, showApp: Boolean = false) {
    val style = LocalGlassStyle.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(
            modifier = Modifier
                .weight(1f)
                .glassTapTarget(onClick)
                .padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (shortcut.icon != null) {
                Image(shortcut.icon, contentDescription = null, modifier = Modifier.size(26.dp).clip(CircleShape))
            } else {
                GlassGlyph(Glyph.Bolt, style.content, size = 26.dp)
            }
            Spacer(Modifier.width(8.dp))
            Text(shortcut.label, Modifier.weight(1f, fill = showApp), style = MaterialTheme.typography.bodyLarge, color = style.content, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (showApp && shortcut.app != null) {
                Text(shortcut.app.label, Modifier.padding(start = 12.dp).widthIn(max = 130.dp), style = MaterialTheme.typography.bodyMedium, color = style.secondaryContent, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (onPin != null) {
            Box(
                Modifier
                    .size(44.dp)
                    .glassTapTarget(onPin)
                    .semantics { contentDescription = "${shortcut.label} kısayolunu ana ekrana ekle" },
                contentAlignment = Alignment.Center,
            ) { GlassGlyph(Glyph.Plus, style.secondaryContent, size = 18.dp) }
        }
    }
}
