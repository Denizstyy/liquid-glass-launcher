package com.liquidglass.launcher.ui.screens.home

import android.appwidget.AppWidgetProviderInfo
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.liquidglass.launcher.model.GridConfig
import com.liquidglass.launcher.model.HomeItem
import kotlin.math.ceil
import kotlin.math.roundToInt

/** How many cells a widget may take, across and down. */
data class SpanLimits(val x: IntRange, val y: IntRange) {
    val isFixed: Boolean get() = x.first >= x.last && y.first >= y.last
}

/** [info] is what the widget's app says about it; an axis it does not let be resized stays as it is. */
fun spanLimits(item: HomeItem, info: AppWidgetProviderInfo?, cellWidth: Float, cellHeight: Float, grid: GridConfig): SpanLimits {
    val columns = grid.columns
    val rows = grid.rows
    if (item is HomeItem.BuiltInWidget) return SpanLimits(minOf(2, item.spanX)..columns, minOf(2, item.spanY)..rows)
    if (item is HomeItem.WidgetStack) return SpanLimits(item.spanX..item.spanX, item.spanY..item.spanY)
    if (info == null || cellWidth <= 0f || cellHeight <= 0f) return SpanLimits(item.spanX..item.spanX, item.spanY..item.spanY)
    fun axis(flag: Int, least: Int, cell: Float, now: Int, most: Int): IntRange {
        if (info.resizeMode and flag == 0) return now..now
        return minOf(ceil(least / cell).toInt().coerceAtLeast(1), now)..most
    }
    return SpanLimits(
        axis(AppWidgetProviderInfo.RESIZE_HORIZONTAL, info.minResizeWidth.takeIf { it > 0 } ?: info.minWidth, cellWidth, item.spanX, columns),
        axis(AppWidgetProviderInfo.RESIZE_VERTICAL, info.minResizeHeight.takeIf { it > 0 } ?: info.minHeight, cellHeight, item.spanY, rows),
    )
}

/** A stack takes the sizes that all its widgets take; an axis they do not agree on stays as it is. */
fun stackLimits(stack: HomeItem.WidgetStack, limits: List<SpanLimits>): SpanLimits {
    fun common(ranges: List<IntRange>, now: Int): IntRange {
        val least = ranges.maxOfOrNull { it.first } ?: now
        val most = ranges.minOfOrNull { it.last } ?: now
        return if (now in least..most) least..most else now..now
    }
    return SpanLimits(common(limits.map { it.x }, stack.spanX), common(limits.map { it.y }, stack.spanY))
}

/**
 * Edit mode's grip in the bottom right corner of a widget. It lies above the widget, not in it: a
 * drag there would move the widget. [onResize] gets the size wished for each time it changes.
 */
@Composable
fun ResizeGrip(item: HomeItem, limits: SpanLimits, cellWidth: Float, cellHeight: Float, onResize: (Int, Int) -> Unit, modifier: Modifier = Modifier) {
    val current by rememberUpdatedState(item)
    val currentResize by rememberUpdatedState(onResize)
    val haptics = LocalHapticFeedback.current
    val coordinates = remember { arrayOfNulls<LayoutCoordinates>(1) }
    fun step(dx: Int, dy: Int): Boolean {
        val x = (current.spanX + dx).coerceIn(limits.x)
        val y = (current.spanY + dy).coerceIn(limits.y)
        if (x == current.spanX && y == current.spanY) return false
        currentResize(x, y)
        return true
    }
    Box(
        modifier = modifier
            .size(44.dp)
            .onGloballyPositioned { coordinates[0] = it }
            .semantics {
                contentDescription = "Widget'ı boyutlandır"
                customActions = listOf(
                    CustomAccessibilityAction("Genişlet") { step(1, 0) },
                    CustomAccessibilityAction("Daralt") { step(-1, 0) },
                    CustomAccessibilityAction("Uzat") { step(0, 1) },
                    CustomAccessibilityAction("Kısalt") { step(0, -1) },
                )
            }
            .pointerInput(limits, cellWidth, cellHeight) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    // The grip moves along with the corner, so only root coordinates stay put.
                    fun root(p: Offset) = coordinates[0]?.takeIf { it.isAttached }?.localToRoot(p)
                    val start = root(down.position) ?: return@awaitEachGesture
                    val startX = current.spanX
                    val startY = current.spanY
                    var wished = startX to startY
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        change.consume()
                        if (!change.pressed) break
                        val moved = (root(change.position) ?: break) - start
                        val next = (startX + (moved.x / cellWidth).roundToInt()).coerceIn(limits.x) to
                            (startY + (moved.y / cellHeight).roundToInt()).coerceIn(limits.y)
                        if (next != wished) {
                            wished = next
                            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            currentResize(next.first, next.second)
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(24.dp)) {
            val arc = Size(size.width * 1.4f, size.height * 1.4f)
            val at = Offset(size.width * 0.8f - arc.width, size.height * 0.8f - arc.height)
            drawArc(Color.Black.copy(alpha = 0.35f), 0f, 90f, false, at, arc, style = Stroke(7.dp.toPx(), cap = StrokeCap.Round))
            drawArc(Color.White, 0f, 90f, false, at, arc, style = Stroke(4.dp.toPx(), cap = StrokeCap.Round))
        }
    }
}
