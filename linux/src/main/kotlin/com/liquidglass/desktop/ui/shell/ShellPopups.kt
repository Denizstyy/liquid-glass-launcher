package com.liquidglass.desktop.ui.shell

import com.liquidglass.desktop.ui.sideways
import com.liquidglass.desktop.ui.fadingColor
import com.liquidglass.desktop.ui.glide
import com.liquidglass.desktop.ui.Timing
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.EaseOutQuad
import androidx.compose.animation.core.EaseOutBack
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.AnimatedContent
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
import com.liquidglass.desktop.tray.TrayItem
import com.liquidglass.desktop.tray.TrayMenuEntry
import com.liquidglass.desktop.ui.Glyph
import com.liquidglass.desktop.ui.GlyphIcon
import com.liquidglass.desktop.ui.LocalPalette
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle

/** False when popups are opaque rectangles (no compositor): then corners must stay square. */
val LocalPopupRounded = androidx.compose.runtime.compositionLocalOf { true }

/** True while a popup is on its way out. */
val LocalPopupLeaving = androidx.compose.runtime.compositionLocalOf { false }

/**
 * A popup rises out of the panel while fading in and leaves the same way. An opaque window keeps
 * its card still, or the window's own colour would show around it; there only what is
 * [inside] moves.
 */
@Composable
private fun Modifier.popupMotion(inside: Boolean, rise: Dp, ms: Int = Timing.POPUP, easing: Easing = EaseOutQuad): Modifier {
    if (inside == LocalPopupRounded.current) return this
    val motion = LocalMotion.current
    val leaving = LocalPopupLeaving.current
    val shown = remember { Animatable(0f) }
    LaunchedEffect(leaving) { shown.animateTo(if (leaving) 0f else 1f, if (leaving) glide(motion, Timing.POPUP) else glide(motion, ms, easing)) }
    return graphicsLayer {
        val p = shown.value
        alpha = p.coerceIn(0f, 1f)
        if (motion == MotionLevel.REDUCED) return@graphicsLayer
        translationY = (1f - p) * rise.toPx()
        if (inside) return@graphicsLayer
        val sc = 0.96f + 0.04f * p.coerceAtMost(1f)
        scaleX = sc
        scaleY = sc
        transformOrigin = TransformOrigin(0.5f, 1f)
    }
}

/** Popup card: frosted, opaque enough to read over any window behind it. */
@Composable
fun PopupCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(if (LocalPopupRounded.current) 18.dp else 0.dp)
    Column(
        modifier
            .fillMaxSize()
            .popupMotion(inside = false, rise = 12.dp)
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(palette.tint.copy(alpha = 0.97f), palette.tint.copy(alpha = 0.93f)),
                ),
            )
            .background(Brush.verticalGradient(0f to palette.highlight, 0.3f to Color.Transparent))
            .border(1.dp, palette.rimStrong.copy(alpha = palette.rimStrong.alpha * 0.6f), shape)
            .popupMotion(inside = true, rise = 8.dp)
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
    val hover by androidx.compose.animation.core.animateFloatAsState(if (hovered && enabled) 1f else 0f, glide(LocalMotion.current, Timing.POPUP), label = "menuHover")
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
    val background = fadingColor(
        when {
            active -> palette.accent
            hovered -> palette.content.copy(alpha = 0.2f)
            else -> palette.content.copy(alpha = 0.1f)
        },
    )
    Box(
        Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(background)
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
    val motion = LocalMotion.current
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
        AnimatedContent(month, transitionSpec = { sideways(motion, forward = targetState > initialState, Timing.OVERVIEW) }, label = "month") { MonthDays(it, today) }
    }
}

@Composable
private fun MonthDays(month: YearMonth, today: LocalDate) {
    val palette = LocalPalette.current
    Column {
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
}

@Composable
fun TaskMenuContent(entry: PanelEntry, actions: TaskMenuActions) {
    val palette = LocalPalette.current
    PopupCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            EntryIcon(entry, 28)
            Text(entry.app?.name ?: entry.title, color = palette.content, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(8.dp))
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
        if (entry.app != null) {
            MenuRow("Yeni pencere", Glyph.Plus, { actions.launchNew(entry.key) })
            MenuRow(if (entry.pinned) "Görev çubuğundan kaldır" else "Görev çubuğuna sabitle", Glyph.Pin, { actions.togglePin(entry.key) })
        }
        if (entry.windows.isNotEmpty()) {
            MenuRow(if (entry.windows.size > 1) "Tüm pencereleri kapat" else "Kapat", Glyph.Close, { actions.closeAll(entry.key) }, danger = true)
        }
    }
}

/** Height a task menu needs for [entry], in dp. */
fun taskMenuHeight(entry: PanelEntry): Int {
    var rows = entry.windows.size
    if (entry.app != null) rows += 2
    if (entry.windows.isNotEmpty()) rows += 1
    return 28 + 46 + rows * 38 + (if (entry.windows.isNotEmpty()) 13 else 0) + 6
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
        Modifier.fillMaxSize().popupMotion(inside = false, rise = 28.dp, ms = Timing.NOTIFICATION, easing = EaseOutBack)
            .clip(RoundedCornerShape(if (LocalPopupRounded.current) 16.dp else 0.dp)).background(palette.tint.copy(alpha = 0.96f))
            .border(1.dp, palette.rimWeak, RoundedCornerShape(if (LocalPopupRounded.current) 16.dp else 0.dp))
            .popupMotion(inside = true, rise = 8.dp).padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = palette.content, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}

