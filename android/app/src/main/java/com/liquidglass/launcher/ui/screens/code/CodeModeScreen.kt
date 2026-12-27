package com.liquidglass.launcher.ui.screens.code

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liquidglass.code.CodeSection
import com.liquidglass.code.CodeSuggestion
import com.liquidglass.code.CodeTheme
import com.liquidglass.code.CodeToolbox
import com.liquidglass.code.fadingEdges
import com.liquidglass.launcher.model.AppInfo
import com.liquidglass.launcher.ui.components.AppIconView
import com.liquidglass.launcher.ui.components.GlassPillButton
import com.liquidglass.launcher.ui.components.Glyph
import com.liquidglass.launcher.ui.components.TiniAiButton
import com.liquidglass.launcher.ui.components.glassTapTarget
import com.liquidglass.launcher.ui.components.launcherItemGestures
import com.liquidglass.launcher.ui.components.pressBounce
import com.liquidglass.launcher.ui.glass.GlassSurface
import com.liquidglass.launcher.ui.theme.LocalGlassStyle

private val Mono = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)

/**
 * The home screen while code mode is on: installed security, network, terminal and coding apps,
 * each kind on its own sheet of glass, then well-known tools that are missing. [onExit] gets the
 * middle of the "Çık" button, where the mode folds away to.
 */
@Composable
fun CodeModeScreen(
    tools: CodeToolbox<AppInfo>,
    iconSize: Dp,
    assistantEnabled: Boolean,
    onExit: (Offset) -> Unit,
    onAppTap: (AppInfo, Rect?) -> Unit,
    onAppLongPress: (AppInfo) -> Unit,
    onSuggestion: (CodeSuggestion) -> Unit,
    onSearch: () -> Unit,
    onAssistant: () -> Unit,
    modifier: Modifier = Modifier,
    banner: @Composable () -> Unit = {},
) {
    Column(
        modifier
            .fillMaxSize()
            // The user's own home screen may still be underneath while the mode opens or closes.
            .pointerInput(Unit) {}
            .statusBarsPadding()
            .navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Header(tools.summary, onExit)
        BoxWithConstraints(Modifier.weight(1f).widthIn(max = 640.dp).fillMaxWidth()) {
            val columns = ((maxWidth - 40.dp) / (iconSize + 24.dp)).toInt().coerceIn(3, 7)
            val rows = remember(tools.sections, columns) { shelfRows(tools.sections, columns) }
            LazyColumn(
                modifier = Modifier.fillMaxSize().fadingEdges(top = 10.dp, bottom = 26.dp),
                contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 26.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(rows, key = { row -> row.joinToString { it.group.name } }) { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.forEach { section ->
                            Shelf(
                                section = section,
                                columns = if (row.size == 1) columns else 2,
                                iconSize = iconSize,
                                onAppTap = onAppTap,
                                onAppLongPress = onAppLongPress,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
                if (tools.suggestions.isNotEmpty()) {
                    item(key = "suggestions") { Suggestions(tools.suggestions, onSuggestion) }
                }
            }
        }
        Box(Modifier.widthIn(max = 640.dp).padding(horizontal = 14.dp)) { banner() }
        Row(
            Modifier.padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            GlassPillButton(onClick = onSearch, glyph = Glyph.Search, text = "Ara")
            if (assistantEnabled) TiniAiButton(onClick = onAssistant)
        }
    }
}

@Composable
private fun Header(summary: String, onExit: (Offset) -> Unit) {
    val style = LocalGlassStyle.current
    var exitCenter by remember { mutableStateOf(Offset.Zero) }
    Row(
        Modifier
            .widthIn(max = 640.dp)
            .fillMaxWidth()
            .padding(start = 22.dp, end = 16.dp, top = 14.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                "Yazılım modu",
                style = Mono,
                fontSize = 24.sp,
                color = style.content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() },
            )
            Spacer(Modifier.height(3.dp))
            Text(summary, style = MaterialTheme.typography.bodySmall, color = style.secondaryContent, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        GlassPillButton(
            onClick = { onExit(exitCenter) },
            glyph = Glyph.Close,
            text = "Çık",
            accent = true,
            modifier = Modifier.onGloballyPositioned { exitCenter = it.boundsInRoot().center },
        )
    }
}

@Composable
private fun ShelfTitle(text: String, color: Color) {
    Text(
        text,
        style = Mono,
        fontSize = 14.sp,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(start = 16.dp, end = 12.dp, top = 14.dp).semantics { heading() },
    )
}

/** Two neighbouring shelves with only an app or two each (one line of icons) share a row instead of leaving it mostly empty. */
private fun shelfRows(sections: List<CodeSection<AppInfo>>, columns: Int): List<List<CodeSection<AppInfo>>> {
    val rows = ArrayList<List<CodeSection<AppInfo>>>()
    var i = 0
    while (i < sections.size) {
        val next = sections.getOrNull(i + 1)
        if (columns >= 4 && next != null && sections[i].apps.size <= 2 && next.apps.size <= 2) {
            rows += listOf(sections[i], next)
            i += 2
        } else {
            rows += listOf(sections[i])
            i++
        }
    }
    return rows
}

@Composable
private fun Shelf(
    section: CodeSection<AppInfo>,
    columns: Int,
    iconSize: Dp,
    onAppTap: (AppInfo, Rect?) -> Unit,
    onAppLongPress: (AppInfo) -> Unit,
    modifier: Modifier = Modifier,
) {
    val style = LocalGlassStyle.current
    GlassSurface(modifier, shape = RoundedCornerShape(28.dp)) {
        Column {
            ShelfTitle(section.group.title, Color(CodeTheme.shelf(section.group)))
            Column(
                Modifier.padding(start = 6.dp, end = 6.dp, top = 12.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                section.apps.chunked(columns).forEach { row ->
                    Row(Modifier.fillMaxWidth()) {
                        row.forEach { app ->
                            Box(
                                Modifier
                                    .weight(1f)
                                    .launcherItemGestures(
                                        key = app.key,
                                        allowDragStart = { false },
                                        onTap = { bounds -> onAppTap(app, bounds) },
                                        onDragStart = { onAppLongPress(app) },
                                        onMenu = { onAppLongPress(app) },
                                    ),
                                contentAlignment = Alignment.TopCenter,
                            ) {
                                AppIconView(app, iconSize, showLabel = true, modifier = Modifier.pressBounce(), labelColor = style.content)
                            }
                        }
                        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Suggestions(suggestions: List<CodeSuggestion>, onOpen: (CodeSuggestion) -> Unit) {
    val style = LocalGlassStyle.current
    GlassSurface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp)) {
        Column(Modifier.padding(bottom = 8.dp)) {
            ShelfTitle("Eklenebilecek araçlar", style.content)
            Spacer(Modifier.height(4.dp))
            suggestions.forEach { tool ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .glassTapTarget { onOpen(tool) }
                        .padding(horizontal = 16.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(tool.name, style = MaterialTheme.typography.titleSmall, color = Color(CodeTheme.shelf(tool.group)), maxLines = 1)
                        Text(tool.about, style = MaterialTheme.typography.bodySmall, color = style.content, maxLines = 2)
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(tool.source, style = MaterialTheme.typography.labelMedium, color = style.secondaryContent, maxLines = 1)
                }
            }
        }
    }
}
