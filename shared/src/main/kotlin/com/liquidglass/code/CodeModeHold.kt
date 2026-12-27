package com.liquidglass.code

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/** How long the home screen has to be held to open code mode. */
const val CODE_HOLD_MS = 3_000L

/** The ring appears once the press is clearly longer than the one that starts edit mode. */
const val CODE_HOLD_RING_MS = 900L

/** The press being held, if any. Only the ring reads it, so holding recomposes nothing else. */
@Stable
class CodeHoldState {
    var position by mutableStateOf<Offset?>(null)
        internal set
}

/**
 * Watches for one finger (or the main mouse button) resting on the home screen for [CODE_HOLD_MS]. It looks at events before
 * the icons do and leaves them alone, so taps, edit mode, dragging and paging work as before;
 * moving, lifting or a second finger ends the wait. Once held, the rest of that touch is swallowed:
 * the finger is still down and its release must not press anything.
 */
fun Modifier.codeModeHold(hold: CodeHoldState, enabled: () -> Boolean, onHeld: (Offset) -> Unit): Modifier = composed {
    val canStart by rememberUpdatedState(enabled)
    val held by rememberUpdatedState(onHeld)
    val haptics = LocalHapticFeedback.current
    pointerInput(hold) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            // Only the main button counts for a mouse; the others have menus of their own.
            if (down.type == PointerType.Mouse && !currentEvent.buttons.isPrimaryPressed) return@awaitEachGesture
            if (!canStart()) return@awaitEachGesture
            // A finger resting for seconds drifts more than one that is about to scroll.
            val slop = viewConfiguration.touchSlop * 1.5f
            hold.position = down.position
            try {
                val released = withTimeoutOrNull(CODE_HOLD_MS) {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val finger = event.changes.singleOrNull()
                        if (finger == null || finger.id != down.id || !finger.pressed) break
                        if ((finger.position - down.position).getDistance() > slop) break
                    }
                    true
                }
                if (released == null) {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    held(down.position)
                }
                hold.position = null
                if (released == null) {
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        event.changes.forEach { it.consume() }
                    } while (event.changes.any { it.pressed })
                }
            } finally {
                hold.position = null
            }
        }
    }
}

/** A ring that fills around the finger, with the name of what is about to open. */
@Composable
fun CodeHoldRing(hold: CodeHoldState, modifier: Modifier = Modifier) {
    val center = hold.position ?: return
    var elapsed by remember(center) { mutableFloatStateOf(0f) }
    LaunchedEffect(center) {
        val start = withFrameMillis { it }
        while (true) withFrameMillis { elapsed = (it - start).toFloat() }
    }
    val visible by remember(center) { derivedStateOf { elapsed >= CODE_HOLD_RING_MS } }
    if (!visible) return
    val density = LocalDensity.current
    var label by remember { mutableStateOf(IntSize.Zero) }
    Box(
        modifier
            .fillMaxSize()
            .drawBehind {
                val progress = ((elapsed - CODE_HOLD_RING_MS) / (CODE_HOLD_MS - CODE_HOLD_RING_MS)).coerceIn(0f, 1f)
                val radius = RING_RADIUS.toPx()
                val width = 5.dp.toPx()
                // A dark band first, so the ring shows on a white wallpaper too.
                drawCircle(Color(CodeTheme.PAGE_TOP).copy(alpha = 0.72f), radius, center, style = Stroke(width * 2.2f))
                drawArc(
                    color = Color(CodeTheme.ink(CodeInk.CALL)),
                    startAngle = -90f,
                    sweepAngle = 360f * progress,
                    useCenter = false,
                    topLeft = center - Offset(radius, radius),
                    size = Size(radius * 2, radius * 2),
                    style = Stroke(width, cap = StrokeCap.Round),
                )
            },
    ) {
        Box(
            Modifier
                .onSizeChanged { label = it }
                .offset {
                    val gap = with(density) { (RING_RADIUS + 18.dp).toPx() }
                    val above = center.y - gap - label.height
                    // Near the top edge the label goes under the finger's ring instead.
                    val y = if (above > gap / 2) above else center.y + gap
                    IntOffset((center.x - label.width / 2f).roundToInt().coerceAtLeast(0), y.roundToInt())
                }
                .background(Color(CodeTheme.PAGE_TOP).copy(alpha = 0.88f), RoundedCornerShape(50))
                .padding(horizontal = 14.dp, vertical = 7.dp),
        ) {
            Text("Yazılım modu", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

private val RING_RADIUS = 50.dp
