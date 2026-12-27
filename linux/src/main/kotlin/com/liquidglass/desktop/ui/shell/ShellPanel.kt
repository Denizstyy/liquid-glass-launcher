package com.liquidglass.desktop.ui.shell

import com.liquidglass.desktop.ui.movingItem
import com.liquidglass.desktop.ui.fadingColor
import com.liquidglass.desktop.ui.glide
import com.liquidglass.desktop.ui.Timing
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.animation.animateContentSize
import com.liquidglass.desktop.ui.LocalMotion
import com.liquidglass.desktop.ui.bouncy
import com.liquidglass.desktop.ui.floating
import com.liquidglass.desktop.ui.staggeredEntrance
import com.liquidglass.desktop.ui.AURORA
import com.liquidglass.desktop.model.MotionLevel
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liquidglass.desktop.model.BatteryStatus
import com.liquidglass.desktop.state.PanelEntry
import com.liquidglass.desktop.state.ShellPopup
import com.liquidglass.desktop.state.ShellUiState
import com.liquidglass.desktop.system.NetworkStatus
import com.liquidglass.desktop.tray.TrayItem
import com.liquidglass.desktop.tray.TrayPicture
import com.liquidglass.desktop.ui.GlassSurface
import com.liquidglass.desktop.ui.Glyph
import com.liquidglass.desktop.ui.GlyphIcon
import com.liquidglass.desktop.ui.LocalPalette
import com.liquidglass.desktop.ui.LocalRootSize
import com.liquidglass.desktop.ui.LocalWallpaper
import com.liquidglass.desktop.ui.LocalWindowOrigin
import com.liquidglass.desktop.ui.MonogramIcon
import com.liquidglass.desktop.ui.drawCover
import com.liquidglass.desktop.ui.fallbackGradient
import com.liquidglass.desktop.ui.rememberIcon
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

interface PanelActions {
    fun toggleLauncher()
    fun openAssistant()
    fun onEntryClick(key: String)
    fun onEntryMiddleClick(key: String)
    /** [anchorX] is the button centre in window pixels, used to place the menu. */
    fun onEntryMenu(key: String, anchorX: Float)
    fun openPopup(popup: ShellPopup, anchorRightX: Float)
    fun switchDesktop(index: Int)
    fun toggleShowDesktop()

    /** Clicks on a tray icon; the position is the icon's centre in window pixels. */
    fun onTrayClick(key: String, x: Float, y: Float)
    fun onTrayMiddleClick(key: String, x: Float, y: Float)
    fun onTrayMenu(key: String, x: Float, y: Float)
}

val TR: Locale = Locale.forLanguageTag("tr")

/**
 * Plasma-style bottom panel: launcher button, task manager, pager, tray icons, status, clock and the
 * "show desktop" corner. The window is opaque; it paints the wallpaper strip behind itself and
 * a floating glass bar over it, so it looks translucent without a compositor.
 */
@Composable
fun ShellPanel(
    state: ShellUiState,
    launcherVisible: Boolean,
    battery: BatteryStatus?,
    actions: PanelActions,
    assistantEnabled: Boolean = false,
) {
    val palette = LocalPalette.current
    val motion = LocalMotion.current
    // The panel rises into place when the session starts.
    val rise = remember { Animatable(if (motion == MotionLevel.REDUCED) 1f else 0f) }
    LaunchedEffect(Unit) { rise.animateTo(1f, glide(motion, 400, EaseOutCubic)) }
    val wallpaper = LocalWallpaper.current
    val root = LocalRootSize.current
    val origin = LocalWindowOrigin.current
    Box(
        Modifier
            // Fixed height: some compositors (labwc) enforce a taller minimum window size.
            .fillMaxWidth()
            .height(com.liquidglass.desktop.PANEL_HEIGHT.dp)
            .drawBehind {
                if (wallpaper != null && root.width > 0) drawCover(wallpaper.sharp, root, origin) else drawRect(fallbackGradient(palette.dark))
            }
            .padding(horizontal = 8.dp, vertical = 5.dp),
    ) {
        GlassSurface(
            Modifier.fillMaxSize().graphicsLayer {
                translationY = (1f - rise.value) * size.height * 1.2f
                alpha = rise.value.coerceIn(0f, 1f)
            },
            shape = RoundedCornerShape(16.dp),
            tintBoost = 0.08f,
        ) {
            Row(
                Modifier.fillMaxSize().padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                LauncherButton(active = launcherVisible, onClick = actions::toggleLauncher)
                if (assistantEnabled) AssistantButton(actions::openAssistant)
                Separator()
                LazyRow(
                    Modifier.weight(1f).fillMaxHeight(),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    items(state.entries, key = { it.key }) { entry -> TaskButton(entry, actions, movingItem()) }
                }
                if (state.desktopCount > 1) {
                    Pager(state.currentDesktop, state.desktopCount, actions::switchDesktop)
                    Separator()
                }
                if (state.trayItems.isNotEmpty()) TrayIconRow(state, actions)
                Tray(state, battery, actions)
                Clock(actions)
                ShowDesktopButton(state.showingDesktop, actions::toggleShowDesktop)
            }
        }
    }
}

@Composable
private fun Separator() {
    val palette = LocalPalette.current
    Box(Modifier.width(1.dp).height(24.dp).background(palette.secondary.copy(alpha = 0.25f)))
}

@Composable
private fun LauncherButton(active: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val motion = LocalMotion.current
    val turn by animateFloatAsState(if (active && motion != MotionLevel.REDUCED) 45f else 0f, bouncy(motion), label = "launcherTurn")
    val grow by animateFloatAsState(if (hovered && motion != MotionLevel.REDUCED) 1.1f else 1f, bouncy(motion), label = "launcherGrow")
    Box(
        Modifier
            .size(40.dp)
            .graphicsLayer { scaleX = grow; scaleY = grow }
            .clip(RoundedCornerShape(12.dp))
            .background(fadingColor(Color.White.copy(alpha = if (active || hovered) 0.16f else 0f)))
            .hoverable(interaction)
            .mouseClicks(onPrimary = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(30.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(Brush.linearGradient(listOf(Color(0xFFE0559B), Color(0xFF6B3FD6), Color(0xFF3FC8E6)))),
            contentAlignment = Alignment.Center,
        ) {
            GlyphIcon(Glyph.Grid, Color.White, Modifier.graphicsLayer { rotationZ = turn }, size = 16.dp)
        }
    }
}

@Composable
private fun AssistantButton(onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val motion = LocalMotion.current
    val grow by animateFloatAsState(if (hovered && motion != MotionLevel.REDUCED) 1.12f else 1f, bouncy(motion), label = "aiGrow")
    Box(
        Modifier
            .size(40.dp)
            .graphicsLayer { scaleX = grow; scaleY = grow }
            .clip(RoundedCornerShape(12.dp))
            .background(fadingColor(Color.White.copy(alpha = if (hovered) 0.16f else 0f)))
            .hoverable(interaction)
            .mouseClicks(onPrimary = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(30.dp).floating(hovered, 1.5.dp).clip(RoundedCornerShape(9.dp)).background(Brush.linearGradient(AURORA)),
            contentAlignment = Alignment.Center,
        ) { GlyphIcon(Glyph.Sparkle, Color.White, size = 16.dp) }
    }
}

@Composable
private fun TaskButton(entry: PanelEntry, actions: PanelActions, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    val motion = LocalMotion.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    var centerX by remember { mutableStateOf(0f) }
    val showTitle = entry.running
    val background by animateColorAsState(
        when {
            entry.active -> Color.White.copy(alpha = if (palette.dark) 0.2f else 0.5f)
            hovered -> Color.White.copy(alpha = if (palette.dark) 0.12f else 0.32f)
            else -> Color.White.copy(alpha = 0f)
        },
        glide(motion, Timing.POPUP),
        label = "taskBg",
    )
    val iconLift by animateFloatAsState(if (hovered && motion != MotionLevel.REDUCED) 1f else 0f, bouncy(motion), label = "taskIcon")
    val indicator by animateDpAsState(if (entry.active) 22.dp else 8.dp, glide(motion, Timing.DASH), label = "taskInd")
    Box(
        modifier
            .staggeredEntrance(0, key = entry.key)
            .height(40.dp)
            // The button makes room for its title instead of jumping to the new width.
            .then(if (motion == MotionLevel.REDUCED) Modifier else Modifier.animateContentSize(glide(motion, Timing.DASH)))
            .then(if (showTitle) Modifier.widthIn(min = 44.dp, max = 210.dp) else Modifier.width(44.dp))
            .onGloballyPositioned { centerX = it.boundsInWindow().center.x }
            .clip(RoundedCornerShape(10.dp))
            .background(background)
            .hoverable(interaction)
            .mouseClicks(
                onPrimary = { actions.onEntryClick(entry.key) },
                onSecondary = { actions.onEntryMenu(entry.key, centerX) },
                onTertiary = { actions.onEntryMiddleClick(entry.key) },
            ),
    ) {
        Row(
            Modifier.fillMaxHeight().padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.graphicsLayer {
                val sc = 1f + 0.14f * iconLift
                scaleX = sc
                scaleY = sc
                translationY = -iconLift * 2.dp.toPx()
            }) { EntryIcon(entry, 26) }
            if (showTitle) {
                val title = entry.windows.firstOrNull { it.active }?.title ?: entry.windows.first().title
                Text(
                    text = title,
                    color = palette.content,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (entry.windows.size > 1) {
                    Box(
                        Modifier.clip(CircleShape).background(palette.content.copy(alpha = 0.18f)).padding(horizontal = 6.dp, vertical = 1.dp),
                    ) {
                        Text("${entry.windows.size}", color = palette.content, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        if (entry.running) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 2.dp)
                    .width(indicator)
                    .height(3.dp)
                    .clip(CircleShape)
                    .background(if (entry.active) palette.accent else palette.secondary),
            )
        }
    }
}

@Composable
fun EntryIcon(entry: PanelEntry, sizeDp: Int) {
    // Theme icon of the matched app first, then the window's own icon, then a monogram.
    val image = rememberIcon(entry.app?.icon) ?: entry.windowIcon
    if (image != null) {
        Image(image, entry.title, Modifier.size(sizeDp.dp), filterQuality = FilterQuality.High)
    } else {
        MonogramIcon(entry.app?.name ?: entry.title, sizeDp.dp)
    }
}

@Composable
private fun Pager(current: Int, count: Int, onSelect: (Int) -> Unit) {
    val palette = LocalPalette.current
    // The highlight slides to the desktop that is shown.
    val at by animateFloatAsState(current.toFloat(), glide(LocalMotion.current, Timing.OVERVIEW, EaseOutCubic), label = "desktop")
    val highlight = palette.accent.copy(alpha = 0.55f)
    Row(
        Modifier.drawBehind {
            drawRoundRect(highlight, Offset(at * 29.dp.toPx(), 0f), Size(26.dp.toPx(), size.height), CornerRadius(6.dp.toPx()))
        },
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        for (i in 0 until count.coerceAtMost(9)) {
            Box(
                Modifier
                    .size(width = 26.dp, height = 22.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.White.copy(alpha = 0.1f))
                    .mouseClicks(onPrimary = { onSelect(i) }),
                contentAlignment = Alignment.Center,
            ) {
                Text("${i + 1}", color = palette.content, fontSize = 11.sp)
            }
        }
    }
}

/** Icons of running applications; many of them scroll instead of pushing the task bar away. */
@Composable
private fun TrayIconRow(state: ShellUiState, actions: PanelActions) {
    Row(
        Modifier.widthIn(max = 304.dp).horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        for (item in state.trayItems) key(item.key) {
            TrayButton(item, open = (state.popup as? ShellPopup.TrayMenu)?.key == item.key, actions)
        }
    }
}

@Composable
private fun TrayButton(item: TrayItem, open: Boolean, actions: PanelActions) {
    val palette = LocalPalette.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    var center by remember { mutableStateOf(Offset.Zero) }
    Box(
        Modifier
            .size(width = 32.dp, height = 36.dp)
            .onGloballyPositioned { center = it.boundsInWindow().center }
            .clip(RoundedCornerShape(10.dp))
            .background(fadingColor(Color.White.copy(alpha = if (open || hovered) 0.14f else 0f)))
            .hoverable(interaction)
            .mouseClicks(
                onPrimary = { actions.onTrayClick(item.key, center.x, center.y) },
                onSecondary = { actions.onTrayMenu(item.key, center.x, center.y) },
                onTertiary = { actions.onTrayMiddleClick(item.key, center.x, center.y) },
            ),
        contentAlignment = Alignment.Center,
    ) {
        TrayIcon(item, 20)
        if (item.attention) {
            Box(Modifier.align(Alignment.TopEnd).padding(5.dp).size(7.dp).clip(CircleShape).background(palette.accent))
        }
    }
}

@Composable
fun TrayIcon(item: TrayItem, sizeDp: Int) {
    val icon = item.icon
    if (icon != null) PictureIcon(icon, item.title, sizeDp) else MonogramIcon(item.title, sizeDp.dp)
}

@Composable
fun PictureIcon(picture: TrayPicture, description: String?, sizeDp: Int) {
    val tint = if (picture.symbolic) ColorFilter.tint(LocalPalette.current.content) else null
    Image(picture.image, description, Modifier.size(sizeDp.dp), colorFilter = tint, filterQuality = FilterQuality.High)
}

@Composable
private fun Tray(state: ShellUiState, battery: BatteryStatus?, actions: PanelActions) {
    val palette = LocalPalette.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    var rightX by remember { mutableStateOf(0f) }
    val open = state.popup == ShellPopup.QuickSettings
    Row(
        Modifier
            .height(36.dp)
            .onGloballyPositioned { rightX = it.boundsInWindow().right }
            .clip(RoundedCornerShape(10.dp))
            .background(fadingColor(Color.White.copy(alpha = if (open || hovered) 0.14f else 0f)))
            .hoverable(interaction)
            .mouseClicks(onPrimary = { actions.openPopup(ShellPopup.QuickSettings, rightX) })
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        GlyphIcon(networkGlyph(state.network), palette.content, size = 17.dp)
        val vol = state.volume
        if (vol != null) GlyphIcon(if (vol.muted || vol.percent == 0) Glyph.Mute else Glyph.Volume, palette.content, size = 17.dp)
        if (battery != null) BatteryIndicator(battery)
    }
}

fun networkGlyph(network: NetworkStatus?): Glyph = when (network?.kind) {
    NetworkStatus.Kind.WIFI -> Glyph.Wifi
    NetworkStatus.Kind.WIRED -> Glyph.Ethernet
    else -> Glyph.Offline
}

@Composable
fun BatteryIndicator(battery: BatteryStatus) {
    val palette = LocalPalette.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(
            Modifier
                .size(width = 22.dp, height = 11.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(palette.content.copy(alpha = 0.25f)),
        ) {
            val fill = battery.percent / 100f
            val color = when {
                battery.charging -> Color(0xFF4CD964)
                battery.percent <= 15 -> Color(0xFFFF453A)
                else -> palette.content
            }
            Box(Modifier.fillMaxHeight().width((22 * fill).dp).background(color))
        }
        Text("%${battery.percent}", color = palette.content, fontSize = 12.sp)
    }
}

@Composable
private fun Clock(actions: PanelActions) {
    val palette = LocalPalette.current
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalDateTime.now()
            delay(1_000L - System.currentTimeMillis() % 1_000L)
        }
    }
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    var rightX by remember { mutableStateOf(0f) }
    Column(
        Modifier
            .height(40.dp)
            .onGloballyPositioned { rightX = it.boundsInWindow().right }
            .clip(RoundedCornerShape(10.dp))
            .background(fadingColor(Color.White.copy(alpha = if (hovered) 0.14f else 0f)))
            .hoverable(interaction)
            .mouseClicks(onPrimary = { actions.openPopup(ShellPopup.Calendar, rightX) })
            .padding(horizontal = 10.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(now.format(DateTimeFormatter.ofPattern("HH:mm", TR)), color = palette.content, fontSize = 14.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold)
        Text(now.format(DateTimeFormatter.ofPattern("d MMM yyyy", TR)), color = palette.secondary, fontSize = 11.sp, lineHeight = 14.sp)
    }
}

@Composable
private fun ShowDesktopButton(showing: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val palette = LocalPalette.current
    Box(
        Modifier
            .width(12.dp)
            .height(36.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(fadingColor(palette.content.copy(alpha = if (hovered || showing) 0.22f else 0.06f)))
            .hoverable(interaction)
            .mouseClicks(onPrimary = onClick),
    )
    Spacer(Modifier.width(2.dp))
}

/** Click handling by mouse button, on release inside the element. */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
fun Modifier.mouseClicks(
    onPrimary: () -> Unit,
    onSecondary: (() -> Unit)? = null,
    onTertiary: (() -> Unit)? = null,
): Modifier = composed {
    // Not keys of pointerInput: a window that changes its title between press and release would
    // start it again and the click would be lost.
    val primary by rememberUpdatedState(onPrimary)
    val secondary by rememberUpdatedState(onSecondary)
    val tertiary by rememberUpdatedState(onTertiary)
    pointerInput(Unit) {
        awaitPointerEventScope {
            var pressed: PointerButton? = null
            while (true) {
                val event = awaitPointerEvent()
                when (event.type) {
                    PointerEventType.Press -> pressed = event.button
                    PointerEventType.Release -> {
                        val button = event.button
                        val inside = event.changes.firstOrNull()?.position?.let { p ->
                            p.x >= 0 && p.y >= 0 && p.x <= size.width && p.y <= size.height
                        } ?: false
                        if (inside && button == pressed) {
                            when (button) {
                                PointerButton.Primary -> primary()
                                PointerButton.Secondary -> secondary?.invoke()
                                PointerButton.Tertiary -> tertiary?.invoke()
                                else -> Unit
                            }
                            event.changes.forEach { it.consume() }
                        }
                        pressed = null
                    }
                    else -> Unit
                }
            }
        }
    }
}
