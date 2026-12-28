package com.liquidglass.launcher.ui.components

import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.shape.CircleShape
import com.liquidglass.launcher.ui.screens.settings.SwatchRow
import com.liquidglass.launcher.model.AccentColor
import com.liquidglass.launcher.model.hexColorArgb
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.animation.core.Spring
import androidx.compose.foundation.text.input.maxLengthTrim
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import com.liquidglass.launcher.model.HomeItem
import com.liquidglass.launcher.ui.screens.home.DragDropState
import com.liquidglass.launcher.ui.screens.home.LayoutEngine
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.liquidglass.launcher.model.AppInfo
import com.liquidglass.launcher.model.FolderItem
import com.liquidglass.launcher.model.IconShape
import com.liquidglass.launcher.ui.glass.GlassSurface
import com.liquidglass.launcher.ui.glass.outline
import com.liquidglass.launcher.ui.theme.LocalGlassStyle

/** Folder tile on the home screen: glass in the shape of the icons with a 3×3 preview of its apps. */
@Composable
fun FolderIconView(
    folder: FolderItem,
    apps: Map<String, AppInfo>,
    iconSize: Dp,
    showLabel: Boolean,
    modifier: Modifier = Modifier,
    isMergeTarget: Boolean = false,
    badge: (@Composable () -> Unit)? = null,
    notificationCount: Int = 0,
) {
    val scale = animateFloatAsState(
        targetValue = if (isMergeTarget) 1.16f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow),
        label = "folderMerge",
    )
    val shape by LocalIconCache.current.shape.collectAsState()
    val size = remember(folder.appKeys, apps) { folder.appKeys.count { it in apps } }
    Column(
        modifier.semantics { contentDescription = "${folder.name} klasörü, $size uygulama" },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box {
            GlassSurface(
                modifier = Modifier
                    .size(iconSize)
                    .graphicsLayer {
                        scaleX = scale.value
                        scaleY = scale.value
                    },
                shape = shape.outline,
                glassTint = folder.tint,
                glassAlpha = folder.glassAlpha,
                borderHighlightWidth = 0.8.dp,
                contentAlignment = Alignment.Center,
            ) {
                FolderPreviewGrid(folder, apps, iconSize, shape)
            }
            if (notificationCount > 0 && badge == null) {
                NotificationBadge(notificationCount, Modifier.align(Alignment.TopEnd).offset(x = 7.dp, y = (-7).dp))
            }
            if (badge != null) {
                Box(Modifier.align(Alignment.TopStart).offset(x = (-6).dp, y = (-6).dp)) { badge() }
            }
        }
        if (showLabel) {
            Spacer(Modifier.height(IconLabelGap))
            LauncherLabel(folder.name, maxWidth = iconSize + 22.dp)
        }
    }
}

/** A folder over 2×2 cells: its first apps open from here, a tap anywhere else opens the folder. */
@Composable
fun BigFolderView(
    folder: FolderItem,
    apps: Map<String, AppInfo>,
    showLabel: Boolean,
    /** Null while the folder is only looked at or moved. */
    onAppTap: ((AppInfo, Rect?) -> Unit)?,
    /** Unread notifications by package. */
    counts: Map<String, Int>,
    modifier: Modifier = Modifier,
    isMergeTarget: Boolean = false,
    badge: (@Composable () -> Unit)? = null,
) {
    val style = LocalGlassStyle.current
    val scale = animateFloatAsState(
        targetValue = if (isMergeTarget) 1.06f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow),
        label = "bigFolderMerge",
    )
    val inside = remember(folder.appKeys, apps) { folder.appKeys.mapNotNull { apps[it] } }
    BoxWithConstraints(modifier.fillMaxSize().semantics { contentDescription = "${folder.name} klasörü, ${inside.size} uygulama" }, contentAlignment = Alignment.Center) {
        val label = if (showLabel) IconLabelGap + 18.dp * style.iconLabelScale else 0.dp
        val side = minOf(maxWidth, maxHeight - label) - 12.dp
        val padding = side * 0.09f
        val gap = side * 0.06f
        // Up to four of them get larger places.
        val rows = if (inside.size <= 4) 2 else 3
        val cell = (side - padding * 2 - gap * (rows - 1)) / rows
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box {
                GlassSurface(
                    modifier = Modifier.size(side).graphicsLayer {
                        scaleX = scale.value
                        scaleY = scale.value
                    },
                    shape = RoundedCornerShape(side * 0.2f),
                    glassTint = folder.tint,
                    glassAlpha = folder.glassAlpha,
                    borderHighlightWidth = 1.dp,
                ) {
                    Column(Modifier.padding(padding), verticalArrangement = Arrangement.spacedBy(gap)) {
                        for (row in 0 until rows) {
                            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                                for (col in 0 until rows) {
                                    val index = row * rows + col
                                    val app = inside.getOrNull(index)
                                    when {
                                        app == null -> Spacer(Modifier.size(cell))
                                        index == 8 && inside.size > 9 -> MiniIcons(inside.drop(8).take(4), cell)
                                        else -> Box(if (onAppTap == null) Modifier else Modifier.opensApp(app, onAppTap)) {
                                            AppIconImage(app, cell)
                                            val count = counts[app.packageKey] ?: 0
                                            if (count > 0 && badge == null) NotificationBadge(count, Modifier.align(Alignment.TopEnd).offset(x = 6.dp, y = (-6).dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                if (badge != null) Box(Modifier.align(Alignment.TopStart).offset(x = (-6).dp, y = (-6).dp)) { badge() }
            }
            if (showLabel) {
                Spacer(Modifier.height(IconLabelGap))
                LauncherLabel(folder.name, maxWidth = side)
            }
        }
    }
}

@Composable
internal fun Modifier.opensApp(app: AppInfo, onAppTap: (AppInfo, Rect?) -> Unit): Modifier {
    val coordinates = remember { arrayOfNulls<LayoutCoordinates>(1) }
    return this
        .onGloballyPositioned { coordinates[0] = it }
        .semantics { contentDescription = app.label }
        .glassTapTarget { onAppTap(app, coordinates[0]?.takeIf { it.isAttached }?.boundsInWindow()) }
}

/** What did not fit, small in the last place. */
@Composable
private fun MiniIcons(apps: List<AppInfo>, size: Dp) {
    val gap = size * 0.1f
    val mini = (size - gap) / 2
    Column(Modifier.size(size), verticalArrangement = Arrangement.spacedBy(gap)) {
        apps.chunked(2).forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(gap)) { row.forEach { AppIconImage(it, mini) } } }
    }
}

@Composable
fun FolderPreviewGrid(folder: FolderItem, apps: Map<String, AppInfo>, iconSize: Dp, shape: IconShape) {
    // Round tiles have no corners to put icons in.
    val padding = iconSize * if (shape == IconShape.CIRCLE || shape == IconShape.TEARDROP) 0.18f else 0.13f
    val gap = iconSize * 0.05f
    val mini = (iconSize - padding * 2 - gap * 2) / 3
    val preview = remember(folder.appKeys, apps) { folder.appKeys.mapNotNull { apps[it] }.take(9) }
    Column(
        modifier = Modifier.fillMaxSize().padding(padding),
        verticalArrangement = Arrangement.spacedBy(gap),
    ) {
        for (row in 0 until 3) {
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                for (col in 0 until 3) {
                    val app = preview.getOrNull(row * 3 + col)
                    if (app != null) AppIconImage(app, mini) else Spacer(Modifier.size(mini))
                }
            }
        }
    }
}

private val FolderItem.tint: Color
    @Composable get() = color?.hex?.let { Color(hexColorArgb(it, 0)) } ?: LocalGlassStyle.current.tint

private val FolderItem.glassAlpha: Float
    @Composable get() = if (color?.hex == null) LocalGlassStyle.current.glassAlpha else 0.5f

private val FOLDER_PADDING_X = 16.dp
private val FOLDER_PADDING_Y = 22.dp

/**
 * Expanded folder: editable title and a glass panel with the folder's apps. Tapping outside
 * dismisses. Long-press (or slop-drag in edit mode) on an app hands it to the drag layer, to be
 * moved within the folder or dragged out of it.
 */
@Composable
fun FolderOverlay(
    folder: FolderItem,
    apps: Map<String, AppInfo>,
    iconSize: Dp,
    isJiggle: Boolean,
    dragState: DragDropState,
    /** Where in the folder the app being dragged would land; null while it is not over the folder. */
    draggedTo: () -> Int?,
    onDismiss: () -> Unit,
    onRename: (String) -> Unit,
    onAppTap: (AppInfo, androidx.compose.ui.geometry.Rect?) -> Unit,
    onAppDragStart: (AppInfo, DragStartInfo) -> Unit,
    onRemoveFromFolder: (String) -> Unit,
    /** What holding an app does, for those who can't hold it. */
    onAppMenu: (AppInfo) -> Unit,
    modifier: Modifier = Modifier,
    isBig: Boolean = false,
    /** Null where the folder's size is fixed. */
    onResize: ((big: Boolean) -> Unit)? = null,
    onColor: ((AccentColor?) -> Unit)? = null,
    onAdd: (() -> Unit)? = null,
) {
    val style = LocalGlassStyle.current
    val focusManager = LocalFocusManager.current
    val nameState = remember(folder.id) { TextFieldState(folder.name) }
    val currentRename by rememberUpdatedState(onRename)
    val folderApps = remember(folder.appKeys, apps) { folder.appKeys.mapNotNull { apps[it] } }

    val gridState = rememberLazyGridState()
    val gridOrigin = remember { arrayOf(Offset.Zero) }
    val density = LocalDensity.current
    val draggedKey by remember { derivedStateOf { dragState.payload?.takeIf { dragState.inFolder }?.let { (it.item as? HomeItem.App)?.appKey } } }
    val place by remember { derivedStateOf { draggedTo() } }
    // The others make room while the finger is over them.
    val shown = remember(folderApps, draggedKey, place) {
        val dragged = folderApps.firstOrNull { it.key == draggedKey }
        val index = place
        if (dragged == null || index == null) folderApps else LayoutEngine.moved(folderApps, dragged, index)
    }
    DisposableEffect(dragState) {
        dragState.folderPlaceAt = { point ->
            val inset = with(density) { Offset(FOLDER_PADDING_X.toPx(), FOLDER_PADDING_Y.toPx()) }
            val p = point - gridOrigin[0] - inset
            val items = gridState.layoutInfo.visibleItemsInfo
            val last = items.lastOrNull()
            // The empty places after the last app belong to it.
            if (last != null && p.y > last.offset.y && (p.x > last.offset.x || p.y > last.offset.y + last.size.height)) {
                last.index
            } else {
                items.minByOrNull { (p - Offset(it.offset.x + it.size.width / 2f, it.offset.y + it.size.height / 2f)).getDistanceSquared() }?.index
            }
        }
        onDispose {
            dragState.folderPlaceAt = { null }
            dragState.folderRect = Rect.Zero
        }
    }
    // A long folder scrolls when the dragged app is held at its top or bottom.
    LaunchedEffect(dragState) {
        val edge = with(density) { 36.dp.toPx() }
        val step = with(density) { 5.dp.toPx() }
        snapshotFlow {
            val y = dragState.position.y
            val panel = dragState.folderRect
            when {
                draggedKey == null || !dragState.hasMoved -> 0
                y < panel.top + edge -> -1
                y > panel.bottom - edge -> 1
                else -> 0
            }
        }.collectLatest { direction ->
            while (direction != 0) {
                withFrameNanos { }
                if (gridState.scrollBy(step * direction) == 0f) break
            }
        }
    }

    fun commitName() {
        val trimmed = nameState.text.toString().trim().ifEmpty { "Klasör" }
        if (trimmed != folder.name) currentRename(trimmed)
    }
    DisposableEffect(folder.id) {
        onDispose { commitName() }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures { focusManager.clearFocus(); onDismiss() } }
            .imePadding(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = 28.dp),
        ) {
            BasicTextField(
                state = nameState,
                inputTransformation = InputTransformation.maxLengthTrim(40),
                lineLimits = TextFieldLineLimits.SingleLine,
                textStyle = MaterialTheme.typography.headlineMedium.copy(
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    shadow = Shadow(Color(0x66000000), Offset(0f, 2f), 8f),
                ),
                cursorBrush = SolidColor(Color.White),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                onKeyboardAction = {
                    commitName()
                    focusManager.clearFocus()
                },
                modifier = Modifier
                    .widthIn(min = 120.dp, max = 320.dp)
                    .onFocusChanged { if (!it.isFocused) commitName() },
            )
            Spacer(Modifier.height(20.dp))
            GlassSurface(
                modifier = Modifier
                    // What is below it keeps its place on a low screen.
                    .weight(1f, fill = false)
                    .widthIn(max = 360.dp)
                    .fillMaxWidth()
                    .heightIn(max = 470.dp)
                    .onGloballyPositioned {
                        gridOrigin[0] = it.positionInRoot()
                        dragState.folderRect = it.boundsInRoot()
                    }
                    .pointerInput(Unit) { detectTapGestures { focusManager.clearFocus() } },
                shape = RoundedCornerShape(38.dp),
                glassTint = folder.tint,
                glassAlpha = folder.glassAlpha,
                borderHighlightWidth = 1.2.dp,
            ) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    state = gridState,
                    contentPadding = PaddingValues(horizontal = FOLDER_PADDING_X, vertical = FOLDER_PADDING_Y),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    itemsIndexed(shown, key = { _, it -> it.key }) { index, app ->
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateItem()
                                .graphicsLayer { alpha = if (app.key == draggedKey) 0f else 1f }
                                .staggeredEntrance(index, stepMs = 35)
                                .then(if (isJiggle) Modifier else Modifier.pressBounce()),
                        ) {
                            AppIconView(
                                app = app,
                                iconSize = iconSize,
                                showLabel = true,
                                labelColor = style.content,
                                modifier = Modifier
                                    .jiggle(isJiggle, app.key.hashCode())
                                    .launcherItemGestures(
                                        key = app.key,
                                        allowDragStart = { isJiggle },
                                        onTap = { bounds -> if (!isJiggle) onAppTap(app, bounds) },
                                        onDragStart = { info -> onAppDragStart(app, info) },
                                        onMenu = { if (!isJiggle) onAppMenu(app) },
                                    ),
                                badge = if (isJiggle) {
                                    { RemoveBadge(onClick = { onRemoveFromFolder(app.key) }, name = app.label) }
                                } else {
                                    null
                                },
                            )
                        }
                    }
                }
            }
            if (onColor != null) {
                Spacer(Modifier.height(16.dp))
                GlassSurface(Modifier.widthIn(max = 360.dp), shape = CircleShape, pressScaleFactor = 1f) {
                    SwatchRow(
                        swatches = AccentColor.entries.mapNotNull { a -> a.hex?.let { a.displayName to it } },
                        selected = folder.color?.hex,
                        noneLabel = "Renksiz",
                        onSelect = { hex -> onColor(AccentColor.entries.firstOrNull { it.hex == hex && hex != null }) },
                    )
                }
            }
            if (onResize != null || onAdd != null) {
                Spacer(Modifier.height(16.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (onAdd != null) GlassPillButton(onClick = onAdd, text = "Uygulama ekle")
                    if (onResize != null) GlassPillButton(onClick = { onResize(!isBig) }, text = if (isBig) "Küçük klasör yap" else "Büyük klasör yap")
                }
            }
        }
    }
}
