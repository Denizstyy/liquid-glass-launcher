package com.liquidglass.desktop.ui

import androidx.compose.ui.unit.IntSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liquidglass.code.CodeHoldRing
import com.liquidglass.code.CodeHoldState
import com.liquidglass.code.CodeSection
import com.liquidglass.code.CodeSuggestion
import com.liquidglass.code.CodeTheme
import com.liquidglass.code.CodeToolbox
import com.liquidglass.code.circleReveal
import com.liquidglass.code.codeModeHold
import com.liquidglass.code.fadingEdges
import com.liquidglass.desktop.model.DesktopApp
import com.liquidglass.desktop.model.MotionLevel
import com.liquidglass.desktop.system.WallpaperImages

/**
 * The user's own [home] and [code] mode over each other. Holding the main button on [home] for
 * three seconds opens the mode as a circle from under the pointer; [code] gets the function that
 * folds it back into its exit button. When the mode changes elsewhere (another window, a new
 * theme, a restart) the layers just switch.
 */
@Composable
fun CodeModeLayers(
    on: Boolean,
    canHold: () -> Boolean,
    onEnter: () -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
    home: @Composable () -> Unit,
    code: @Composable (exit: (Offset) -> Unit) -> Unit,
) {
    val motion = LocalMotion.current
    val hold = remember { CodeHoldState() }
    val reveal = remember { Animatable(if (on) 1f else 0f) }
    // Where the circle starts or ends; null when the change did not come from this window.
    var origin by remember { mutableStateOf<Offset?>(null) }
    LaunchedEffect(on) {
        val target = if (on) 1f else 0f
        if (origin == null || motion == MotionLevel.REDUCED) {
            reveal.snapTo(target)
        } else {
            reveal.animateTo(target, tween(if (on) 620 else 420, easing = FastOutSlowInEasing))
        }
        origin = null
    }
    val homeShown by remember { derivedStateOf { reveal.value < 1f } }
    val codeShown by remember { derivedStateOf { reveal.value > 0f } }
    Box(
        modifier.fillMaxSize().codeModeHold(hold, enabled = { !on && canHold() }) { at ->
            origin = at
            onEnter()
        },
    ) {
        if (homeShown) home()
        if (codeShown) {
            Box(Modifier.fillMaxSize().circleReveal({ reveal.value }, { origin ?: Offset.Unspecified })) {
                code { at ->
                    origin = at
                    onExit()
                }
            }
        }
        CodeHoldRing(hold)
    }
}

/** Colours and wallpaper for everything inside. */
@Composable
fun Look(palette: GlassPalette, wallpaper: WallpaperImages?, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalPalette provides palette, LocalWallpaper provides wallpaper, content = content)
}

/** The page of code behind the mode; plain until it has been painted. */
@Composable
fun Modifier.codePage(): Modifier {
    val page = LocalWallpaper.current
    return drawBehind {
        if (page != null) {
            drawCover(page.sharp, IntSize(size.width.toInt(), size.height.toInt()), Offset.Zero)
        } else {
            drawRect(Brush.verticalGradient(listOf(Color(CodeTheme.PAGE_TOP), Color(CodeTheme.PAGE_BOTTOM))))
        }
    }
}

/**
 * Installed security, network, terminal and coding apps, each kind on its own sheet of glass,
 * then well-known tools that are missing. [onExit] gets the middle of the "Çık" button.
 */
@Composable
fun CodeToolsView(
    tools: CodeToolbox<DesktopApp>,
    loading: Boolean,
    iconSize: Dp,
    onExit: (Offset) -> Unit,
    onSuggestion: (CodeSuggestion) -> Unit,
    modifier: Modifier = Modifier,
    tile: @Composable (DesktopApp) -> Unit,
) {
    Column(modifier.widthIn(max = 1240.dp).fillMaxWidth().padding(horizontal = 40.dp)) {
        Header(if (loading) "Uygulamalar yükleniyor…" else tools.summary, onExit)
        BoxWithConstraints(Modifier.weight(1f)) {
            val perRow = if (maxWidth >= 760.dp) 2 else 1
            val shelf = (maxWidth - GAP * (perRow - 1)) / perRow
            // Room for the label under each icon.
            val cell = iconSize * 1.5f + 20.dp
            LazyColumn(
                Modifier.fillMaxSize().fadingEdges(top = 10.dp, bottom = 24.dp),
                contentPadding = PaddingValues(top = 10.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(GAP),
            ) {
                items(tools.sections.chunked(perRow), key = { row -> row.joinToString { it.group.name } }) { row ->
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(GAP)) {
                        row.forEach { section ->
                            val width = if (row.size == 1) shelf * perRow else shelf
                            Shelf(section, ((width - 24.dp) / cell).toInt().coerceAtLeast(1), cell, Modifier.weight(1f).fillMaxHeight(), tile)
                        }
                    }
                }
                if (tools.suggestions.isNotEmpty()) {
                    item(key = "suggestions") { Suggestions(tools.suggestions, (maxWidth / 380.dp).toInt().coerceIn(1, 3), onSuggestion) }
                }
            }
        }
    }
}

private val GAP = 16.dp

@Composable
private fun Header(summary: String, onExit: (Offset) -> Unit) {
    val palette = LocalPalette.current
    var center by remember { mutableStateOf(Offset.Zero) }
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(start = 6.dp, end = 16.dp)) {
            Text("Yazılım modu", color = palette.content, fontSize = 28.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, maxLines = 1)
            Spacer(Modifier.height(2.dp))
            Text(summary, color = palette.secondary, fontSize = 14.sp)
        }
        Row(
            Modifier
                .onGloballyPositioned { center = it.boundsInRoot().center }
                .pressScale(interaction, 0.92f)
                .clip(RoundedCornerShape(50))
                .background(Color(CodeTheme.ACCENT))
                .background(fadingColor(Color.White.copy(alpha = if (hovered) 0.1f else 0f)))
                .hoverable(interaction)
                .clickable(interactionSource = interaction, indication = null, onClickLabel = "Yazılım modundan çık") { onExit(center) }
                .padding(horizontal = 20.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            GlyphIcon(Glyph.Close, Color.White, size = 15.dp)
            Text("Çık", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun ShelfTitle(text: String, color: Color) {
    Text(
        text,
        color = color,
        fontSize = 15.sp,
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp),
    )
}

@Composable
private fun Shelf(section: CodeSection<DesktopApp>, columns: Int, cell: Dp, modifier: Modifier, tile: @Composable (DesktopApp) -> Unit) {
    GlassSurface(modifier, shape = RoundedCornerShape(28.dp)) {
        Column {
            ShelfTitle(section.group.title, Color(CodeTheme.shelf(section.group)))
            Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                section.apps.chunked(columns).forEach { row ->
                    Row {
                        row.forEach { app -> Box(Modifier.width(cell), contentAlignment = Alignment.TopCenter) { tile(app) } }
                    }
                }
            }
        }
    }
}

@Composable
private fun Suggestions(tools: List<CodeSuggestion>, columns: Int, onOpen: (CodeSuggestion) -> Unit) {
    val palette = LocalPalette.current
    GlassSurface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp)) {
        Column(Modifier.padding(bottom = 12.dp)) {
            ShelfTitle("Eklenebilecek araçlar", palette.content)
            Spacer(Modifier.height(8.dp))
            tools.chunked(columns).forEach { row ->
                Row(Modifier.padding(horizontal = 8.dp)) {
                    row.forEach { tool -> Suggestion(tool, Modifier.weight(1f)) { onOpen(tool) } }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun Suggestion(tool: CodeSuggestion, modifier: Modifier, onOpen: () -> Unit) {
    val palette = LocalPalette.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Row(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(fadingColor(palette.content.copy(alpha = if (hovered) 0.08f else 0f)))
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(interactionSource = interaction, indication = null, onClickLabel = "${tool.source} sayfasını aç", onClick = onOpen)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(tool.name, color = Color(CodeTheme.shelf(tool.group)), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(tool.about, color = palette.content, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Text(tool.source, color = palette.secondary, fontSize = 13.sp, maxLines = 1)
    }
}
