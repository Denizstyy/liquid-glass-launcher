package com.liquidglass.launcher.ui.components

import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.EaseOutQuad
import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.animation.togetherWith
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.scaleOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ContentTransform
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
import androidx.compose.animation.core.repeatable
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
import androidx.compose.runtime.snapshots.Snapshot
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
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChangedIgnoreConsumed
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

/** How long things take in GNOME Shell 50 (Ubuntu 26.04), in milliseconds; the Linux launcher uses the same. */
object Timing {
    /** The overview opening and closing. */
    const val OVERVIEW = 250
    /** Menus. */
    const val POPUP = 150
    /** Pages of the application grid. */
    const val PAGE = 300
    /** Folders of the application grid. */
    const val FOLDER = 200
    /** All that is left with reduced motion: a short fade. */
    const val REDUCED = 100
}

/** Movement that slows down into place without overshooting; short with reduced motion. */
fun <T> glide(level: MotionLevel, ms: Int, easing: Easing = EaseOutQuad): FiniteAnimationSpec<T> =
    tween(if (level == MotionLevel.REDUCED) ms.coerceAtMost(Timing.REDUCED) else ms, easing = easing)

/** Sheets over the home screen come forward while fading in. */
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

/** [value], or what it was before [hold] became true. Keeps content still while it goes away. */
@Composable
fun <T> held(value: T, hold: Boolean): T {
    val last = remember { arrayOf<Any?>(value) }
    if (!hold) last[0] = value
    @Suppress("UNCHECKED_CAST")
    return last[0] as T
}

/** Sheets that rise from the bottom edge (settings, widgets). */
fun riseEnter(level: MotionLevel): EnterTransition {
    val fade = fadeIn(glide(level, Timing.OVERVIEW))
    return if (level == MotionLevel.REDUCED) fade else fade + slideInVertically(glide(level, Timing.OVERVIEW, EaseOutCubic)) { it / 5 }
}

fun riseExit(level: MotionLevel): ExitTransition {
    val fade = fadeOut(glide(level, Timing.POPUP))
    return if (level == MotionLevel.REDUCED) fade else fade + slideOutVertically(glide(level, Timing.POPUP)) { it / 8 }
}

/** A folder grows out of its tile at [origin] and folds back into it. */
fun folderEnter(level: MotionLevel, origin: TransformOrigin): EnterTransition {
    val fade = fadeIn(glide(level, Timing.POPUP))
    return if (level == MotionLevel.REDUCED) fade else fade + scaleIn(glide(level, Timing.OVERVIEW, EaseOutCubic), initialScale = 0.22f, transformOrigin = origin)
}

fun folderExit(level: MotionLevel, origin: TransformOrigin): ExitTransition {
    val fade = fadeOut(glide(level, Timing.FOLDER))
    return if (level == MotionLevel.REDUCED) fade else fade + scaleOut(glide(level, Timing.FOLDER), targetScale = 0.22f, transformOrigin = origin)
}

/** Spring used for physical movements (press, bounce, magnification). */
fun <T> bouncy(level: MotionLevel) = spring<T>(
    dampingRatio = if (level == MotionLevel.RICH) 0.7f else Spring.DampingRatioNoBouncy,
    stiffness = Spring.StiffnessMediumLow,
)

/**
 * Fades, lifts and scales content in when it appears, delayed by [index] so a grid ripples in.
 * Changing [key] replays the entrance (e.g. each time the launcher comes back to the front);
 * null means the content is simply there.
 */
fun Modifier.staggeredEntrance(index: Int, key: Any? = Unit, stepMs: Int = 15, maxDelayMs: Int = 150): Modifier = composed {
    val level = LocalMotion.current
    if (level == MotionLevel.REDUCED) return@composed this
    val progress = remember(key) { Animatable(if (key == null) 1f else 0f) }
    LaunchedEffect(key) {
        if (key == null) return@LaunchedEffect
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

/**
 * Entrance key for one page of the home screen: follows [tick] while the page is [shown] and keeps
 * its value otherwise. Turning pages must not change it, or every icon vanishes and comes back mid-swipe.
 */
@Composable
fun entranceKey(tick: Int, shown: () -> Boolean): Int? {
    val last = remember { arrayOfNulls<Int>(1) }
    return remember(tick) {
        if (Snapshot.withoutReadObservation(shown)) last[0] = tick
        last[0]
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
                // Someone taking the finger over (a page swipe, a list) ends the press too.
                do {
                    val event = awaitPointerEvent(PointerEventPass.Final)
                } while (event.changes.any { it.pressed } && event.changes.none { it.isConsumed && it.positionChangedIgnoreConsumed() })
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
        lightBand(x, color)
    }
}

/** The light band of [shimmer], passing twice when the content appears and then gone. */
fun Modifier.glint(color: Color): Modifier = composed {
    if (LocalMotion.current == MotionLevel.REDUCED) return@composed this
    val x = remember { Animatable(-1f) }
    LaunchedEffect(Unit) { x.animateTo(2f, repeatable(2, tween(1_400, easing = LinearEasing))) }
    drawWithContent {
        drawContent()
        if (x.value < 2f) lightBand(x.value, color)
    }
}

private fun DrawScope.lightBand(x: Float, color: Color) {
    val w = size.width
    drawRect(
        Brush.linearGradient(
            listOf(Color.Transparent, color, Color.Transparent),
            start = Offset(w * x - w * 0.4f, 0f),
            end = Offset(w * x, size.height),
        ),
    )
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
