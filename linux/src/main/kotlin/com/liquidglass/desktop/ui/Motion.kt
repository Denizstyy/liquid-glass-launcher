package com.liquidglass.desktop.ui

import kotlinx.coroutines.delay
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.EaseOutQuad
import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.animation.togetherWith
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.scaleOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ContentTransform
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

/** How long things take in GNOME Shell 50 (Ubuntu 26.04), in milliseconds; its curves are named at each use. */
object Timing {
    /** The overview opening and closing. */
    const val OVERVIEW = 250
    /** Menus of the top bar. */
    const val POPUP = 150
    /** Pages of the application grid. */
    const val PAGE = 300
    /** A launched icon growing and fading away. */
    const val LAUNCH = 250
    const val NOTIFICATION = 200
    const val DASH = 200
    /** All that is left with reduced motion: a short fade. */
    const val REDUCED = 100
}

/** How long the launcher's window outlives its closing; a few frames more than the animation. */
fun closingTime(level: MotionLevel): Int = (if (level == MotionLevel.REDUCED) Timing.REDUCED else Timing.OVERVIEW) + 50

/** Movement that slows down into place without overshooting; short with reduced motion. */
fun <T> glide(level: MotionLevel, ms: Int, easing: Easing = EaseOutQuad): FiniteAnimationSpec<T> =
    tween(if (level == MotionLevel.REDUCED) ms.coerceAtMost(Timing.REDUCED) else ms, easing = easing)

/** Sheets over the launcher (settings, a category, the assistant) come forward while fading in. */
fun sheetEnter(level: MotionLevel, from: Float = 0.92f): EnterTransition {
    val fade = fadeIn(glide(level, Timing.OVERVIEW))
    return if (level == MotionLevel.REDUCED) fade else fade + scaleIn(glide(level, Timing.OVERVIEW, EaseOutCubic), initialScale = from)
}

fun sheetExit(level: MotionLevel, to: Float = 0.95f): ExitTransition {
    val fade = fadeOut(glide(level, Timing.POPUP))
    return if (level == MotionLevel.REDUCED) fade else fade + scaleOut(glide(level, Timing.POPUP), targetScale = to)
}

/** One view replacing another beside it; [forward] when the new one is on the right. */
fun sideways(level: MotionLevel, forward: Boolean, ms: Int = Timing.PAGE): ContentTransform {
    val enter = fadeIn(glide(level, ms))
    val exit = fadeOut(glide(level, ms / 2))
    if (level == MotionLevel.REDUCED) return enter togetherWith exit
    val side = if (forward) 1 else -1
    return (enter + slideInHorizontally(glide(level, ms, EaseOutCubic)) { side * it / 8 }) togetherWith
        (exit + slideOutHorizontally(glide(level, ms, EaseOutCubic)) { -side * it / 8 })
}

/** List items slide to their new place; with reduced motion they are just there. */
@Composable
fun LazyItemScope.movingItem(): Modifier {
    val level = LocalMotion.current
    if (level == MotionLevel.REDUCED) return Modifier
    return Modifier.animateItem(glide(level, Timing.DASH), glide(level, Timing.DASH), glide(level, Timing.DASH))
}

/** A colour that fades to its new value, e.g. a highlight under the pointer. */
@Composable
fun fadingColor(target: Color): Color =
    animateColorAsState(target, glide(LocalMotion.current, Timing.POPUP), label = "color").value

/** [value], or what it was before [hold] became true. Keeps content still while it goes away. */
@Composable
fun <T> held(value: T, hold: Boolean): T {
    val last = remember { arrayOf<Any?>(value) }
    if (!hold) last[0] = value
    @Suppress("UNCHECKED_CAST")
    return last[0] as T
}

/** [value], and for [ms] after it became null its last value, so that it can animate away. */
@Composable
fun <T : Any> lingering(value: T?, ms: Int): T? {
    var last by remember { mutableStateOf(value) }
    LaunchedEffect(value, ms) {
        if (value == null) delay(ms.toLong())
        last = value
    }
    return value ?: last.takeIf { ms > 0 }
}

/** Spring used for "physical" movements (press, hover, magnification). */
fun <T> bouncy(level: MotionLevel) = spring<T>(
    dampingRatio = if (level == MotionLevel.RICH) 0.7f else Spring.DampingRatioNoBouncy,
    stiffness = Spring.StiffnessMediumLow,
)

/**
 * Fades and lifts content in when it first appears, delayed by its [index] so a grid ripples in.
 * [key] restarts the entrance (e.g. when the window is shown again).
 */
fun Modifier.staggeredEntrance(index: Int, key: Any? = Unit, stepMs: Int = 15, maxDelayMs: Int = 150, enabled: Boolean = true): Modifier = composed {
    val level = LocalMotion.current
    if (level == MotionLevel.REDUCED || !enabled) return@composed this
    val progress = remember(key) { Animatable(0f) }
    LaunchedEffect(key) {
        progress.snapTo(0f)
        delay((index * stepMs).coerceAtMost(maxDelayMs).toLong())
        progress.animateTo(1f, glide(level, Timing.OVERVIEW, EaseOutCubic))
    }
    val rise = if (level == MotionLevel.RICH) 20.dp else 8.dp
    graphicsLayer {
        val p = progress.value
        alpha = p.coerceIn(0f, 1f)
        translationY = (1f - p) * rise.toPx()
        val s = 0.92f + 0.08f * p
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
