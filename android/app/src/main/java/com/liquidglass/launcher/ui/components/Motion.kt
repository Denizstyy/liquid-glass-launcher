package com.liquidglass.launcher.ui.components

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.liquidglass.launcher.model.MotionLevel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** How much the interface animates; read by every helper below. */
val LocalMotion = staticCompositionLocalOf { MotionLevel.RICH }

/** The user's choice, lowered to REDUCED when the system "remove animations" switch is on. */
fun effectiveMotion(context: Context, chosen: MotionLevel): MotionLevel {
    val scale = try {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    } catch (e: SecurityException) {
        1f
    }
    return if (scale == 0f) MotionLevel.REDUCED else chosen
}

/** Spring used for physical movements (press, bounce, magnification). */
fun <T> bouncy(level: MotionLevel) = spring<T>(
    dampingRatio = if (level == MotionLevel.RICH) Spring.DampingRatioMediumBouncy else Spring.DampingRatioNoBouncy,
    stiffness = Spring.StiffnessMediumLow,
)

/**
 * Fades, lifts and scales content in when it appears, delayed by [index] so a grid ripples in.
 * Changing [key] replays the entrance (e.g. each time the launcher comes back to the front).
 */
fun Modifier.staggeredEntrance(index: Int, key: Any? = Unit, stepMs: Int = 22, maxDelayMs: Int = 360): Modifier = composed {
    val level = LocalMotion.current
    if (level == MotionLevel.REDUCED) return@composed this
    val progress = remember(key) { Animatable(0f) }
    LaunchedEffect(key) {
        progress.snapTo(0f)
        delay((index * stepMs).coerceAtMost(maxDelayMs).toLong())
        progress.animateTo(
            1f,
            if (level == MotionLevel.RICH) spring(dampingRatio = 0.62f, stiffness = 260f) else tween(220, easing = FastOutSlowInEasing),
        )
    }
    val rise = if (level == MotionLevel.RICH) 28.dp else 10.dp
    graphicsLayer {
        val p = progress.value
        alpha = p.coerceIn(0f, 1f)
        translationY = (1f - p) * rise.toPx()
        val s = 0.84f + 0.16f * p
        scaleX = s
        scaleY = s
    }
}

/**
 * Shrinks while a finger is down and springs back on release. Observes pointer events without
 * consuming them, so it composes with the launcher's own tap / long-press / drag handling.
 */
fun Modifier.pressBounce(pressedScale: Float = 0.88f): Modifier = composed {
    val level = LocalMotion.current
    if (level == MotionLevel.REDUCED) return@composed this
    val scale = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    this
        .pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                scope.launch { scale.animateTo(pressedScale, spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium)) }
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                } while (event.changes.any { it.pressed })
                scope.launch { scale.animateTo(1f, bouncy(level)) }
            }
        }
        .graphicsLayer {
            scaleX = scale.value
            scaleY = scale.value
        }
}

/**
 * Gentle up-and-down drift while [active]. An endless animation redraws the screen on every frame,
 * so it must not run while nothing is happening.
 */
fun Modifier.floating(active: Boolean, amplitude: Dp = 3.dp, periodMs: Int = 3_200): Modifier = composed {
    if (!active || LocalMotion.current != MotionLevel.RICH) return@composed this
    val t = rememberInfiniteTransition(label = "float")
    val y by t.animateFloat(-1f, 1f, infiniteRepeatable(tween(periodMs, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "y")
    graphicsLayer { translationY = y * amplitude.toPx() }
}

/** A light band sweeping across the content while [active]. */
fun Modifier.shimmer(active: Boolean, color: Color = Color.White.copy(alpha = 0.16f)): Modifier = composed {
    if (!active || LocalMotion.current == MotionLevel.REDUCED) return@composed this
    val t = rememberInfiniteTransition(label = "shimmer")
    val x by t.animateFloat(-1f, 2f, infiniteRepeatable(tween(1_400, easing = LinearEasing)), label = "x")
    drawWithContent {
        drawContent()
        val w = size.width
        drawRect(
            Brush.linearGradient(
                listOf(Color.Transparent, color, Color.Transparent),
                start = Offset(w * x - w * 0.4f, 0f),
                end = Offset(w * x, size.height),
            ),
        )
    }
}

/** Glowing, rotating rim drawn around the assistant while it answers. */
fun Modifier.auroraRim(active: Boolean, width: Dp = 2.dp, corner: Dp = 34.dp): Modifier = composed {
    val level = LocalMotion.current
    val fade = remember { Animatable(0f) }
    LaunchedEffect(active) { fade.animateTo(if (active) 1f else 0f, tween(400)) }
    if (!active && fade.value == 0f) return@composed this
    // Reduced motion keeps the glow but stops it from turning.
    val angle = if (level == MotionLevel.REDUCED) {
        0.125f
    } else {
        val t = rememberInfiniteTransition(label = "aurora")
        t.animateFloat(
            0f,
            1f,
            infiniteRepeatable(tween(if (level == MotionLevel.RICH) 2_600 else 5_000, easing = LinearEasing)),
            label = "angle",
        ).value
    }
    drawWithContent {
        drawContent()
        val colors = AURORA.map { it.copy(alpha = it.alpha * fade.value) }
        val c = Offset(size.width / 2, size.height / 2)
        val a = angle * 2 * PI
        val dx = (cos(a) * size.width / 2).toFloat()
        val dy = (sin(a) * size.height / 2).toFloat()
        drawRoundRect(
            Brush.linearGradient(colors + colors.first(), start = Offset(c.x - dx, c.y - dy), end = Offset(c.x + dx, c.y + dy)),
            cornerRadius = CornerRadius(corner.toPx()),
            style = Stroke(width.toPx()),
        )
    }
}

val AURORA = listOf(Color(0xFF7AB8FF), Color(0xFFB98CFF), Color(0xFFFF8FC8), Color(0xFFFFC46B))

/** Three dots that bounce in turn while waiting for the first words of an answer. */
@Composable
fun TypingDots(color: Color, modifier: Modifier = Modifier) {
    // With reduced motion the dots stay still (phase 0.5 lifts the first one halfway).
    val phase = if (LocalMotion.current == MotionLevel.REDUCED) {
        0.5f
    } else {
        val t = rememberInfiniteTransition(label = "dots")
        t.animateFloat(0f, 3f, infiniteRepeatable(tween(1_050, easing = LinearEasing)), label = "phase").value
    }
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(3) { i ->
            Box(
                Modifier
                    .size(7.dp)
                    .graphicsLayer {
                        val d = (phase - i).mod(3f).let { if (it < 1f) it else 0f }
                        val lift = sin(d * PI).toFloat()
                        translationY = -lift * 5.dp.toPx()
                        alpha = 0.45f + 0.55f * lift
                    }
                    .clip(CircleShape)
                    .background(color),
            )
        }
    }
}

/** Alpha of a blinking text caret. */
@Composable
fun blinkAlpha(): Float {
    if (LocalMotion.current == MotionLevel.REDUCED) return 1f
    val t = rememberInfiniteTransition(label = "caret")
    val a by t.animateFloat(1f, 0f, infiniteRepeatable(tween(530, easing = LinearEasing), RepeatMode.Reverse), label = "a")
    return a
}
