package com.liquidglass.launcher.ui.screens.library

import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.zIndex
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.unit.Density
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import com.liquidglass.launcher.ui.components.glide
import com.liquidglass.launcher.ui.components.Timing
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animateFloatAsState
import com.liquidglass.launcher.ui.components.sideways
import androidx.compose.animation.AnimatedContent
import com.liquidglass.launcher.ui.components.sheetExit
import com.liquidglass.launcher.ui.components.sheetEnter
import com.liquidglass.launcher.ui.components.held
import com.liquidglass.launcher.ui.components.LocalMotion
import androidx.compose.foundation.lazy.grid.itemsIndexed
import com.liquidglass.launcher.ui.components.staggeredEntrance
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.text.input.maxLengthTrim
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.drop
import com.liquidglass.launcher.data.apps.AlphaSection
import com.liquidglass.launcher.data.apps.AppSearchEngine
import com.liquidglass.launcher.data.apps.LibraryCategory
import com.liquidglass.launcher.data.apps.LibraryState
import com.liquidglass.launcher.model.AppInfo
import com.liquidglass.launcher.ui.components.AppIconImage
import com.liquidglass.launcher.ui.components.AppIconView
import com.liquidglass.launcher.ui.components.GlassGlyph
import com.liquidglass.launcher.ui.components.GlassPillButton
import com.liquidglass.launcher.ui.components.GlassSegmentedControl
import com.liquidglass.launcher.ui.components.Glyph
import com.liquidglass.launcher.ui.components.LauncherLabel
import com.liquidglass.launcher.ui.components.glassTapTarget
import com.liquidglass.launcher.ui.components.launcherItemGestures
import com.liquidglass.launcher.ui.glass.GlassSurface
import com.liquidglass.launcher.ui.theme.LocalGlassStyle

/**
 * App Library page (the page after the last home page): category glass cards, an expandable
 * category view and an A–Z list with an inline filter.
 */
@Composable
fun AppLibraryScreen(
    library: LibraryState,
    allApps: List<AppInfo>,
    iconSize: Dp,
    onAppTap: (AppInfo, Rect?) -> Unit,
    onAppLongPress: (AppInfo) -> Unit,
    /** Whether the pager rests on this page; read outside composition. */
    isInView: () -> Boolean,
    /** Something lies over the page, which Back then belongs to. */
    isCovered: Boolean,
) {
    val style = LocalGlassStyle.current
    var mode by rememberSaveable { mutableIntStateOf(0) }
    val filterState = rememberTextFieldState()
    val filter by remember { derivedStateOf { filterState.text.toString() } }
    LaunchedEffect(filterState) {
        // Typing a filter jumps to the A–Z list, where the filter applies.
        snapshotFlow { filterState.text.isNotEmpty() }.collect { if (it) mode = 1 }
    }
    var expandedCategory by remember { mutableStateOf<String?>(null) }
    // Looked up, so that the open category follows apps coming and going.
    val expanded = expandedCategory?.let { open -> library.categories.firstOrNull { it.name == open } }
    val motion = LocalMotion.current

    val inView by remember(isInView) { derivedStateOf(isInView) }
    BackHandler(enabled = expanded != null && inView && !isCovered) { expandedCategory = null }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(isInView) {
        // Going to another page puts the library back as it was.
        snapshotFlow(isInView).drop(1).collect { here ->
            if (!here) {
                expandedCategory = null
                filterState.clearText()
                focusManager.clearFocus()
            }
        }
    }

    // Glass shows the wallpaper through it, not the icons on this same page: they make way for the category.
    val behind = animateFloatAsState(if (expanded != null) 0f else 1f, glide(motion, Timing.FOLDER), label = "libraryBehind")

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().graphicsLayer { alpha = behind.value }.padding(horizontal = 16.dp)) {
            GlassSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp),
                shape = RoundedCornerShape(23.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    GlassGlyph(Glyph.Search, style.secondaryContent, size = 17.dp)
                    Spacer(Modifier.width(10.dp))
                    BasicTextField(
                        state = filterState,
                        lineLimits = TextFieldLineLimits.SingleLine,
                        inputTransformation = InputTransformation.maxLengthTrim(60),
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = style.content),
                        cursorBrush = SolidColor(style.accent),
                        modifier = Modifier.weight(1f).semantics { contentDescription = "Uygulama Kütüphanesi'nde ara" },
                        decorator = { inner ->
                            Box(contentAlignment = Alignment.CenterStart) {
                                if (filter.isEmpty()) {
                                    Text("Uygulama Kütüphanesi", style = MaterialTheme.typography.bodyLarge, color = style.secondaryContent, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                inner()
                            }
                        },
                    )
                    if (filter.isNotEmpty()) {
                        Box(Modifier.semantics { contentDescription = "Aramayı temizle" }.glassTapTarget { filterState.clearText() }) { GlassGlyph(Glyph.Close, style.secondaryContent, size = 15.dp) }
                    }
                }
            }
            GlassSegmentedControl(
                options = listOf("Kategoriler", "A–Z"),
                selectedIndex = mode,
                onSelect = { mode = it },
                modifier = Modifier.padding(vertical = 4.dp),
            )
            AnimatedContent(mode, Modifier.fillMaxSize(), transitionSpec = { sideways(motion, forward = targetState > initialState) }, label = "libraryMode") { shown ->
                if (shown == 0) {
                    LazyVerticalGrid(
                        columns = CategoryColumns,
                        contentPadding = PaddingValues(top = 6.dp, bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        itemsIndexed(library.categories, key = { _, it -> it.name }) { index, group ->
                            Box(
                                Modifier
                                    .animateItem()
                                    .staggeredEntrance(index, stepMs = 45),
                            ) {
                                CategoryCard(group, onAppTap = onAppTap, onAppLongPress = onAppLongPress, onExpand = { expandedCategory = group.name })
                            }
                        }
                    }
                } else {
                    val sections = remember(library.alphabetical, filter) { filterSections(library.alphabetical, filter) }
                    AlphabeticalList(sections, onAppTap, onAppLongPress, emptyText = if (allApps.isEmpty()) "Uygulamalar yükleniyor…" else "Eşleşen uygulama yok")
                }
            }
        }

        AnimatedVisibility(
            visible = expanded != null,
            enter = sheetEnter(motion, from = 0.88f),
            exit = sheetExit(motion),
        ) {
            // Keeps the category while the sheet fades out.
            val group = held(expanded, hold = expanded == null)
            if (group != null) {
                ExpandedCategory(group, iconSize, onAppTap, onAppLongPress, onClose = { expandedCategory = null })
            }
        }
    }
}

/** Two categories side by side on a phone, more where there is room. */
private val CategoryColumns = object : GridCells {
    override fun Density.calculateCrossAxisCellSizes(availableSize: Int, spacing: Int): List<Int> {
        val fitting = (availableSize + spacing) / (200.dp.roundToPx() + spacing)
        return with(GridCells.Fixed(fitting.coerceAtLeast(2))) { calculateCrossAxisCellSizes(availableSize, spacing) }
    }
}

/** Four apps side by side on a phone, more where there is room. */
private val AppColumns = object : GridCells {
    override fun Density.calculateCrossAxisCellSizes(availableSize: Int, spacing: Int): List<Int> {
        val fitting = (availableSize + spacing) / (112.dp.roundToPx() + spacing)
        return with(GridCells.Fixed(fitting.coerceAtLeast(4))) { calculateCrossAxisCellSizes(availableSize, spacing) }
    }
}

internal fun filterSections(sections: List<AlphaSection>, filter: String): List<AlphaSection> {
    val q = AppSearchEngine.normalize(filter)
    if (q.isEmpty()) return sections
    return sections.mapNotNull { section ->
        val apps = section.apps.filter { q in AppSearchEngine.normalize(it.label) || q in AppSearchEngine.normalize(it.ownLabel) }
        if (apps.isEmpty()) null else section.copy(apps = apps)
    }
}

@Composable
private fun CategoryCard(group: LibraryCategory, onAppTap: (AppInfo, Rect?) -> Unit, onAppLongPress: (AppInfo) -> Unit, onExpand: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        GlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f),
            shape = RoundedCornerShape(30.dp),
        ) {
            BoxWithConstraints(Modifier.fillMaxSize().padding(14.dp)) {
                val gap = 12.dp
                val cell = (maxWidth - gap) / 2
                val apps = group.apps
                Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                        LibraryIcon(apps.getOrNull(0), cell, onAppTap, onAppLongPress)
                        LibraryIcon(apps.getOrNull(1), cell, onAppTap, onAppLongPress)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                        LibraryIcon(apps.getOrNull(2), cell, onAppTap, onAppLongPress)
                        if (apps.size <= 4) {
                            LibraryIcon(apps.getOrNull(3), cell, onAppTap, onAppLongPress)
                        } else {
                            MiniCluster(group.name, apps.drop(3).take(4), cell, onExpand)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        LauncherLabel(group.name, maxWidth = 200.dp)
    }
}

@Composable
private fun LibraryIcon(app: AppInfo?, size: Dp, onAppTap: (AppInfo, Rect?) -> Unit, onAppLongPress: (AppInfo) -> Unit) {
    if (app == null) {
        Spacer(Modifier.size(size))
        return
    }
    Box(
        Modifier.semantics { contentDescription = app.label }.launcherItemGestures(
            key = app.key,
            allowDragStart = { false },
            onTap = { bounds -> onAppTap(app, bounds) },
            onDragStart = { onAppLongPress(app) },
            onMenu = { onAppLongPress(app) },
        ),
    ) {
        AppIconImage(app, size)
    }
}

@Composable
private fun MiniCluster(name: String, apps: List<AppInfo>, size: Dp, onExpand: () -> Unit) {
    val gap = size * 0.08f
    val mini = (size - gap) / 2
    Column(
        modifier = Modifier
            .size(size)
            .semantics { contentDescription = "$name: tümünü göster" }
            .glassTapTarget(onExpand),
        verticalArrangement = Arrangement.spacedBy(gap),
    ) {
        for (row in 0..1) {
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                for (col in 0..1) {
                    val app = apps.getOrNull(row * 2 + col)
                    if (app != null) AppIconImage(app, mini) else Spacer(Modifier.size(mini))
                }
            }
        }
    }
}

@Composable
private fun AlphabeticalList(sections: List<AlphaSection>, onAppTap: (AppInfo, Rect?) -> Unit, onAppLongPress: (AppInfo) -> Unit, emptyText: String) {
    val style = LocalGlassStyle.current
    GlassSurface(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 6.dp, bottom = 12.dp),
        shape = RoundedCornerShape(28.dp),
    ) {
        if (sections.isEmpty()) {
            Text(emptyText, style = MaterialTheme.typography.bodyMedium, color = style.secondaryContent, modifier = Modifier.padding(20.dp))
        }
        // Room to scroll the last rows out from under the keyboard.
        val keyboard = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
        val listState = rememberLazyListState()
        val scope = rememberCoroutineScope()
        val rail = sections.size >= MIN_RAIL_LETTERS && keyboard == 0.dp
        if (rail) {
            LetterRail(
                letters = sections.map { it.letter },
                onLetter = { chosen -> scope.launch { listState.scrollToItem(sections.take(chosen).sumOf { it.apps.size + 1 }) } },
                modifier = Modifier.align(Alignment.CenterEnd).zIndex(1f),
            )
        }
        LazyColumn(state = listState, contentPadding = PaddingValues(top = 8.dp, bottom = 8.dp + keyboard, end = if (rail) RAIL_WIDTH else 0.dp)) {
            sections.forEach { section ->
                item(key = "h_${section.letter}") {
                    Text(
                        section.letter,
                        style = MaterialTheme.typography.labelLarge,
                        color = style.accent,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 6.dp),
                    )
                }
                items(section.apps, key = { "a_${it.key}" }) { app ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .launcherItemGestures(
                                key = app.key,
                                allowDragStart = { false },
                                onTap = { bounds -> onAppTap(app, bounds) },
                                onDragStart = { onAppLongPress(app) },
                                onMenu = { onAppLongPress(app) },
                            )
                            .padding(horizontal = 18.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AppIconImage(app, 40.dp)
                        Spacer(Modifier.width(14.dp))
                        Text(app.label, style = MaterialTheme.typography.bodyLarge, color = style.content, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

private const val MIN_RAIL_LETTERS = 6
private val RAIL_WIDTH = 26.dp

/**
 * The letters down the edge of the list: touching or sliding over one jumps to it. Left out for
 * screen readers, which have the headings.
 */
@Composable
private fun LetterRail(letters: List<String>, onLetter: (Int) -> Unit, modifier: Modifier = Modifier) {
    val style = LocalGlassStyle.current
    val haptics = LocalHapticFeedback.current
    val latest by rememberUpdatedState(onLetter)
    var touched by remember(letters) { mutableIntStateOf(-1) }
    BoxWithConstraints(modifier.fillMaxHeight().width(RAIL_WIDTH).padding(vertical = 14.dp).clearAndSetSemantics { }) {
        val step = minOf(maxHeight / letters.size, 22.dp)
        val fontSize = with(LocalDensity.current) { (step * 0.62f).coerceAtMost(12.dp).toSp() }
        Column(
            Modifier
                .align(Alignment.Center)
                .pointerInput(letters) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        fun choose(y: Float) {
                            val index = (y / size.height * letters.size).toInt().coerceIn(0, letters.lastIndex)
                            if (index == touched) return
                            touched = index
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            latest(index)
                        }
                        down.consume()
                        choose(down.position.y)
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            change.consume()
                            if (!change.pressed) break
                            choose(change.position.y)
                        }
                        touched = -1
                    }
                },
        ) {
            letters.forEachIndexed { index, letter ->
                Box(Modifier.height(step).width(RAIL_WIDTH), contentAlignment = Alignment.Center) {
                    Text(
                        letter,
                        fontSize = fontSize,
                        lineHeight = fontSize,
                        fontWeight = if (index == touched) FontWeight.Bold else FontWeight.Medium,
                        color = if (index == touched) style.accent else style.secondaryContent,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun ExpandedCategory(group: LibraryCategory, iconSize: Dp, onAppTap: (AppInfo, Rect?) -> Unit, onAppLongPress: (AppInfo) -> Unit, onClose: () -> Unit) {
    val style = LocalGlassStyle.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures { onClose() } }
            .padding(12.dp),
        contentAlignment = Alignment.Center,
    ) {
        GlassSurface(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) { detectTapGestures { } },
            shape = RoundedCornerShape(36.dp),
            borderHighlightWidth = 1.2.dp,
        ) {
            Column(Modifier.fillMaxSize().padding(top = 16.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(group.name, style = MaterialTheme.typography.headlineSmall, color = style.content, modifier = Modifier.weight(1f))
                    GlassPillButton(onClick = onClose, glyph = Glyph.Close, contentDescription = "Kapat")
                }
                LazyVerticalGrid(
                    columns = AppColumns,
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    items(group.apps, key = { it.key }) { app ->
                        Box(contentAlignment = Alignment.TopCenter) {
                            AppIconView(
                                app = app,
                                iconSize = iconSize * 0.9f,
                                showLabel = true,
                                labelColor = style.content,
                                modifier = Modifier.launcherItemGestures(
                                    key = app.key,
                                    allowDragStart = { false },
                                    onTap = { bounds -> onAppTap(app, bounds) },
                                    onDragStart = { onAppLongPress(app) },
                                    onMenu = { onAppLongPress(app) },
                                ),
                            )
                        }
                    }
                }
            }
        }
    }
}
