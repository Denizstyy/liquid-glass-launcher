package com.liquidglass.desktop.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.liquidglass.desktop.model.MotionLevel

/** How much the interface animates; read by every motion helper below. */
val LocalMotion = compositionLocalOf { MotionLevel.RICH }

/** Spring used for "physical" movements (press, hover, magnification). */
fun <T> bouncy(level: MotionLevel) = spring<T>(
    dampingRatio = if (level == MotionLevel.RICH) Spring.DampingRatioMediumBouncy else Spring.DampingRatioNoBouncy,
    stiffness = Spring.StiffnessMediumLow,
)

/**
 * Fades and lifts content in when it first appears, delayed by its [index] so a grid ripples in.
 * [key] restarts the entrance (e.g. when the window is shown again).
 */
fun Modifier.staggeredEntrance(index: Int, key: Any? = Unit, stepMs: Int = 18, maxDelayMs: Int = 320): Modifier = composed {
    val level = LocalMotion.current
    if (level == MotionLevel.REDUCED) return@composed this
    val progress = remember(key) { Animatable(0f) }
    LaunchedEffect(key) {
        progress.snapTo(0f)
        kotlinx.coroutines.delay((index * stepMs).coerceAtMost(maxDelayMs).toLong())
        progress.animateTo(1f, if (level == MotionLevel.RICH) spring(dampingRatio = 0.62f, stiffness = 260f) else tween(220, easing = FastOutSlowInEasing))
    }
    val rise = if (level == MotionLevel.RICH) 26.dp else 10.dp
    graphicsLayer {
        val p = progress.value
        alpha = p.coerceIn(0f, 1f)
        translationY = (1f - p) * rise.toPx()
        val s = 0.86f + 0.14f * p
        scaleX = s
        scaleY = s
    }
}

/** Shrinks while pressed and springs back, like a physical button. */
fun Modifier.pressScale(interaction: InteractionSource, pressed: Float = 0.9f): Modifier = composed {
    val level = LocalMotion.current
    val isPressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (isPressed && level != MotionLevel.REDUCED) pressed else 1f, bouncy(level), label = "press")
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Gentle up-and-down drift while [active]. An endless animation redraws its whole window on every
 * frame, so it must not run while nothing is happening.
 */
fun Modifier.floating(active: Boolean, amplitude: Dp = 3.dp, periodMs: Int = 3_200): Modifier = composed {
    if (!active || LocalMotion.current != MotionLevel.RICH) return@composed this
    val t = rememberInfiniteTransition(label = "float")
    val y by t.animateFloat(-1f, 1f, infiniteRepeatable(tween(periodMs, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "y")
    graphicsLayer { translationY = y * amplitude.toPx() }
}

/** A light band sweeping across the content while [active], for "working" surfaces. */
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

/** Glowing, slowly rotating rim used around the assistant while it is answering. */
fun Modifier.auroraRim(active: Boolean, width: Dp = 2.dp, corner: Dp = 34.dp): Modifier = composed {
    val level = LocalMotion.current
    val visible by animateFloatAsState(if (active) 1f else 0f, tween(400), label = "rimAlpha")
    if (visible == 0f) return@composed this
    // Reduced motion keeps the glow but stops it from turning.
    val angle = if (level == MotionLevel.REDUCED) {
        0.125f
    } else {
        val t = rememberInfiniteTransition(label = "aurora")
        t.animateFloat(0f, 1f, infiniteRepeatable(tween(if (level == MotionLevel.RICH) 2_600 else 5_000, easing = LinearEasing)), label = "angle").value
    }
    drawWithContent {
        drawContent()
        val colors = AURORA.map { it.copy(alpha = it.alpha * visible) }
        val c = Offset(size.width / 2, size.height / 2)
        val a = angle * 2 * Math.PI
        val dx = (kotlin.math.cos(a) * size.width / 2).toFloat()
        val dy = (kotlin.math.sin(a) * size.height / 2).toFloat()
        drawRoundRect(
            Brush.linearGradient(colors + colors.first(), start = Offset(c.x - dx, c.y - dy), end = Offset(c.x + dx, c.y + dy)),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(corner.toPx()),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width.toPx()),
        )
    }
}

val AURORA = listOf(Color(0xFF7AB8FF), Color(0xFFB98CFF), Color(0xFFFF8FC8), Color(0xFFFFC46B))

/** Three dots that bounce in turn, shown while waiting for the first words of an answer. */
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
            val d = ((phase - i).mod(3f)).let { if (it < 1f) it else 0f }
            val lift = kotlin.math.sin(d * Math.PI).toFloat()
            Box(
                Modifier.size(7.dp)
                    .graphicsLayer {
                        translationY = -lift * 5.dp.toPx()
                        alpha = 0.45f + 0.55f * lift
                    }
                    .clip(CircleShape)
                    .background(color),
            )
        }
    }
}

/** Blinking text caret appended to streaming answers. */
@Composable
fun blinkAlpha(): Float {
    if (LocalMotion.current == MotionLevel.REDUCED) return 1f
    val t = rememberInfiniteTransition(label = "caret")
    val a by t.animateFloat(1f, 0f, infiniteRepeatable(tween(530, easing = LinearEasing), RepeatMode.Reverse), label = "a")
    return a
}
