package com.liquidglass.desktop.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ContextMenuArea
import androidx.compose.foundation.ContextMenuItem
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.maxLengthTrim
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liquidglass.desktop.model.AppCategory
import com.liquidglass.desktop.model.DesktopApp
import com.liquidglass.desktop.model.ViewMode
import com.liquidglass.desktop.state.LauncherUiState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/** Everything the screen can ask for; implemented by the view model (or a fake in tests). */
interface LauncherActions {
    fun launch(app: DesktopApp)
    fun onQueryChange(query: String)
    fun launchSelected()
    fun setPage(page: Int)
    fun setViewMode(mode: ViewMode)
    fun openCategory(category: AppCategory?)
    fun onBackgroundClick()
    fun toggleFavorite(app: DesktopApp)
    fun moveFavorite(app: DesktopApp, delta: Int)
    fun openSettings(open: Boolean)
    fun mediaPlayPause()
    fun mediaNext()
    fun mediaPrevious()
}

private val TurkishLocale: Locale = Locale.forLanguageTag("tr")

@Composable
fun LauncherScreen(
    state: LauncherUiState,
    actions: LauncherActions,
    searchFocus: FocusRequester,
    onSearchFocusChanged: (Boolean) -> Unit,
    message: String?,
    settingsContent: @Composable () -> Unit,
) {
    val palette = GlassPalette.of(state.settings.theme)
    var rootSize by remember { mutableStateOf(IntSize.Zero) }
    CompositionLocalProvider(
        LocalPalette provides palette,
        LocalGlassIntensity provides state.settings.glassIntensity,
        LocalWallpaper provides state.wallpaper,
        LocalRootSize provides rootSize,
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .onSizeChanged { rootSize = it }
                .drawBehind {
                    val wp = state.wallpaper
                    if (wp != null && rootSize.width > 0) {
                        drawCover(wp.blurred, rootSize, Offset.Zero)
                    } else {
                        drawRect(fallbackGradient(palette.dark))
                    }
                    drawRect(palette.scrim)
                }
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                    actions.onBackgroundClick()
                },
        ) {
            Column(Modifier.fillMaxSize().padding(top = 36.dp, bottom = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                SearchField(state, actions, searchFocus, onSearchFocusChanged)
                Spacer(Modifier.height(18.dp))
                if (state.query.isNotBlank()) {
                    SearchResults(state, actions, Modifier.weight(1f))
                } else {
                    ModeSwitch(state.viewMode, actions::setViewMode)
                    Spacer(Modifier.height(16.dp))
                    if (state.settings.showWidgets && state.viewMode == ViewMode.HOME) {
                        WidgetRow(state, actions)
                        Spacer(Modifier.height(18.dp))
                    }
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        when {
                            state.loading -> CenterNote("Uygulamalar yükleniyor…")
                            state.apps.isEmpty() -> CenterNote("Hiç uygulama bulunamadı. ~/.local/share/applications ve /usr/share/applications klasörlerini kontrol edin.")
                            state.viewMode == ViewMode.HOME -> HomePages(state, actions)
                            else -> LibraryGrid(state, actions)
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Dock(state, actions)
            }

            // Settings button, top right.
            GlassSurface(
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 36.dp, end = 28.dp).size(44.dp)
                    .clickable { actions.openSettings(true) },
                shape = CircleShape,
                contentAlignment = Alignment.Center,
            ) { GlyphIcon(Glyph.Settings, palette.content, size = 20.dp) }

            state.openCategory?.let { category ->
                CategoryOverlay(category, state.library.firstOrNull { it.first == category }?.second.orEmpty(), state, actions)
            }

            AnimatedVisibility(
                visible = state.settingsOpen,
                enter = fadeIn() + scaleIn(initialScale = 0.96f),
                exit = fadeOut() + scaleOut(targetScale = 0.96f),
            ) { settingsContent() }

            AnimatedVisibility(
                visible = message != null,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 140.dp),
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                GlassSurface(shape = RoundedCornerShape(18.dp), tintBoost = 0.2f) {
                    Text(message.orEmpty(), color = palette.content, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
                }
            }
        }
    }
}

@Composable
private fun CenterNote(text: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(text, color = LocalPalette.current.secondary, fontSize = 16.sp, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 520.dp))
    }
}

@Composable
private fun SearchField(
    state: LauncherUiState,
    actions: LauncherActions,
    focus: FocusRequester,
    onFocusChanged: (Boolean) -> Unit,
) {
    val palette = LocalPalette.current
    LaunchedEffect(state.focusSearchTick, state.visible) {
        if (state.visible) {
            delay(60)
            try {
                focus.requestFocus()
            } catch (e: IllegalStateException) {
                // Not attached yet; the next show retries.
            }
        }
    }
    val fieldState = rememberTextFieldState(state.query)
    LaunchedEffect(fieldState) {
        snapshotFlow { fieldState.text.toString() }.collect { text -> if (text != state.query) actions.onQueryChange(text) }
    }
    LaunchedEffect(state.query) {
        if (fieldState.text.toString() != state.query) fieldState.setTextAndPlaceCursorAtEnd(state.query)
    }
    GlassSurface(
        modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(0.5f).height(52.dp),
        shape = RoundedCornerShape(26.dp),
    ) {
        Row(Modifier.fillMaxSize().padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            GlyphIcon(Glyph.Search, palette.secondary, size = 18.dp)
            Spacer(Modifier.width(12.dp))
            Box(Modifier.weight(1f)) {
                if (state.query.isEmpty()) {
                    Text("Ara", color = palette.secondary, fontSize = 17.sp)
                }
                BasicTextField(
                    state = fieldState,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    inputTransformation = InputTransformation.maxLengthTrim(80),
                    textStyle = TextStyle(color = palette.content, fontSize = 17.sp),
                    cursorBrush = SolidColor(palette.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    onKeyboardAction = { actions.launchSelected() },
                    modifier = Modifier.fillMaxWidth().focusRequester(focus).onFocusChanged { onFocusChanged(it.isFocused) },
                )
            }
            if (state.query.isNotEmpty()) {
                Box(Modifier.size(24.dp).clip(CircleShape).clickable { actions.onQueryChange("") }, contentAlignment = Alignment.Center) {
                    GlyphIcon(Glyph.Close, palette.secondary, size = 14.dp)
                }
            }
        }
    }
}

@Composable
private fun ModeSwitch(mode: ViewMode, onSelect: (ViewMode) -> Unit) {
    val palette = LocalPalette.current
    GlassSurface(shape = RoundedCornerShape(20.dp)) {
        Row(Modifier.padding(4.dp)) {
            ViewMode.entries.forEach { m ->
                val selected = m == mode
                Row(
                    Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (selected) palette.content.copy(alpha = 0.16f) else Color.Transparent)
                        .clickable { onSelect(m) }
                        .padding(horizontal = 16.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlyphIcon(if (m == ViewMode.HOME) Glyph.Grid else Glyph.Library, if (selected) palette.content else palette.secondary, size = 14.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(m.displayName, color = if (selected) palette.content else palette.secondary, fontSize = 14.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
                }
            }
        }
    }
}

// --------------------------------------------------------------------- widgets

@Composable
private fun WidgetRow(state: LauncherUiState, actions: LauncherActions) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        ClockWidget()
        state.battery?.let { BatteryWidget(it.percent, it.charging) }
        state.media?.let { MediaWidget(it, actions) }
        if (state.settings.showSuggestions && state.suggestions.isNotEmpty()) SuggestionsWidget(state.suggestions.take(4), actions)
    }
}

@Composable
private fun ClockWidget() {
    val palette = LocalPalette.current
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            value = System.currentTimeMillis()
            delay(1_000L - value % 1_000L)
        }
    }
    GlassSurface(Modifier.height(96.dp), shape = RoundedCornerShape(26.dp)) {
        Column(Modifier.padding(horizontal = 22.dp, vertical = 12.dp), verticalArrangement = Arrangement.Center) {
            Text(
                SimpleDateFormat("EEEE, d MMMM", TurkishLocale).format(Date(now)).replaceFirstChar { it.titlecase(TurkishLocale) },
                color = palette.secondary,
                fontSize = 13.sp,
            )
            Text(SimpleDateFormat("HH:mm", TurkishLocale).format(Date(now)), color = palette.content, fontSize = 44.sp, fontWeight = FontWeight.Light)
        }
    }
}

@Composable
private fun BatteryWidget(percent: Int, charging: Boolean) {
    val palette = LocalPalette.current
    val color = when {
        charging -> Color(0xFF34C759)
        percent <= 20 -> Color(0xFFFF453A)
        else -> palette.content
    }
    GlassSurface(Modifier.size(96.dp), shape = RoundedCornerShape(26.dp), contentAlignment = Alignment.Center) {
        Box(contentAlignment = Alignment.Center) {
            androidx.compose.foundation.Canvas(Modifier.size(68.dp)) {
                drawArc(palette.content.copy(alpha = 0.15f), 0f, 360f, false, style = androidx.compose.ui.graphics.drawscope.Stroke(7.dp.toPx()))
                drawArc(color, -90f, 360f * percent / 100f, false, style = androidx.compose.ui.graphics.drawscope.Stroke(7.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (charging) GlyphIcon(Glyph.Bolt, color, size = 12.dp)
                Text("%$percent", color = palette.content, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun MediaWidget(media: com.liquidglass.desktop.model.MediaInfo, actions: LauncherActions) {
    val palette = LocalPalette.current
    GlassSurface(Modifier.height(96.dp).width(300.dp), shape = RoundedCornerShape(26.dp)) {
        Row(Modifier.fillMaxSize().padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Şimdi Çalıyor", color = palette.secondary, fontSize = 11.sp)
                Text(media.title, color = palette.content, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (media.artist.isNotBlank()) Text(media.artist, color = palette.secondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            RoundButton(Glyph.Previous, actions::mediaPrevious)
            RoundButton(if (media.playing) Glyph.Pause else Glyph.Play, actions::mediaPlayPause, big = true)
            RoundButton(Glyph.Next, actions::mediaNext)
        }
    }
}

@Composable
private fun RoundButton(glyph: Glyph, onClick: () -> Unit, big: Boolean = false) {
    val palette = LocalPalette.current
    Box(Modifier.size(if (big) 40.dp else 32.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        GlyphIcon(glyph, palette.content, size = if (big) 20.dp else 15.dp)
    }
}

@Composable
private fun SuggestionsWidget(apps: List<DesktopApp>, actions: LauncherActions) {
    val palette = LocalPalette.current
    GlassSurface(Modifier.height(96.dp), shape = RoundedCornerShape(26.dp)) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            Text("Sık Kullanılanlar", color = palette.secondary, fontSize = 11.sp)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                apps.forEach { app ->
                    Box(Modifier.clip(RoundedCornerShape(12.dp)).clickable { actions.launch(app) }) { AppIcon(app, 48.dp) }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ home pages

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun HomePages(state: LauncherUiState, actions: LauncherActions) {
    val pages = remember(state.apps, state.pageSize) { state.apps.chunked(state.pageSize).ifEmpty { listOf(emptyList()) } }
    val pagerState = rememberPagerState(initialPage = state.page.coerceIn(0, pages.size - 1)) { pages.size }
    LaunchedEffect(state.page, pages.size) {
        val target = state.page.coerceIn(0, pages.size - 1)
        if (pagerState.currentPage != target) pagerState.animateScrollToPage(target)
    }
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.distinctUntilChanged().collect { actions.setPage(it) }
    }
    var lastWheel by remember { mutableLongStateOf(0L) }
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .pointerInput(pages.size) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.type != PointerEventType.Scroll) continue
                            val delta = event.changes.firstOrNull()?.scrollDelta ?: continue
                            val d = if (abs(delta.x) > abs(delta.y)) delta.x else delta.y
                            val now = System.currentTimeMillis()
                            if (abs(d) >= 0.5f && now - lastWheel > 380) {
                                lastWheel = now
                                actions.setPage(pagerState.currentPage + if (d > 0) 1 else -1)
                            }
                            event.changes.forEach { it.consume() }
                        }
                    }
                },
            key = { it },
        ) { index ->
            AppGrid(pages[index], state, actions)
        }
        if (pages.size > 1) {
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pages.indices.forEach { i ->
                    val selected = i == pagerState.currentPage
                    Box(
                        Modifier.size(if (selected) 9.dp else 7.dp).clip(CircleShape)
                            .background(LocalPalette.current.content.copy(alpha = if (selected) 0.95f else 0.35f))
                            .clickable { actions.setPage(i) },
                    )
                }
            }
        }
    }
}

@Composable
private fun AppGrid(apps: List<DesktopApp>, state: LauncherUiState, actions: LauncherActions) {
    val columns = state.settings.columns
    val iconSize = state.settings.iconSize.dp
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 48.dp), contentAlignment = Alignment.TopCenter) {
        val cellWidth = (maxWidth / columns).coerceAtMost(iconSize * 2.2f)
        val cellHeight = (maxHeight / state.settings.rows).coerceAtMost(iconSize * 2f)
        Column {
            apps.chunked(columns).forEach { row ->
                Row {
                    row.forEach { app ->
                        Box(Modifier.width(cellWidth).height(cellHeight), contentAlignment = Alignment.Center) {
                            AppTile(app, iconSize, state.isFavorite(app), actions)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppTile(app: DesktopApp, iconSize: androidx.compose.ui.unit.Dp, favorite: Boolean, actions: LauncherActions, showLabel: Boolean = true) {
    val palette = LocalPalette.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val scale by animateFloatAsState(if (hovered) 1.08f else 1f)
    ContextMenuArea(items = {
        listOf(
            ContextMenuItem("Aç") { actions.launch(app) },
            ContextMenuItem(if (favorite) "Dock'tan kaldır" else "Dock'a sabitle") { actions.toggleFavorite(app) },
        )
    }) {
        Column(
            Modifier
                .hoverable(interaction)
                .clip(RoundedCornerShape(18.dp))
                .clickable(interactionSource = interaction, indication = null) { actions.launch(app) }
                .padding(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.graphicsLayer { scaleX = scale; scaleY = scale }) { AppIcon(app, iconSize) }
            if (showLabel) {
                Spacer(Modifier.height(6.dp))
                Text(
                    app.name,
                    color = palette.content,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(iconSize * 1.5f),
                )
            }
        }
    }
}

// --------------------------------------------------------------------- library

@Composable
private fun LibraryGrid(state: LauncherUiState, actions: LauncherActions) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(250.dp),
        modifier = Modifier.fillMaxSize().padding(horizontal = 48.dp),
        contentPadding = PaddingValues(bottom = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        items(state.library, key = { it.first.name }) { (category, apps) ->
            CategoryCard(category, apps, actions)
        }
    }
}

@Composable
private fun CategoryCard(category: AppCategory, apps: List<DesktopApp>, actions: LauncherActions) {
    val palette = LocalPalette.current
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        GlassSurface(Modifier.size(230.dp), shape = RoundedCornerShape(32.dp)) {
            Column(Modifier.fillMaxSize().padding(18.dp), verticalArrangement = Arrangement.SpaceBetween) {
                for (r in 0 until 2) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        for (c in 0 until 2) {
                            val index = r * 2 + c
                            Box(Modifier.size(88.dp), contentAlignment = Alignment.Center) {
                                if (index == 3 && apps.size > 4) {
                                    MiniCluster(apps.drop(3).take(4)) { actions.openCategory(category) }
                                } else {
                                    apps.getOrNull(index)?.let { app ->
                                        Box(Modifier.clip(RoundedCornerShape(18.dp)).clickable { actions.launch(app) }) { AppIcon(app, 80.dp) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(category.title, color = palette.content, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun MiniCluster(apps: List<DesktopApp>, onClick: () -> Unit) {
    Column(
        Modifier.size(84.dp).clip(RoundedCornerShape(18.dp)).clickable(onClick = onClick).padding(4.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        apps.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                row.forEach { AppIcon(it, 36.dp) }
            }
        }
    }
}

@Composable
private fun CategoryOverlay(category: AppCategory, apps: List<DesktopApp>, state: LauncherUiState, actions: LauncherActions) {
    val palette = LocalPalette.current
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.25f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { actions.openCategory(null) },
        contentAlignment = Alignment.Center,
    ) {
        GlassSurface(
            Modifier.fillMaxWidth(0.7f).fillMaxSize(0.72f)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { },
            shape = RoundedCornerShape(36.dp),
            tintBoost = 0.1f,
        ) {
            Column(Modifier.fillMaxSize().padding(28.dp)) {
                Text(category.title, color = palette.content, fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(16.dp))
                LazyVerticalGrid(columns = GridCells.Adaptive(130.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(apps, key = { it.id }) { app ->
                        Box(contentAlignment = Alignment.Center) { AppTile(app, 64.dp, state.isFavorite(app), actions) }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------- search

@Composable
private fun SearchResults(state: LauncherUiState, actions: LauncherActions, modifier: Modifier) {
    val palette = LocalPalette.current
    val listState = rememberLazyListState()
    LaunchedEffect(state.selectedIndex) {
        if (state.results.isNotEmpty()) listState.animateScrollToItem(state.selectedIndex.coerceAtLeast(0))
    }
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        GlassSurface(Modifier.widthIn(max = 680.dp).fillMaxWidth(0.6f).heightIn(max = 560.dp), shape = RoundedCornerShape(28.dp), tintBoost = 0.08f) {
            if (state.results.isEmpty()) {
                Text("\"${state.query}\" için sonuç yok", color = palette.secondary, fontSize = 15.sp, modifier = Modifier.padding(24.dp))
            } else {
                LazyColumn(state = listState, contentPadding = PaddingValues(8.dp)) {
                    itemsIndexed(state.results, key = { _, app -> app.id }) { index, app ->
                        val selected = index == state.selectedIndex
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                                .background(if (selected) palette.selection else Color.Transparent)
                                .clickable { actions.launch(app) }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AppIcon(app, 40.dp)
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(app.name, color = palette.content, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val sub = app.comment ?: app.genericName
                                if (sub != null) Text(sub, color = palette.secondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (selected) Text("↵", color = palette.secondary, fontSize = 16.sp)
                        }
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------------ dock

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Dock(state: LauncherUiState, actions: LauncherActions) {
    val palette = LocalPalette.current
    val apps = state.favorites
    GlassSurface(shape = RoundedCornerShape(30.dp), tintBoost = 0.04f) {
        if (apps.isEmpty()) {
            Text(
                "Dock'a eklemek için bir uygulamaya sağ tıklayın",
                color = palette.secondary,
                fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 22.dp),
            )
        } else {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) {
                apps.forEachIndexed { index, app ->
                    val interaction = remember(app.id) { MutableInteractionSource() }
                    val hovered by interaction.collectIsHoveredAsState()
                    val scale by animateFloatAsState(if (hovered) 1.32f else 1f)
                    ContextMenuArea(items = {
                        buildList {
                            add(ContextMenuItem("Aç") { actions.launch(app) })
                            if (index > 0) add(ContextMenuItem("Sola taşı") { actions.moveFavorite(app, -1) })
                            if (index < apps.size - 1) add(ContextMenuItem("Sağa taşı") { actions.moveFavorite(app, 1) })
                            add(ContextMenuItem("Dock'tan kaldır") { actions.toggleFavorite(app) })
                        }
                    }) {
                        Box(
                            Modifier
                                .hoverable(interaction)
                                .graphicsLayer {
                                    scaleX = scale
                                    scaleY = scale
                                    transformOrigin = TransformOrigin(0.5f, 1f)
                                }
                                .clip(RoundedCornerShape(16.dp))
                                .clickable(interactionSource = interaction, indication = null) { actions.launch(app) },
                        ) { AppIcon(app, 56.dp) }
                    }
                }
            }
        }
    }
}
