package com.liquidglass.desktop.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ContextMenuArea
import androidx.compose.foundation.ContextMenuItem
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Typeface
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liquidglass.desktop.desktop.FileIcons
import com.liquidglass.desktop.desktop.IconResolver
import com.liquidglass.desktop.model.DesktopApp
import com.liquidglass.desktop.state.LauncherUiState
import com.liquidglass.desktop.state.search.Providers
import com.liquidglass.desktop.state.search.SearchGroup
import com.liquidglass.desktop.state.search.SearchHit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.FontStyle

private val ROW = 56.dp

/** Follows a character that also exists as plain text ("❤") when the colored emoji is meant. */
private const val COLORED = '\uFE0F'

/** Skia takes the first font that has such a character, which is usually a text font. */
private val EmojiFont: FontFamily? by lazy {
    FontMgr.default.matchFamilyStyle("Noto Color Emoji", FontStyle.NORMAL)?.let { FontFamily(Typeface(it)) }
}

@Composable
internal fun SearchResults(state: LauncherUiState, actions: LauncherActions, modifier: Modifier) {
    val palette = LocalPalette.current
    val listState = rememberLazyListState()
    val hits = state.hits
    // Titles sit between the results, so a result's place in the list is not its number.
    val places = remember(state.groups) {
        buildList {
            var at = 0
            for (group in state.groups) {
                at++
                repeat(group.hits.size) { add(at++) }
            }
        }
    }
    LaunchedEffect(state.selectedIndex, places.isEmpty()) {
        val place = places.getOrNull(state.selectedIndex) ?: return@LaunchedEffect
        val shown = listState.layoutInfo
        val row = shown.visibleItemsInfo.firstOrNull { it.index == place }
        val whole = row != null && row.offset >= shown.viewportStartOffset && row.offset + row.size <= shown.viewportEndOffset
        if (!whole || state.selectedIndex == 0) listState.animateScrollToItem(if (state.selectedIndex == 0) 0 else place)
    }
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        val rows = (maxHeight / ROW).toInt()
        LaunchedEffect(rows) { actions.setResultRows(rows) }
        GlassSurface(Modifier.widthIn(max = 680.dp).fillMaxWidth(0.6f).heightIn(max = maxHeight), shape = RoundedCornerShape(28.dp), tintBoost = 0.08f) {
            Column {
                if (state.assistantAvailable) AskAssistantRow(state.query, highlighted = hits.isEmpty() && !state.searching) { actions.askAssistant(state.query) }
                if (hits.isEmpty()) {
                    val text = when {
                        state.searching -> "Aranıyor…"
                        state.assistantAvailable -> "\"${state.query}\" için sonuç yok. Enter ile asistana sorabilirsin."
                        else -> "\"${state.query}\" için sonuç yok"
                    }
                    Text(text, color = palette.secondary, fontSize = 15.sp, modifier = Modifier.padding(24.dp))
                } else {
                    LazyColumn(state = listState, contentPadding = PaddingValues(8.dp)) {
                        var number = 0
                        for (group in state.groups) {
                            item(key = "title:" + group.id) { GroupTitle(group, actions) }
                            for (hit in group.hits) {
                                val index = number++
                                item(key = hit.key) {
                                    HitRow(hit, index, selected = index == state.selectedIndex, state, actions, Modifier.animateItem())
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Where the results below come from. For another application it is also the way into it. */
@Composable
private fun GroupTitle(group: SearchGroup, actions: LauncherActions) {
    val palette = LocalPalette.current
    val open = if (group.external != null) Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClickLabel = "${group.title} içinde ara") { actions.continueSearchIn(group) } else Modifier
    Row(Modifier.padding(start = 8.dp, top = 6.dp, bottom = 2.dp).then(open).padding(horizontal = 6.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        group.app?.let {
            AppIcon(it, 18.dp)
            Spacer(Modifier.width(8.dp))
        }
        Text(group.title, color = palette.secondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        if (group.external != null) Text("  ›  uygulamada ara", color = palette.secondary, fontSize = 12.sp)
    }
}

@Composable
private fun HitRow(hit: SearchHit, index: Int, selected: Boolean, state: LauncherUiState, actions: LauncherActions, modifier: Modifier) {
    val palette = LocalPalette.current
    val selection by animateFloatAsState(if (selected) 1f else 0f, tween(160), label = "sel")
    val menu = when (hit) {
        is SearchHit.App -> {
            val onHome = state.isOnHome(hit.app)
            listOf(
                ContextMenuItem("Aç") { actions.launch(hit.app) },
                ContextMenuItem("Yeni pencere") { actions.open(hit, newWindow = true) },
                ContextMenuItem(if (onHome) "Ana ekrandan kaldır" else "Ana ekrana ekle") { actions.toggleHome(hit.app) },
            )
        }
        is SearchHit.FileHit -> listOf(
            ContextMenuItem("Aç") { actions.open(hit) },
            ContextMenuItem("Klasörde göster") { actions.showInFolder(hit) },
            ContextMenuItem("Yolu kopyala") { actions.copy(hit.file.path) },
        )
        else -> emptyList()
    }
    ContextMenuArea(items = { menu }, enabled = menu.isNotEmpty()) {
        Row(
            modifier.staggeredEntrance(index, key = state.query.take(1), stepMs = 25).fillMaxWidth().clip(RoundedCornerShape(18.dp))
                .background(palette.selection.copy(alpha = palette.selection.alpha * selection))
                .clickable { actions.open(hit) }
                .padding(horizontal = 14.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HitIcon(hit, state)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    title(hit),
                    color = palette.content,
                    fontSize = if (hit is SearchHit.Result) 20.sp else 16.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                // What turning something on means has to be readable to its end.
                detail(hit)?.let { Text(it, color = palette.secondary, fontSize = 13.sp, maxLines = if (hit is SearchHit.TurnOn) 3 else 1, overflow = TextOverflow.Ellipsis) }
            }
            if (selected) Text(if (hit is SearchHit.Result || hit is SearchHit.Emoji) "↵ kopyala" else "↵", color = palette.secondary, fontSize = 13.sp)
        }
    }
}

private fun title(hit: SearchHit): String = when (hit) {
    is SearchHit.App -> hit.app.name
    is SearchHit.Result -> hit.answer.text
    is SearchHit.Page -> hit.page.title
    is SearchHit.FileHit -> hit.file.name
    is SearchHit.Emoji -> hit.name
    is SearchHit.External -> hit.name
    is SearchHit.TurnOn -> hit.text
}

private val HOME: String = System.getProperty("user.home")

private fun detail(hit: SearchHit): String? = when (hit) {
    is SearchHit.App -> hit.app.comment ?: hit.app.genericName
    is SearchHit.Result -> hit.answer.detail
    is SearchHit.Page -> null
    is SearchHit.FileHit -> {
        val folder = hit.file.parent.orEmpty()
        if (folder == HOME || folder.startsWith("$HOME/")) "~" + folder.removePrefix(HOME) else folder
    }
    is SearchHit.Emoji -> null
    is SearchHit.External -> hit.description
    is SearchHit.TurnOn -> hit.detail
}

@Composable
private fun HitIcon(hit: SearchHit, state: LauncherUiState) {
    when (hit) {
        is SearchHit.App -> AppIcon(hit.app, 40.dp)
        is SearchHit.Emoji -> Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) { Text(hit.symbol, color = LocalPalette.current.content, fontSize = 26.sp, fontFamily = if (COLORED in hit.symbol) EmojiFont else null) }
        is SearchHit.Result, is SearchHit.TurnOn -> Tile(if (hit is SearchHit.Result && hit.source == Providers.ANSWERS) "=" else "₺")
        is SearchHit.FileHit -> LoadedIcon(hit.file, { it?.let(::FileIcons)?.load(hit.file, hit.folder) }) {
            GlyphTile(if (hit.folder) Glyph.Folder else Glyph.Library)
        }
        is SearchHit.Page -> LoadedIcon(hit.page.icon, { it?.load(hit.page.icon) }) { GlyphTile(Glyph.Settings) }
        is SearchHit.External -> LoadedIcon(hit.icon ?: hit.provider.desktopId, { it?.load(hit.icon) }) {
            val app = remember(hit.provider) { state.apps.firstOrNull { it.id == hit.provider.desktopId } }
            if (app != null) AppIcon(app, 40.dp) else MonogramIcon(hit.name, 40.dp)
        }
    }
}

@Composable
private fun LoadedIcon(key: Any, load: (IconResolver?) -> ImageBitmap?, otherwise: @Composable () -> Unit) {
    val resolver = LocalIconResolver.current
    val image by produceState<ImageBitmap?>(null, key, resolver) { value = withContext(Dispatchers.IO) { load(resolver) } }
    val current = image
    if (current == null) otherwise() else Image(current, contentDescription = null, modifier = Modifier.size(40.dp), filterQuality = FilterQuality.High)
}

@Composable
private fun GlyphTile(glyph: Glyph) {
    val palette = LocalPalette.current
    Box(Modifier.size(40.dp).clip(RoundedCornerShape(11.dp)).background(palette.content.copy(alpha = 0.1f)), contentAlignment = Alignment.Center) {
        GlyphIcon(glyph, palette.content, size = 20.dp)
    }
}

@Composable
private fun Tile(text: String) {
    val palette = LocalPalette.current
    Box(Modifier.size(40.dp).clip(RoundedCornerShape(11.dp)).background(palette.content.copy(alpha = 0.1f)), contentAlignment = Alignment.Center) {
        Text(text, color = palette.content, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun AskAssistantRow(query: String, highlighted: Boolean, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val interaction = remember { MutableInteractionSource() }
    Row(
        Modifier.padding(start = 8.dp, end = 8.dp, top = 8.dp).fillMaxWidth()
            .staggeredEntrance(0)
            .pressScale(interaction, 0.97f)
            .clip(RoundedCornerShape(18.dp))
            .background(if (highlighted) palette.selection else palette.content.copy(alpha = 0.05f))
            .shimmer(highlighted, palette.content.copy(alpha = 0.08f))
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(Brush.linearGradient(AURORA)), contentAlignment = Alignment.Center) {
            GlyphIcon(Glyph.Sparkle, Color.White, size = 18.dp)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text("Asistana sor", color = palette.content, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text("\u201c$query\u201d", color = palette.secondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(if (highlighted) "↵" else "Ctrl+Boşluk", color = palette.secondary, fontSize = 13.sp)
    }
}
