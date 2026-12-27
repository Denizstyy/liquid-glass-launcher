package com.liquidglass.launcher.ui.components

import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.Role
import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.liquidglass.launcher.ui.glass.GlassSurface
import com.liquidglass.launcher.ui.theme.LocalGlassStyle
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * iOS page dots in a glass pill. Tap opens Spotlight; sliding a finger across scrubs pages.
 * The last dot is the App Library. Dot activity is computed in the draw phase from the pager
 * position, so scrolling never recomposes this bar. [onEdit] is for screen readers, which cannot
 * press and hold an empty spot of the home screen.
 */
@Composable
fun PageIndicatorBar(
    pagerState: PagerState,
    homePageCount: Int,
    onSearchClick: () -> Unit,
    onEdit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val style = LocalGlassStyle.current
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val totalDots = homePageCount + 1
    val dotSpacing = 14.dp
    val leading = 13.dp + 8.dp
    val onSearch by rememberUpdatedState(onSearchClick)
    val edit by rememberUpdatedState(onEdit)

    val motion = LocalMotion.current
    GlassSurface(
        modifier = modifier
            .height(30.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = "Sayfa ${pagerState.currentPage + 1} / $totalDots"
                role = Role.Button
                onClick("Ara") { onSearch(); true }
                customActions = listOf(CustomAccessibilityAction("Ana ekranı düzenle") { edit(); true })
            },
        shape = RoundedCornerShape(15.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .padding(horizontal = 12.dp)
                .fillMaxHeight()
                .pointerInput(totalDots, motion) {
                    val spacingPx = dotSpacing.toPx()
                    val leadingPx = leading.toPx()
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        when (awaitPressOutcome(down, allowDragStart = true, longPressEnabled = false)) {
                            PressOutcome.Tap -> onSearch()
                            is PressOutcome.DragStart -> {
                                var lastPage = pagerState.currentPage
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed) break
                                    change.consume()
                                    val page = ((change.position.x - leadingPx) / spacingPx).toInt().coerceIn(0, totalDots - 1)
                                    if (page != lastPage) {
                                        lastPage = page
                                        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                        scope.launch { pagerState.animateScrollToPage(page, animationSpec = glide(motion, Timing.PAGE, EaseOutCubic)) }
                                    }
                                }
                            }
                            else -> Unit
                        }
                    }
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlassGlyph(Glyph.Search, style.content.copy(alpha = 0.9f), size = 13.dp, strokeWidth = 1.8.dp)
            Spacer(Modifier.width(8.dp))
            Canvas(Modifier.width(dotSpacing * totalDots).fillMaxHeight()) {
                val spacing = dotSpacing.toPx()
                val radius = 3.5.dp.toPx()
                val position = pagerState.currentPage + pagerState.currentPageOffsetFraction
                val inactive = style.content.copy(alpha = 0.32f)
                val active = style.content
                for (i in 0 until totalDots) {
                    val activeness = (1f - abs(position - i)).coerceIn(0f, 1f)
                    val color = lerp(inactive, active, activeness)
                    val cx = spacing * i + spacing / 2f
                    val cy = size.height / 2f
                    if (i == totalDots - 1) {
                        // App Library: tiny 2×2 grid.
                        val s = radius * 0.85f
                        val gap = radius * 0.35f
                        for (r in 0..1) for (c in 0..1) {
                            drawRoundRect(
                                color = color,
                                topLeft = Offset(cx - s - gap / 2 + c * (s + gap), cy - s - gap / 2 + r * (s + gap)),
                                size = Size(s, s),
                                cornerRadius = CornerRadius(s * 0.3f),
                            )
                        }
                    } else {
                        drawCircle(color, radius * (0.85f + 0.15f * activeness), Offset(cx, cy))
                    }
                }
            }
        }
    }
}
