package com.liquidglass.desktop.ui.shell

import com.liquidglass.desktop.ui.LocalMotion
import com.liquidglass.desktop.ui.bouncy
import com.liquidglass.desktop.ui.floating
import com.liquidglass.desktop.ui.AURORA
import com.liquidglass.desktop.model.DockAppsButton
import com.liquidglass.desktop.model.DockPosition
import com.liquidglass.desktop.model.DockSettings
import com.liquidglass.desktop.model.MotionLevel
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.geometry.Rect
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
import androidx.compose.ui.unit.Dp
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
import com.liquidglass.desktop.ui.toColor
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

interface PanelActions : DockActions {
    fun toggleLauncher()
    fun openAssistant()
    fun onLauncherMenu(area: Rect)
    /** [end] is where the button ends along the dock in window pixels, used to place the popup. */
    fun openPopup(popup: ShellPopup, end: Float)
    fun switchDesktop(index: Int)
    fun toggleShowDesktop()

    /** Clicks on a tray icon; the position is the icon's centre in window pixels. */
    fun onTrayClick(key: String, x: Float, y: Float)
    fun onTrayMiddleClick(key: String, x: Float, y: Float)
    fun onTrayMenu(key: String, x: Float, y: Float)
}

val TR: Locale = Locale.forLanguageTag("tr")

/**
 * The dock at an edge of the screen: launcher button, apps, disks and trash, pager, tray icons, status,
 * clock and the "show desktop" corner. The window is opaque; it paints the wallpaper strip behind itself and
 * a floating glass bar over it, so it looks translucent without a compositor.
 */
@Composable
fun ShellPanel(
    state: ShellUiState,
    launcherVisible: Boolean,
    battery: BatteryStatus?,
    actions: PanelActions,
    assistantEnabled: Boolean = false,
    dock: DockSettings = DockSettings(),
) = CompositionLocalProvider(LocalDock provides dock) {
    val palette = LocalPalette.current
    val motion = LocalMotion.current
    // The panel rises into place when the session starts.
    val rise = remember { Animatable(if (motion == MotionLevel.REDUCED) 1f else 0f) }
    LaunchedEffect(Unit) { rise.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = 180f)) }
    val wallpaper = LocalWallpaper.current
    val root = LocalRootSize.current
    val origin = LocalWindowOrigin.current
    val vertical = dock.position.vertical
    val solid by animateFloatAsState(if (dock.dynamicOpacity && state.maximized) 0.9f else dock.opacity, tween(250), label = "dockOpacity")
    Box(
        Modifier
            // Fixed depth: some compositors (labwc) enforce a taller minimum window size.
            .then(if (vertical) Modifier.fillMaxHeight().width(dock.thickness.dp) else Modifier.fillMaxWidth().height(dock.thickness.dp))
            .drawBehind {
                if (wallpaper != null && root.width > 0) drawCover(wallpaper.sharp, root, origin) else drawRect(fallbackGradient(palette.dark))
            }
            .then(
                if (vertical) {
                    Modifier.padding(horizontal = dock.margin.dp, vertical = (dock.margin + 3).dp)
                } else {
                    Modifier.padding(horizontal = (dock.margin + 3).dp, vertical = dock.margin.dp)
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        GlassSurface(
            Modifier.then(if (dock.floating) (if (vertical) Modifier.fillMaxWidth() else Modifier.fillMaxHeight()) else Modifier.fillMaxSize()).graphicsLayer {
                val gone = 1f - rise.value
                when (dock.position) {
                    DockPosition.BOTTOM -> translationY = gone * size.height * 1.2f
                    DockPosition.LEFT -> translationX = -gone * size.width * 1.2f
                    DockPosition.RIGHT -> translationX = gone * size.width * 1.2f
                }
                alpha = rise.value.coerceIn(0f, 1f)
            },
            shape = RoundedCornerShape(dock.corner.dp),
            tintBoost = solid,
        ) {
            val color = dock.color?.toColor()
            if (color != null) Box(Modifier.matchParentSize().background(color.copy(alpha = (0.35f + solid * 0.6f).coerceAtMost(0.95f))))
            val inset = if (dock.floating) Modifier else Modifier.fillMaxSize()
            DockLine(inset.padding(horizontal = if (vertical) 0.dp else 6.dp, vertical = if (vertical) 6.dp else 0.dp), vertical, spacing = 4) { weight ->
                if (dock.appsButton == DockAppsButton.START) LauncherButton(launcherVisible, actions)
                if (assistantEnabled) AssistantButton(actions::openAssistant)
                if (dock.appsButton == DockAppsButton.START || assistantEnabled) DockSeparator()
                DockApps(state, actions, weight)
                val places = dock.showTrash || state.drives.isNotEmpty() && (dock.showDrives || dock.showNetworkDrives)
                if (places) {
                    DockSeparator()
                    DockPlaces(state, actions)
                }
                if (dock.appsButton == DockAppsButton.END) LauncherButton(launcherVisible, actions)
                DockSeparator()
                if (state.desktopCount > 1) {
                    Pager(state.currentDesktop, state.desktopCount, actions::switchDesktop)
                    DockSeparator()
                }
                if (state.trayItems.isNotEmpty()) TrayIconRow(state, actions)
                Tray(state, battery, actions)
                Clock(actions)
                ShowDesktopButton(state.showingDesktop, actions::toggleShowDesktop)
            }
        }
    }
}

/** A row that becomes a column in a dock at the side. */
@Composable
private fun Line(modifier: Modifier = Modifier, spacing: Dp, content: @Composable () -> Unit) {
    if (LocalDock.current.position.vertical) {
        Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(spacing)) { content() }
    } else {
        Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing)) { content() }
    }
}

/** Where a popup of the element belongs: its end along the dock, in window pixels. */
@Composable
private fun Modifier.onEnd(set: (Float) -> Unit): Modifier {
    val vertical = LocalDock.current.position.vertical
    return onGloballyPositioned { it.boundsInWindow().run { set(if (vertical) bottom else right) } }
}

@Composable
private fun LauncherButton(active: Boolean, actions: PanelActions) {
    var area by remember { mutableStateOf(Rect.Zero) }
    val size = LocalDock.current.crossSize.coerceAtMost(48)
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val motion = LocalMotion.current
    val turn by animateFloatAsState(if (active && motion != MotionLevel.REDUCED) 45f else 0f, bouncy(motion), label = "launcherTurn")
    val grow by animateFloatAsState(if (hovered && motion != MotionLevel.REDUCED) 1.1f else 1f, bouncy(motion), label = "launcherGrow")
    Box(
        Modifier
            .size(size.dp)
            .onGloballyPositioned { area = it.boundsInWindow() }
            .graphicsLayer { scaleX = grow; scaleY = grow }
            .clip(RoundedCornerShape(12.dp))
            .background(if (active || hovered) Color.White.copy(alpha = 0.16f) else Color.Transparent)
            .hoverable(interaction)
            .mouseClicks(onPrimary = actions::toggleLauncher, onSecondary = { actions.onLauncherMenu(area) }),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size((size * 3 / 4).dp)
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
    val size = LocalDock.current.crossSize.coerceAtMost(48)
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val motion = LocalMotion.current
    val grow by animateFloatAsState(if (hovered && motion != MotionLevel.REDUCED) 1.12f else 1f, bouncy(motion), label = "aiGrow")
    Box(
        Modifier
            .size(size.dp)
            .graphicsLayer { scaleX = grow; scaleY = grow }
            .clip(RoundedCornerShape(12.dp))
            .background(if (hovered) Color.White.copy(alpha = 0.16f) else Color.Transparent)
            .hoverable(interaction)
            .mouseClicks(onPrimary = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size((size * 3 / 4).dp).floating(1.5.dp).clip(RoundedCornerShape(9.dp)).background(Brush.linearGradient(AURORA)),
            contentAlignment = Alignment.Center,
        ) { GlyphIcon(Glyph.Sparkle, Color.White, size = 16.dp) }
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
    Line(spacing = 3.dp) {
        for (i in 0 until count.coerceAtMost(9)) {
            Box(
                Modifier
                    .size(width = 26.dp, height = 22.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (i == current) palette.accent.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.1f))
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
    val scroll = rememberScrollState()
    Line(
        if (LocalDock.current.position.vertical) Modifier.heightIn(max = 200.dp).verticalScroll(scroll) else Modifier.widthIn(max = 304.dp).horizontalScroll(scroll),
        spacing = 2.dp,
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
            .background(if (open || hovered) Color.White.copy(alpha = 0.14f) else Color.Transparent)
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
    var end by remember { mutableStateOf(0f) }
    val open = state.popup == ShellPopup.QuickSettings
    val vertical = LocalDock.current.position.vertical
    Line(
        Modifier
            .then(if (vertical) Modifier.width(LocalDock.current.crossSize.dp) else Modifier.height(LocalDock.current.crossSize.coerceAtMost(36).dp))
            .onEnd { end = it }
            .clip(RoundedCornerShape(10.dp))
            .background(if (open || hovered) Color.White.copy(alpha = 0.14f) else Color.Transparent)
            .hoverable(interaction)
            .mouseClicks(onPrimary = { actions.openPopup(ShellPopup.QuickSettings, end) })
            .padding(horizontal = if (vertical) 0.dp else 10.dp, vertical = if (vertical) 8.dp else 0.dp),
        spacing = if (vertical) 8.dp else 10.dp,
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
    Line(spacing = 4.dp) {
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
    var end by remember { mutableStateOf(0f) }
    val dock = LocalDock.current
    val vertical = dock.position.vertical
    Column(
        Modifier
            .then(if (vertical) Modifier.width(dock.crossSize.dp).height(44.dp) else Modifier.height(dock.crossSize.dp))
            .onEnd { end = it }
            .clip(RoundedCornerShape(10.dp))
            .background(if (hovered) Color.White.copy(alpha = 0.14f) else Color.Transparent)
            .hoverable(interaction)
            .mouseClicks(onPrimary = { actions.openPopup(ShellPopup.Calendar, end) })
            .padding(horizontal = if (vertical) 0.dp else 10.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(now.format(DateTimeFormatter.ofPattern("HH:mm", TR)), color = palette.content, fontSize = if (vertical) 12.sp else 14.sp, maxLines = 1, softWrap = false, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold)
        Text(now.format(DateTimeFormatter.ofPattern(if (vertical) "d MMM" else "d MMM yyyy", TR)), color = palette.secondary, fontSize = if (vertical) 10.sp else 11.sp, maxLines = 1, softWrap = false, lineHeight = 14.sp)
    }
}

@Composable
private fun ShowDesktopButton(showing: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val palette = LocalPalette.current
    val dock = LocalDock.current
    val long = (dock.crossSize - 4).coerceAtMost(36).dp
    Box(
        Modifier
            .then(if (dock.position.vertical) Modifier.size(long, 12.dp) else Modifier.size(12.dp, long))
            .clip(RoundedCornerShape(6.dp))
            .background(if (hovered || showing) palette.content.copy(alpha = 0.22f) else palette.content.copy(alpha = 0.06f))
            .hoverable(interaction)
            .mouseClicks(onPrimary = onClick),
    )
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
