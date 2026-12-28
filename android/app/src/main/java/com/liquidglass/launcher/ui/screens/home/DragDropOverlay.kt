package com.liquidglass.launcher.ui.screens.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.liquidglass.launcher.model.GridConfig
import com.liquidglass.launcher.model.HomeItem
import com.liquidglass.launcher.model.LauncherLayout
import com.liquidglass.launcher.model.isWidget
import com.liquidglass.launcher.ui.components.DragStartInfo
import com.liquidglass.launcher.ui.components.GlassGlyph
import com.liquidglass.launcher.ui.components.Glyph
import com.liquidglass.launcher.ui.glass.GlassSurface
import com.liquidglass.launcher.ui.theme.GlassColors
import com.liquidglass.launcher.ui.theme.LocalGlassStyle
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * High-frequency drag state lives here (Compose snapshot state), not in the ViewModel: the
 * pointer position changes every frame and is only read in layout/draw lambdas or through
 * derived state, so dragging causes no broad recomposition.
 */
@Stable
class DragDropState {
    var payload by mutableStateOf<DragPayload?>(null)
        private set
    var position by mutableStateOf(Offset.Zero)
    private var startPosition = Offset.Zero

    /** The finger has gone further than a resting one drifts, at least once since the drag began. */
    var hasMoved by mutableStateOf(false)
        private set
    var grabOffset: Offset = Offset.Zero
        private set
    var itemSize: IntSize = IntSize.Zero
        private set
    var pointerId: PointerId? = null
        private set

    /** Geometry published by the page grid, dock and drop zones (root coordinates). */
    var gridRect by mutableStateOf(Rect.Zero)
    var dockRect by mutableStateOf(Rect.Zero)
    var removeZone by mutableStateOf(Rect.Zero)
    var uninstallZone by mutableStateOf(Rect.Zero)

    /** The open folder's panel, and which of its places is nearest to a point; published by the folder. */
    var folderRect by mutableStateOf(Rect.Zero)
    var folderPlaceAt: (Offset) -> Int? = { null }

    /** An app held in a folder stays in it until the finger leaves the panel. */
    var inFolder by mutableStateOf(false)
        private set

    fun leaveFolder() {
        inFolder = false
    }

    val isDragging: Boolean get() = payload != null

    private var arranging = false

    /**
     * A long press outside edit mode only holds the item. Letting go then opens its menu; edit mode
     * and the drop targets wait for the finger to move.
     */
    val isHeld: Boolean get() = isDragging && !arranging && !hasMoved

    /** [arranging]: edit mode is on, so the item is being moved from the start. */
    fun start(payload: DragPayload, info: DragStartInfo, arranging: Boolean) {
        this.arranging = arranging
        this.grabOffset = info.grabOffset
        this.itemSize = info.itemSize
        this.pointerId = info.pointerId
        this.position = info.rootPosition
        this.startPosition = info.rootPosition
        this.hasMoved = false
        this.inFolder = payload.source is DragSource.Folder
        this.payload = payload
    }

    /** Follows the finger; true once, when the hold turns into a drag. */
    fun moveTo(position: Offset, slop: Float): Boolean {
        this.position = position
        if (hasMoved || (position - startPosition).getDistance() <= slop) return false
        hasMoved = true
        return true
    }

    fun end(): DragPayload? {
        val current = payload
        payload = null
        pointerId = null
        removeZone = Rect.Zero
        uninstallZone = Rect.Zero
        return current
    }
}

/**
 * Root-level pointer tracker. Once a drag started (from any item, even one that is later
 * disposed by the pager), this follows the pointer in the Initial pass and consumes it so the
 * pager and items underneath stay still. [onMoved] tells that a held item started to move,
 * release calls [onRelease], with true when the system took the touch away instead.
 */
fun Modifier.dragTracker(state: DragDropState, onMoved: (DragPayload) -> Unit, onRelease: (cancelled: Boolean) -> Unit): Modifier = pointerInput(state) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (!state.isDragging) continue
            val id = state.pointerId
            val change = event.changes.firstOrNull { it.id == id }
            if (change == null) {
                // The dragging pointer vanished (e.g. it was released before tracking began).
                if (event.changes.any { it.changedToDown() }) onRelease(true)
                continue
            }
            // Nothing above this layer consumes touches, so a consumed release is Compose's own cancel.
            val cancelled = change.isConsumed
            event.changes.forEach { it.consume() }
            if (change.pressed) {
                // A finger resting on an icon wanders more than one that taps.
                val held = state.isHeld
                if (state.moveTo(change.position, viewConfiguration.touchSlop * 1.5f) && held) state.payload?.let(onMoved)
            } else {
                onRelease(cancelled)
            }
        }
    }
}

/** Computes where the dragged item would land. Pure aside from reading [state]. */
fun resolveDropTarget(
    state: DragDropState,
    layout: LauncherLayout,
    currentPage: Int,
    grid: GridConfig,
    uninstallAllowed: Boolean,
    mergeRadiusPx: Float,
    dockSlopPx: Float,
): DropTarget {
    val payload = state.payload ?: return DropTarget.None
    val item = payload.item
    val p = state.position
    if (payload.source is DragSource.Folder) {
        // Only a real drag moves the app.
        if (!state.hasMoved) return DropTarget.None
        if (state.inFolder) return state.folderPlaceAt(p)?.let { DropTarget.InFolder(payload.source.folderId, it) } ?: DropTarget.None
    }
    if (state.removeZone.width > 0f && state.removeZone.contains(p)) return DropTarget.RemoveFromHome
    if (uninstallAllowed && state.uninstallZone.width > 0f && state.uninstallZone.contains(p)) return DropTarget.Uninstall

    val dock = state.dockRect
    if (!item.isWidget && dock.width > 0f && p.y >= dock.top - dockSlopPx && p.x >= dock.left && p.x <= dock.right) {
        val displayed = layout.dock
        if (displayed.isNotEmpty()) {
            val slotWidth = dock.width / displayed.size
            val index = ((p.x - dock.left) / slotWidth).toInt().coerceIn(0, displayed.lastIndex)
            val candidate = displayed[index]
            val center = dock.left + slotWidth * (index + 0.5f)
            if (item is HomeItem.App && candidate.id != item.id &&
                (candidate is HomeItem.App || candidate is HomeItem.Folder) &&
                abs(p.x - center) < min(slotWidth * 0.3f, mergeRadiusPx)
            ) {
                return DropTarget.Dock(index = 0, mergeWithId = candidate.id)
            }
            var insertion = 0
            displayed.forEachIndexed { i, other ->
                if (other.id != item.id && dock.left + slotWidth * (i + 0.5f) < p.x) insertion++
            }
            return DropTarget.Dock(insertion)
        }
        return DropTarget.Dock(0)
    }

    val g = state.gridRect
    if (g.width > 0f && g.height > 0f && g.contains(p) && currentPage in layout.pages.indices) {
        val cellW = g.width / grid.columns
        val cellH = g.height / grid.rows
        val page = layout.pages[currentPage]
        if (item.spanX == 1 && item.spanY == 1 && !item.isWidget) {
            val cx = ((p.x - g.left) / cellW).toInt().coerceIn(0, grid.columns - 1)
            val cy = ((p.y - g.top) / cellH).toInt().coerceIn(0, grid.rows - 1)
            val occupant = LayoutEngine.itemAt(page.items, cx, cy, excludeId = item.id)
            if (item is HomeItem.App && (occupant is HomeItem.App || occupant is HomeItem.Folder)) {
                val big = occupant.spanX > 1
                val iconCenter = Offset(g.left + cellW * (occupant.x + occupant.spanX * 0.5f), g.top + cellH * (occupant.y + occupant.spanY * if (big) 0.46f else 0.42f))
                if ((p - iconCenter).getDistance() < if (big) min(cellW, cellH) * 0.9f else min(mergeRadiusPx, min(cellW, cellH) * 0.34f)) {
                    return DropTarget.Cell(currentPage, cx, cy, mergeWithId = occupant.id)
                }
            }
            return DropTarget.Cell(currentPage, cx, cy)
        }
        val topLeft = p - state.grabOffset
        val sx = min(item.spanX, grid.columns)
        val sy = min(item.spanY, grid.rows)
        val cx = ((topLeft.x - g.left) / cellW + 0.5f).toInt().coerceIn(0, grid.columns - sx)
        val cy = ((topLeft.y - g.top) / cellH + 0.5f).toInt().coerceIn(0, grid.rows - sy)
        // Right on top of a widget of its size: they become a stack.
        val below = page.items.firstOrNull { it.x == cx && it.y == cy && LayoutEngine.canStack(item, it) }
        return DropTarget.Cell(currentPage, cx, cy, mergeWithId = below?.id)
    }
    return DropTarget.None
}

/** The floating copy of the dragged item, lifted and following the finger. */
@Composable
fun DragPreview(state: DragDropState, content: @Composable BoxScope.(HomeItem) -> Unit) {
    val payload = state.payload ?: return
    val density = LocalDensity.current
    val lift = remember(payload) { Animatable(1f) }
    LaunchedEffect(payload) { lift.animateTo(1.12f, spring(dampingRatio = 0.6f, stiffness = 500f)) }
    val size = state.itemSize
    Box(
        modifier = Modifier
            .offset {
                val topLeft = state.position - state.grabOffset
                IntOffset(topLeft.x.roundToInt(), topLeft.y.roundToInt())
            }
            .size(with(density) { size.width.toDp() }, with(density) { size.height.toDp() })
            // Fully opaque: a translucent layer is cut to its size before it is lifted.
            .graphicsLayer {
                scaleX = lift.value
                scaleY = lift.value
            },
        contentAlignment = Alignment.Center,
    ) {
        content(payload.item)
    }
}

/** "Remove" / "Delete app" glass targets shown at the top while dragging. */
@Composable
fun DropZonesBar(
    state: DragDropState,
    hovered: DropTarget,
    showUninstall: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        DropZone(
            label = "Ana Ekrandan Kaldır",
            glyph = Glyph.Close,
            active = hovered == DropTarget.RemoveFromHome,
            destructive = false,
            modifier = Modifier
                .weight(1f)
                .onGloballyPositioned { state.removeZone = it.boundsInRoot() },
        )
        if (showUninstall) {
            DropZone(
                label = "Uygulamayı Sil",
                glyph = Glyph.Trash,
                active = hovered == DropTarget.Uninstall,
                destructive = true,
                modifier = Modifier
                    .weight(1f)
                    .onGloballyPositioned { state.uninstallZone = it.boundsInRoot() },
            )
        }
    }
}

@Composable
private fun DropZone(label: String, glyph: Glyph, active: Boolean, destructive: Boolean, modifier: Modifier) {
    val style = LocalGlassStyle.current
    val accent = if (destructive) GlassColors.SystemRed else style.content
    GlassSurface(
        modifier = modifier.height(52.dp),
        shape = RoundedCornerShape(26.dp),
        glassTint = if (active) accent else style.tint,
        glassAlpha = if (active) 0.75f else style.glassAlpha,
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val color = if (active) Color.White else accent
            GlassGlyph(glyph, color, size = 16.dp)
            Spacer(Modifier.width(8.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, color = color, maxLines = 1)
        }
    }
}

internal fun edgeDirection(x: Float, width: Float, edgePx: Float): Int = when {
    width <= 0f -> 0
    x < edgePx -> -1
    x > width - edgePx -> 1
    else -> 0
}

internal fun maxOf3(a: Float, b: Float, c: Float): Float = max(a, max(b, c))
