package com.liquidglass.desktop.ui.shell

import com.liquidglass.desktop.ui.LocalMotion
import com.liquidglass.desktop.ui.bouncy
import com.liquidglass.desktop.model.MotionLevel
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liquidglass.desktop.model.BatteryStatus
import com.liquidglass.desktop.model.MediaInfo
import com.liquidglass.desktop.state.PanelEntry
import com.liquidglass.desktop.state.PowerAction
import com.liquidglass.desktop.state.ShellUiState
import com.liquidglass.desktop.system.NetworkStatus
import com.liquidglass.desktop.dock.Drive
import com.liquidglass.desktop.model.DesktopAction
import com.liquidglass.desktop.tray.TrayItem
import com.liquidglass.desktop.tray.TrayMenuEntry
import com.liquidglass.desktop.ui.Glyph
import com.liquidglass.desktop.ui.GlyphIcon
import com.liquidglass.desktop.ui.LocalPalette
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle

/** False when popups are opaque rectangles (no compositor): then corners must stay square. */
val LocalPopupRounded = androidx.compose.runtime.compositionLocalOf { true }

/** Popup card: frosted, opaque enough to read over any window behind it. */
@Composable
fun PopupCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(if (LocalPopupRounded.current) 18.dp else 0.dp)
    val motion = LocalMotion.current
    // Popups grow out of the panel: scale up from the bottom edge with a little overshoot.
    val enter = remember { androidx.compose.animation.core.Animatable(if (motion == MotionLevel.REDUCED) 1f else 0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, bouncy(motion)) }
    Column(
        modifier
            .fillMaxSize()
            .graphicsLayer {
                val p = enter.value
                alpha = p.coerceIn(0f, 1f)
                val sc = 0.9f + 0.1f * p
                scaleX = sc
                scaleY = sc
                translationY = (1f - p) * 14.dp.toPx()
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f)
            }
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(palette.tint.copy(alpha = 0.97f), palette.tint.copy(alpha = 0.93f)),
                ),
            )
            .background(Brush.verticalGradient(0f to palette.highlight, 0.3f to Color.Transparent))
            .border(1.dp, palette.rimStrong.copy(alpha = palette.rimStrong.alpha * 0.6f), shape)
            .padding(14.dp),
        content = content,
    )
}

@Composable
fun MenuRow(
    text: String, glyph: Glyph?, onClick: () -> Unit, danger: Boolean = false, enabled: Boolean = true,
    leading: (@Composable () -> Unit)? = null, trailing: (@Composable () -> Unit)? = null,
) {
    val palette = LocalPalette.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val color = when {
        !enabled -> palette.secondary.copy(alpha = 0.55f)
        danger -> Color(0xFFFF6B60)
        else -> palette.content
    }
    val hover by androidx.compose.animation.core.animateFloatAsState(if (hovered && enabled) 1f else 0f, androidx.compose.animation.core.tween(140), label = "menuHover")
    val nudge by androidx.compose.animation.core.animateFloatAsState(if (hovered && enabled && LocalMotion.current == MotionLevel.RICH) 1f else 0f, bouncy(LocalMotion.current), label = "menuNudge")
    Row(
        Modifier
            .fillMaxWidth()
            .height(38.dp)
            .graphicsLayer { translationX = nudge * 3.dp.toPx() }
            .clip(RoundedCornerShape(10.dp))
            .background(palette.selection.copy(alpha = 0.5f * hover))
            .hoverable(interaction)
            .mouseClicks(onPrimary = { if (enabled) onClick() })
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (leading != null) leading() else if (glyph != null) GlyphIcon(glyph, color, size = 16.dp) else Spacer(Modifier.width(16.dp))
        Text(text, color = color, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        trailing?.invoke()
    }
}

@Composable
private fun RoundButton(glyph: Glyph, @Suppress("UNUSED_PARAMETER") label: String, active: Boolean = false, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Box(
        Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(
                when {
                    active -> palette.accent
                    hovered -> palette.content.copy(alpha = 0.2f)
                    else -> palette.content.copy(alpha = 0.1f)
                },
            )
            .hoverable(interaction)
            .mouseClicks(onPrimary = onClick),
        contentAlignment = Alignment.Center,
    ) {
        GlyphIcon(glyph, if (active) Color.White else palette.content, size = 17.dp)
    }
}

interface QuickSettingsActions {
    fun setVolume(percent: Int)
    fun toggleMute()
    fun setBrightness(percent: Int)
    fun setWifi(enabled: Boolean)
    fun openSettings()
    fun openPower()
    fun mediaPlayPause()
    fun mediaNext()
    fun mediaPrevious()
}

@Composable
fun QuickSettingsContent(state: ShellUiState, battery: BatteryStatus?, media: MediaInfo?, actions: QuickSettingsActions) {
    val palette = LocalPalette.current
    PopupCard {
        // Network
        val net = state.network
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val wifiOn = net?.wifiEnabled
            RoundButton(networkGlyph(net), "Ağ", active = net?.kind != NetworkStatus.Kind.NONE && net != null) {
                if (state.wifiToggle && wifiOn != null) actions.setWifi(!wifiOn)
            }
            Column(Modifier.weight(1f)) {
                Text(
                    when (net?.kind) {
                        NetworkStatus.Kind.WIFI -> net.name ?: "Kablosuz ağa bağlı"
                        NetworkStatus.Kind.WIRED -> net.name ?: "Kablolu ağa bağlı"
                        else -> "Bağlantı yok"
                    },
                    color = palette.content, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                val detail = when {
                    net?.kind == NetworkStatus.Kind.WIFI && net.signal != null -> "Sinyal %${net.signal}"
                    state.wifiToggle && net?.wifiEnabled == false -> "Wi-Fi kapalı, açmak için dokun"
                    state.wifiToggle && net?.wifiEnabled == true && net.kind != NetworkStatus.Kind.WIFI -> "Wi-Fi açık"
                    else -> null
                }
                if (detail != null) Text(detail, color = palette.secondary, fontSize = 12.sp)
            }
        }
        Spacer(Modifier.height(14.dp))
        // Volume
        val vol = state.volume
        if (vol != null) {
            SliderRow(
                glyph = if (vol.muted || vol.percent == 0) Glyph.Mute else Glyph.Volume,
                label = if (vol.muted) "Sessiz" else "Ses %${vol.percent}",
                value = vol.percent.coerceAtMost(100),
                onGlyph = actions::toggleMute,
                onChange = actions::setVolume,
            )
        } else {
            Text("Ses denetimi bulunamadı (wpctl veya pactl gerekir)", color = palette.secondary, fontSize = 12.sp)
        }
        val bright = state.brightness
        if (bright != null) {
            Spacer(Modifier.height(6.dp))
            SliderRow(Glyph.Sun, "Parlaklık %$bright", bright, onGlyph = {}, onChange = actions::setBrightness, enabled = state.brightnessSettable)
        }
        if (media != null) {
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(palette.content.copy(alpha = 0.07f)).padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(media.title, color = palette.content, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (media.artist.isNotBlank()) Text(media.artist, color = palette.secondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                for ((g, a) in listOf(Glyph.Previous to actions::mediaPrevious, (if (media.playing) Glyph.Pause else Glyph.Play) to actions::mediaPlayPause, Glyph.Next to actions::mediaNext)) {
                    Box(Modifier.size(30.dp).clip(CircleShape).mouseClicks(onPrimary = a), contentAlignment = Alignment.Center) {
                        GlyphIcon(g, palette.content, size = 14.dp)
                    }
                }
            }
        }
        Spacer(Modifier.weight(1f).height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (battery != null) {
                BatteryIndicator(battery)
                Text(if (battery.charging) "Şarj oluyor" else "Pil", color = palette.secondary, fontSize = 12.sp)
            }
            Spacer(Modifier.weight(1f))
            RoundButton(Glyph.Settings, "Ayarlar", onClick = actions::openSettings)
            RoundButton(Glyph.Power, "Güç", onClick = actions::openPower)
        }
    }
}

@Composable
private fun SliderRow(glyph: Glyph, label: String, value: Int, onGlyph: () -> Unit, onChange: (Int) -> Unit, enabled: Boolean = true) {
    val palette = LocalPalette.current
    var dragging by remember { mutableStateOf(false) }
    var local by remember { mutableFloatStateOf(value.toFloat()) }
    val shown = if (dragging) local else value.toFloat()
    Column {
        Text(label, color = palette.secondary, fontSize = 12.sp)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(28.dp).clip(CircleShape).mouseClicks(onPrimary = onGlyph), contentAlignment = Alignment.Center) {
                GlyphIcon(glyph, palette.content, size = 18.dp)
            }
            Slider(
                value = shown,
                onValueChange = {
                    dragging = true
                    local = it
                    onChange(it.toInt())
                },
                onValueChangeFinished = { dragging = false },
                valueRange = 0f..100f,
                enabled = enabled,
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = palette.accent,
                    inactiveTrackColor = palette.content.copy(alpha = 0.18f),
                ),
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
fun CalendarContent() {
    val palette = LocalPalette.current
    val today = LocalDate.now()
    var month by remember { mutableStateOf(YearMonth.from(today)) }
    PopupCard {
        Text(
            today.format(DateTimeFormatter.ofPattern("EEEE", TR)).replaceFirstChar { it.titlecase(TR) },
            color = palette.secondary, fontSize = 13.sp,
        )
        Text(today.format(DateTimeFormatter.ofPattern("d MMMM yyyy", TR)), color = palette.content, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                month.format(DateTimeFormatter.ofPattern("MMMM yyyy", TR)).replaceFirstChar { it.titlecase(TR) },
                color = palette.content, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f),
            )
            for ((g, d) in listOf(Glyph.Previous to -1L, Glyph.Next to 1L)) {
                Box(Modifier.size(28.dp).clip(CircleShape).mouseClicks(onPrimary = { month = month.plusMonths(d) }), contentAlignment = Alignment.Center) {
                    GlyphIcon(g, palette.content, size = 12.dp)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth()) {
            for (d in DayOfWeek.entries) {
                Text(
                    d.getDisplayName(TextStyle.SHORT, TR).take(2),
                    color = palette.secondary, fontSize = 11.sp, textAlign = TextAlign.Center, modifier = Modifier.weight(1f),
                )
            }
        }
        val first = month.atDay(1)
        // Always six weeks, so the popup keeps one size; days of other months are dimmed.
        val start = first.minusDays((first.dayOfWeek.value - 1).toLong())
        for (week in 0 until 6) {
            Row(Modifier.fillMaxWidth()) {
                for (dow in 0 until 7) {
                    val date = start.plusDays((week * 7 + dow).toLong())
                    val inMonth = YearMonth.from(date) == month
                    val isToday = date == today
                    Box(Modifier.weight(1f).height(34.dp), contentAlignment = Alignment.Center) {
                        Box(
                            Modifier.size(28.dp).clip(CircleShape).background(if (isToday) palette.accent else Color.Transparent),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                "${date.dayOfMonth}",
                                color = when {
                                    isToday -> Color.White
                                    !inMonth -> palette.secondary.copy(alpha = 0.45f)
                                    dow >= 5 -> palette.secondary
                                    else -> palette.content
                                },
                                fontSize = 13.sp,
                                fontWeight = if (isToday) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PowerContent(confirm: PowerAction?, userName: String, onAction: (PowerAction, Boolean) -> Unit, onCancel: () -> Unit) {
    val palette = LocalPalette.current
    PopupCard {
        if (confirm != null) {
            Text(confirm.title, color = palette.content, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Text(confirm.question, color = palette.secondary, fontSize = 13.sp)
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton("Vazgeç", primary = false, modifier = Modifier.weight(1f), onClick = onCancel)
                PillButton(confirm.title, primary = true, modifier = Modifier.weight(1f)) { onAction(confirm, true) }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    Modifier.size(36.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Color(0xFFE0559B), Color(0xFF3FC8E6)))),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(userName.take(1).uppercase(TR), color = Color.White, fontWeight = FontWeight.SemiBold)
                }
                Text(userName, color = palette.content, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            }
            Spacer(Modifier.height(10.dp))
            MenuRow("Kilitle", Glyph.Lock, { onAction(PowerAction.LOCK, false) })
            MenuRow("Uyku", Glyph.Moon, { onAction(PowerAction.SUSPEND, false) })
            MenuRow("Oturumu kapat", Glyph.Logout, { onAction(PowerAction.LOGOUT, false) })
            MenuRow("Yeniden başlat", Glyph.Refresh, { onAction(PowerAction.REBOOT, false) })
            MenuRow("Kapat", Glyph.Power, { onAction(PowerAction.POWER_OFF, false) }, danger = true)
        }
    }
}

@Composable
fun PillButton(text: String, primary: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val palette = LocalPalette.current
    Box(
        modifier
            .height(38.dp)
            .clip(RoundedCornerShape(19.dp))
            .background(if (primary) palette.accent else palette.content.copy(alpha = 0.12f))
            .mouseClicks(onPrimary = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = if (primary) Color.White else palette.content, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

interface TaskMenuActions {
    fun activate(id: Long)
    fun minimize(id: Long)
    fun close(id: Long)
    fun launchNew(key: String)
    fun togglePin(key: String)
    fun closeAll(key: String)
    fun runAction(key: String, action: DesktopAction)
    fun launchOnDiscreteGpu(key: String)
    fun openFolder(folder: File)
    fun openStorePage(key: String)
}

/** What a task menu offers besides the windows; decides its height too. */
data class TaskMenuExtras(val folders: List<Pair<String, File>> = emptyList(), val discreteGpu: Boolean = false, val storePage: Boolean = false)

@Composable
fun TaskMenuContent(entry: PanelEntry, actions: TaskMenuActions, extras: TaskMenuExtras = TaskMenuExtras()) {
    val palette = LocalPalette.current
    PopupCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            EntryIcon(entry, 28)
            Text(entry.app?.name ?: entry.title, color = palette.content, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(8.dp))
        // More windows than the screen is high scroll.
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        for (w in entry.windows) {
            MenuRow(w.title, null, { actions.activate(w.id) }) {
                Box(Modifier.size(24.dp).clip(CircleShape).mouseClicks(onPrimary = { actions.minimize(w.id) }), contentAlignment = Alignment.Center) {
                    GlyphIcon(Glyph.Minimize, palette.secondary, size = 12.dp)
                }
                Box(Modifier.size(24.dp).clip(CircleShape).mouseClicks(onPrimary = { actions.close(w.id) }), contentAlignment = Alignment.Center) {
                    GlyphIcon(Glyph.Close, palette.secondary, size = 12.dp)
                }
            }
        }
        if (entry.windows.isNotEmpty()) Divider()
        val app = entry.app
        if (app != null) {
            for (action in app.actions) MenuRow(action.name, null, { actions.runAction(entry.key, action) })
            for ((name, folder) in extras.folders) MenuRow(name, Glyph.Folder, { actions.openFolder(folder) })
            if (app.actions.isNotEmpty() || extras.folders.isNotEmpty()) Divider()
            if (offersNewWindow(entry)) MenuRow(if (entry.running) "Yeni pencere" else "Aç", Glyph.Plus, { actions.launchNew(entry.key) })
            if (extras.discreteGpu) MenuRow("Harici ekran kartıyla başlat", Glyph.Bolt, { actions.launchOnDiscreteGpu(entry.key) })
            MenuRow(if (entry.pinned) "Dock'tan kaldır" else "Dock'a sabitle", Glyph.Pin, { actions.togglePin(entry.key) })
            if (extras.storePage) MenuRow("Uygulama ayrıntıları", Glyph.Search, { actions.openStorePage(entry.key) })
        }
        if (entry.windows.isNotEmpty()) {
            MenuRow(if (entry.windows.size > 1) "Tüm pencereleri kapat" else "Kapat", Glyph.Close, { actions.closeAll(entry.key) }, danger = true)
        }
        }
    }
}

/** Not where the application has its own command for it, or only ever one window. */
private fun offersNewWindow(entry: PanelEntry): Boolean {
    val app = entry.app ?: return false
    return app.actions.none { it.id.lowercase() in setOf("new-window", "newwindow") } && !(app.singleWindow && entry.running)
}

/** Height a task menu needs for [entry], in dp. */
fun taskMenuHeight(entry: PanelEntry, extras: TaskMenuExtras = TaskMenuExtras()): Int {
    var rows = entry.windows.size
    var dividers = 0
    val app = entry.app
    if (app != null) {
        val special = app.actions.size + extras.folders.size
        rows += special + 1 + listOf(offersNewWindow(entry), extras.discreteGpu, extras.storePage).count { it }
        if (special > 0) dividers++
    }
    if (entry.windows.isNotEmpty()) {
        rows += 1
        dividers++
    }
    return 28 + 46 + rows * 38 + dividers * 13 + 6
}

/** One level of a tray icon's menu; submenus replace it and have a way back. */
@Composable
fun TrayMenuContent(item: TrayItem, menu: TrayMenuEntry, submenu: Boolean, onEntry: (Int) -> Unit, onBack: () -> Unit) {
    val palette = LocalPalette.current
    PopupCard {
        Row(
            Modifier.fillMaxWidth().height(28.dp).then(if (submenu) Modifier.mouseClicks(onPrimary = onBack) else Modifier),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (submenu) Chevron(palette.content, back = true) else TrayIcon(item, 24)
            Text(
                if (submenu) menu.label else item.title,
                color = palette.content, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(8.dp))
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            for (entry in menu.children) {
                if (entry.separator) {
                    Divider()
                } else {
                    MenuRow(
                        entry.label, null, { onEntry(entry.id) }, danger = entry.danger, enabled = entry.enabled,
                        leading = { EntryMark(entry) },
                        trailing = if (entry.submenu) ({ Chevron(palette.secondary) }) else null,
                    )
                }
            }
        }
    }
}

private const val ROW_DP = 38
private const val SEPARATOR_DP = 13

/** Height one level of a tray menu needs, in dp. */
fun trayMenuHeight(entries: List<TrayMenuEntry>): Int = 28 + 36 + entries.sumOf { if (it.separator) SEPARATOR_DP else ROW_DP }

/** What stands before a menu line: its check mark, its choice dot or its picture. */
@Composable
private fun EntryMark(entry: TrayMenuEntry) {
    val palette = LocalPalette.current
    val icon = entry.icon
    Box(Modifier.size(16.dp), contentAlignment = Alignment.Center) {
        when {
            entry.toggle == TrayMenuEntry.Toggle.CHECK -> Canvas(Modifier.fillMaxSize()) {
                val corner = CornerRadius(size.width * 0.28f)
                val line = Stroke(size.width * 0.1f)
                if (!entry.checked) {
                    drawRoundRect(palette.secondary, cornerRadius = corner, style = line)
                } else {
                    drawRoundRect(palette.accent, cornerRadius = corner)
                    val tick = Path().apply {
                        moveTo(size.width * 0.25f, size.height * 0.52f); lineTo(size.width * 0.43f, size.height * 0.7f); lineTo(size.width * 0.76f, size.height * 0.32f)
                    }
                    drawPath(tick, Color.White, style = Stroke(size.width * 0.13f, cap = StrokeCap.Round))
                }
            }
            entry.toggle == TrayMenuEntry.Toggle.RADIO -> {
                Box(Modifier.fillMaxSize().border(1.5.dp, if (entry.checked) palette.accent else palette.secondary, CircleShape))
                if (entry.checked) Box(Modifier.size(8.dp).clip(CircleShape).background(palette.accent))
            }
            icon != null -> PictureIcon(icon, null, 16)
        }
    }
}

@Composable
private fun Chevron(color: Color, back: Boolean = false) {
    Canvas(Modifier.size(14.dp)) {
        fun x(v: Float) = size.width * if (back) 1 - v else v
        val path = Path().apply { moveTo(x(0.35f), size.height * 0.2f); lineTo(x(0.68f), size.height * 0.5f); lineTo(x(0.35f), size.height * 0.8f) }
        drawPath(path, color, style = Stroke(size.width * 0.13f, cap = StrokeCap.Round))
    }
}

@Composable
private fun Divider() {
    val palette = LocalPalette.current
    Box(Modifier.padding(vertical = 6.dp).fillMaxWidth().height(1.dp).background(palette.secondary.copy(alpha = 0.2f)))
}

interface DesktopMenuActions {
    fun openDesktopFolder()
    fun openTerminal()
    fun changeWallpaper()
    fun openSettings()
}

@Composable
fun DesktopMenuContent(actions: DesktopMenuActions) {
    PopupCard(Modifier) {
        MenuRow("Masaüstü klasörünü aç", Glyph.Folder, actions::openDesktopFolder)
        MenuRow("Terminal aç", Glyph.Terminal, actions::openTerminal)
        MenuRow("Duvar kağıdını değiştir…", Glyph.Sun, actions::changeWallpaper)
        MenuRow("Ayarlar", Glyph.Settings, actions::openSettings)
    }
}

@Composable
fun ToastContent(text: String) {
    val palette = LocalPalette.current
    Box(
        Modifier.fillMaxSize().clip(RoundedCornerShape(if (LocalPopupRounded.current) 16.dp else 0.dp)).background(palette.tint.copy(alpha = 0.96f))
            .border(1.dp, palette.rimWeak, RoundedCornerShape(if (LocalPopupRounded.current) 16.dp else 0.dp)).padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = palette.content, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}


/** Menu of a mounted disk. */
@Composable
fun DriveMenuContent(drive: Drive, onOpen: () -> Unit, onRemove: () -> Unit) {
    PopupCard {
        MenuTitle(drive.name) { PlaceIcon(driveIcons(drive), drive.name, 28) }
        MenuRow("Aç", Glyph.Folder, onOpen)
        MenuRow(if (drive.canEject) "Çıkar" else "Bağlantıyı kes", Glyph.Stop, onRemove)
    }
}

const val PLACE_MENU_HEIGHT = 28 + 46 + 2 * 38 + 20

@Composable
fun TrashMenuContent(full: Boolean, confirm: Boolean, onOpen: () -> Unit, onEmpty: () -> Unit, onConfirmed: () -> Unit, onCancel: () -> Unit) {
    val palette = LocalPalette.current
    PopupCard {
        if (confirm) {
            Text("Çöp kutusu boşaltılsın mı?", color = palette.content, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Text("İçindekiler kalıcı olarak silinir, geri alınamaz.", color = palette.secondary, fontSize = 13.sp)
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton("Vazgeç", primary = false, modifier = Modifier.weight(1f), onClick = onCancel)
                PillButton("Boşalt", primary = true, modifier = Modifier.weight(1f), onClick = onConfirmed)
            }
        } else {
            MenuTitle("Çöp kutusu") { PlaceIcon(if (full) listOf("user-trash-full", "user-trash") else listOf("user-trash"), "Çöp kutusu", 28) }
            MenuRow("Aç", Glyph.Folder, onOpen)
            MenuRow("Çöpü boşalt…", Glyph.Close, onEmpty, danger = true, enabled = full)
        }
    }
}

@Composable
fun AppsMenuContent(onOpen: () -> Unit, onSettings: () -> Unit) {
    PopupCard {
        MenuRow("Uygulamaları göster", Glyph.Grid, onOpen)
        MenuRow("Ayarlar", Glyph.Settings, onSettings)
    }
}

@Composable
private fun MenuTitle(text: String, icon: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        icon()
        Text(text, color = LocalPalette.current.content, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    Spacer(Modifier.height(8.dp))
}

/** Name of what the pointer rests on. */
@Composable
fun TipContent(text: String) {
    val palette = LocalPalette.current
    Box(Modifier.fillMaxSize().background(palette.tint).border(1.dp, palette.rimWeak).padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
        Text(text, color = palette.content, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}
