package com.liquidglass.desktop.ui.shell

import com.liquidglass.desktop.ui.fadingColor
import com.liquidglass.code.CodeSuggestion
import com.liquidglass.desktop.model.DesktopApp
import com.liquidglass.desktop.state.LauncherUiState
import com.liquidglass.desktop.ui.CodeModeLayers
import com.liquidglass.desktop.ui.CodeToolsView
import com.liquidglass.desktop.ui.GlassPalette
import com.liquidglass.desktop.ui.LaunchTile
import com.liquidglass.desktop.ui.Look
import com.liquidglass.desktop.ui.codePage
import com.liquidglass.desktop.ui.staggeredEntrance
import androidx.compose.foundation.ContextMenuItem
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liquidglass.desktop.state.DesktopItem
import com.liquidglass.desktop.ui.AppIcon
import com.liquidglass.desktop.ui.GlassSurface
import com.liquidglass.desktop.ui.LocalIconResolver
import com.liquidglass.desktop.ui.LocalPalette
import com.liquidglass.desktop.ui.LocalRootSize
import com.liquidglass.desktop.ui.LocalWallpaper
import com.liquidglass.desktop.ui.MonogramIcon
import com.liquidglass.desktop.ui.drawCover
import com.liquidglass.desktop.ui.fallbackGradient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import androidx.compose.foundation.Image
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

private const val CELL_W = 104
private const val CELL_H = 100

/** What the desktop can ask for. */
interface DesktopActions {
    fun open(item: DesktopItem)
    fun launch(app: DesktopApp)
    /** Right click on empty space, in window pixels. */
    fun openMenu(at: Offset)
    fun onBackgroundClick()
    fun enterCodeMode()
    fun exitCodeMode()
    fun openSuggestion(tool: CodeSuggestion)
}

/** The desktop layer under every window: the user's own, or code mode's tools over it. */
@Composable
fun ShellDesktop(launcher: LauncherUiState, items: List<DesktopItem>, actions: DesktopActions) {
    val settings = launcher.settings
    CodeModeLayers(
        on = settings.codeMode,
        canHold = { !launcher.loading },
        onEnter = actions::enterCodeMode,
        onExit = actions::exitCodeMode,
        home = {
            Look(GlassPalette.of(settings.theme), launcher.wallpaper) { DesktopView(items, settings.showWidgets, actions) }
        },
        code = { exit ->
            Look(GlassPalette.CODE, launcher.codeWallpaper) {
                Box(Modifier.fillMaxSize().codePage().desktopClicks(actions::openMenu, actions::onBackgroundClick), contentAlignment = Alignment.TopCenter) {
                    CodeToolsView(
                        tools = launcher.codeTools,
                        loading = launcher.loading,
                        iconSize = settings.iconSize.dp,
                        onExit = exit,
                        onSuggestion = actions::openSuggestion,
                        modifier = Modifier.padding(top = 44.dp, bottom = 12.dp),
                    ) { app ->
                        LaunchTile(app, settings.iconSize.dp, onLaunch = { actions.launch(app) }) { listOf(ContextMenuItem("Aç") { actions.launch(app) }) }
                    }
                }
            }
        },
    )
}

@OptIn(ExperimentalComposeUiApi::class)
private fun Modifier.desktopClicks(onMenu: (Offset) -> Unit, onClick: () -> Unit): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            val e = awaitPointerEvent()
            if (e.type == PointerEventType.Press && e.changes.none { it.isConsumed }) {
                if (e.button == PointerButton.Secondary) onMenu(e.changes.first().position) else onClick()
            }
        }
    }
}

/** Wallpaper, a glass clock and the files of the XDG desktop folder. Double click opens. */
@Composable
private fun DesktopView(items: List<DesktopItem>, showClock: Boolean, actions: DesktopActions) {
    val palette = LocalPalette.current
    val wallpaper = LocalWallpaper.current
    val root = LocalRootSize.current
    var selected by remember { mutableStateOf<String?>(null) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current
    Box(
        Modifier
            .fillMaxSize()
            .onSizeChanged { size = it }
            .drawBehind {
                if (wallpaper != null && root.width > 0) drawCover(wallpaper.sharp, root, Offset.Zero) else drawRect(fallbackGradient(palette.dark))
            }
            .desktopClicks(
                onMenu = {
                    selected = null
                    actions.openMenu(it)
                },
                onClick = {
                    selected = null
                    actions.onBackgroundClick()
                },
            ),
    ) {
        if (showClock) DesktopClock(Modifier.align(Alignment.TopEnd).padding(top = 36.dp, end = 40.dp))
        val rows = with(density) { ((size.height.toDp().value - 70) / CELL_H).toInt().coerceAtLeast(1) }
        items.forEachIndexed { index, item ->
            val col = index / rows
            val row = index % rows
            DesktopIcon(
                item = item,
                selected = selected == item.file.path,
                modifier = Modifier.offset(x = (16 + col * CELL_W).dp, y = (16 + row * CELL_H).dp)
                    .staggeredEntrance(index, key = item.file.path, stepMs = 50),
                onSelect = { selected = item.file.path },
                onOpen = { actions.open(item) },
            )
        }
    }
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun DesktopIcon(item: DesktopItem, selected: Boolean, modifier: Modifier, onSelect: () -> Unit, onOpen: () -> Unit) {
    var lastClick by remember { mutableLongStateOf(0L) }
    Column(
        modifier
            .width(CELL_W.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(fadingColor(Color.White.copy(alpha = if (selected) 0.22f else 0f)))
            .pointerInput(item.file.path) {
                awaitPointerEventScope {
                    while (true) {
                        val e = awaitPointerEvent()
                        if (e.type == PointerEventType.Press && e.button == PointerButton.Primary) {
                            val now = System.currentTimeMillis()
                            if (now - lastClick < 450) {
                                lastClick = 0
                                onOpen()
                            } else {
                                lastClick = now
                                onSelect()
                            }
                            e.changes.forEach { it.consume() }
                        } else if (e.type == PointerEventType.Press) {
                            onSelect()
                            e.changes.forEach { it.consume() }
                        }
                    }
                }
            }
            .padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val app = item.app
        if (app != null) {
            AppIcon(app, 52.dp)
        } else {
            NamedIcon(item.iconName, item.name, 52)
        }
        Text(
            item.name,
            color = Color.White,
            fontSize = 12.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            style = TextStyle(shadow = Shadow(Color.Black.copy(alpha = 0.7f), Offset(0f, 1f), 4f)),
        )
    }
}

@Composable
private fun NamedIcon(iconName: String, label: String, sizeDp: Int) {
    val resolver = LocalIconResolver.current
    val image by produceState<ImageBitmap?>(null, iconName, resolver) {
        value = if (resolver == null) null else withContext(Dispatchers.IO) { resolver.load(iconName) }
    }
    val current = image
    if (current != null) Image(current, label, Modifier.size(sizeDp.dp), filterQuality = FilterQuality.High) else MonogramIcon(label, sizeDp.dp)
}

@Composable
private fun DesktopClock(modifier: Modifier) {
    val palette = LocalPalette.current
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalDateTime.now()
            delay(1_000L - System.currentTimeMillis() % 1_000L)
        }
    }
    GlassSurface(modifier, shape = RoundedCornerShape(26.dp)) {
        Column(Modifier.padding(horizontal = 26.dp, vertical = 18.dp), horizontalAlignment = Alignment.End) {
            Text(now.format(DateTimeFormatter.ofPattern("HH:mm", TR)), color = palette.content, fontSize = 64.sp, fontWeight = FontWeight.Light)
            Text(
                now.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", TR)).replaceFirstChar { it.titlecase(TR) },
                color = palette.secondary,
                fontSize = 16.sp,
            )
        }
    }
}
