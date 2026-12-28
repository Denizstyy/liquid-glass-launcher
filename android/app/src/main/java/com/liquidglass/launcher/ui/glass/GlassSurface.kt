package com.liquidglass.launcher.ui.glass

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChangedIgnoreConsumed
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.liquidglass.launcher.ui.components.PressOutcome
import com.liquidglass.launcher.ui.components.awaitPressOutcome
import com.liquidglass.launcher.ui.theme.LocalGlassStyle
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.random.Random

/** How a glass surface is rendered on this device / backdrop combination. */
enum class GlassRenderMode {
    /** API 33+: blur + AGSL refraction, dispersion, rim and touch optics. */
    SHADER,
    /** API 31–32: realtime RenderEffect blur of the backdrop. */
    BLUR,
    /** API 26–30: pre-blurred backdrop bitmap. */
    PREBLURRED,
    /** No backdrop bitmap available: layered translucent glass over the system wallpaper. */
    TRANSLUCENT,
}

/**
 * The image glass surfaces refract and where it is drawn on screen. [destination] reads
 * snapshot state (viewport size, pager parallax), so any draw block calling it is invalidated
 * automatically when the wallpaper moves.
 */
@Stable
class GlassBackdrop(
    val sharp: ImageBitmap?,
    val blurred: ImageBitmap?,
    private val viewport: State<IntSize>,
    private val parallax: () -> Float,
) {
    val hasImage: Boolean get() = sharp != null

    fun destination(): Rect? {
        val image = sharp ?: return null
        val vp = viewport.value
        if (vp.width <= 0 || vp.height <= 0) return null
        val scale = max(vp.width * PARALLAX_WIDTH / image.width, vp.height.toFloat() / image.height)
        val w = image.width * scale
        val h = image.height * scale
        val travel = (w - vp.width).coerceAtLeast(0f)
        val left = -travel * parallax().coerceIn(0f, 1f)
        val top = (vp.height - h) / 2f
        return Rect(left, top, left + w, top + h)
    }

    companion object {
        const val PARALLAX_WIDTH = 1.12f
        val None = GlassBackdrop(null, null, mutableStateOf(IntSize.Zero)) { 0f }
    }
}

val LocalGlassBackdrop = staticCompositionLocalOf { GlassBackdrop.None }

/** Draws the backdrop as seen from a layer whose top-left is at [originInRoot]. */
fun DrawScope.drawBackdrop(backdrop: GlassBackdrop, originInRoot: Offset, useBlurred: Boolean) {
    val dst = backdrop.destination() ?: return
    val image = (if (useBlurred) backdrop.blurred else null) ?: backdrop.sharp ?: return
    drawImage(
        image = image,
        dstOffset = IntOffset((dst.left - originInRoot.x).roundToInt(), (dst.top - originInRoot.y).roundToInt()),
        dstSize = IntSize(dst.width.roundToInt(), dst.height.roundToInt()),
        filterQuality = FilterQuality.Low,
    )
}

fun resolveGlassMode(backdrop: GlassBackdrop): GlassRenderMode = when {
    backdrop.sharp == null -> GlassRenderMode.TRANSLUCENT
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && GlassShaders.isAvailable -> GlassRenderMode.SHADER
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> GlassRenderMode.BLUR
    backdrop.blurred != null -> GlassRenderMode.PREBLURRED
    else -> GlassRenderMode.TRANSLUCENT
}

/** Tileable film-grain texture shared by all glass surfaces. */
object GlassNoise {
    val brush: ShaderBrush by lazy {
        val size = 96
        val random = Random(0x4C47)
        val pixels = IntArray(size * size) {
            val v = random.nextInt(256)
            (random.nextInt(40, 110) shl 24) or (v shl 16) or (v shl 8) or v
        }
        val bitmap = Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
        ShaderBrush(ImageShader(bitmap.asImageBitmap(), TileMode.Repeated, TileMode.Repeated))
    }
}

@Stable
private class GlassTouchState {
    var position by mutableStateOf(Offset.Unspecified)
    var pressed by mutableStateOf(false)
    var timeSeconds by mutableFloatStateOf(0f)
}

/**
 * Liquid Glass container. Renders (bottom to top): the refracted/blurred backdrop, tint,
 * sheen, inner glow, noise grain, the touch highlight, the specular rim, then [content].
 * The surface reacts to touch with a springy press scale and a light that follows the finger.
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(28.dp),
    blurRadius: Dp = LocalGlassStyle.current.blurRadius,
    refractionStrength: Float = LocalGlassStyle.current.refraction,
    glassTint: Color = LocalGlassStyle.current.tint,
    glassAlpha: Float = LocalGlassStyle.current.glassAlpha,
    borderHighlightWidth: Dp = 1.dp,
    rimAlpha: Float = LocalGlassStyle.current.rimIntensity,
    enableNoise: Boolean = LocalGlassStyle.current.enableNoise,
    pressScaleFactor: Float = 0.96f,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val backdrop = LocalGlassBackdrop.current
    val isLight = LocalGlassStyle.current.isLight
    val plain = LocalGlassStyle.current.plain
    val mode = remember(backdrop, plain) { if (plain) GlassRenderMode.TRANSLUCENT else resolveGlassMode(backdrop) }
    val density = LocalDensity.current
    val blurPx = with(density) { blurRadius.toPx() }
    val marginPx = if (mode == GlassRenderMode.SHADER || mode == GlassRenderMode.BLUR) blurPx.roundToInt().coerceAtLeast(1) else 0

    val touch = remember { GlassTouchState() }
    val press = animateFloatAsState(
        targetValue = if (touch.pressed) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow),
        label = "glassPress",
    )
    val origin = remember { mutableStateOf(Offset.Zero) }
    val shaderHolder = remember(mode) {
        if (mode == GlassRenderMode.SHADER && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            GlassShaderHolder.createOrNull()
        } else {
            null
        }
    }
    val clickable = onClick != null || onLongClick != null
    val currentOnClick by rememberUpdatedState(onClick)
    val currentOnLongClick by rememberUpdatedState(onLongClick)
    val haptics = LocalHapticFeedback.current

    if (mode == GlassRenderMode.SHADER) {
        LaunchedEffect(touch.pressed) {
            if (touch.pressed) {
                val start = withFrameNanos { it }
                while (true) {
                    withFrameNanos { now -> touch.timeSeconds = (now - start) / 1_000_000_000f }
                }
            }
        }
    }

    val tintAlpha = when (mode) {
        // Nothing behind it is blurred, so the text on it needs more to stand on.
        GlassRenderMode.TRANSLUCENT -> if (plain) 0.5f + glassAlpha * 0.45f else 0.28f + glassAlpha * 0.5f
        else -> glassAlpha * (if (isLight) 0.62f else 0.55f)
    }

    Box(
        modifier = modifier
            .graphicsLayer {
                if (clickable) {
                    val s = 1f - (1f - pressScaleFactor) * press.value
                    scaleX = s
                    scaleY = s
                }
            }
            .onGloballyPositioned { origin.value = it.positionInRoot() }
            .clip(shape)
            .then(
                if (clickable) {
                    Modifier.semantics(mergeDescendants = true) {
                        role = Role.Button
                        if (onClick != null) onClick { currentOnClick?.invoke(); true }
                        if (onLongClick != null) onLongClick { currentOnLongClick?.invoke(); true }
                    }
                } else {
                    Modifier
                },
            )
            .pointerInput(clickable) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    touch.position = down.position
                    touch.pressed = true
                    try {
                        if (!clickable) {
                            while (true) {
                                // The light goes out when a page swipe or a list takes the finger over.
                                val event = awaitPointerEvent(PointerEventPass.Final)
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed || (change.isConsumed && change.positionChangedIgnoreConsumed())) break
                                touch.position = change.position
                            }
                        } else {
                            val outcome = awaitPressOutcome(
                                down = down,
                                allowDragStart = false,
                                longPressEnabled = currentOnLongClick != null,
                                onMove = { touch.position = it },
                            )
                            touch.pressed = false
                            when (outcome) {
                                PressOutcome.Tap -> currentOnClick?.invoke()
                                PressOutcome.LongPress -> {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    currentOnLongClick?.invoke()
                                }
                                else -> Unit
                            }
                        }
                    } finally {
                        touch.pressed = false
                    }
                }
            },
        contentAlignment = contentAlignment,
    ) {
        if (mode != GlassRenderMode.TRANSLUCENT) {
            // Backdrop layer, expanded by the blur radius so edges blur against real pixels.
            Spacer(
                Modifier
                    .matchParentSize()
                    .layout { measurable, constraints ->
                        val w = constraints.maxWidth
                        val h = constraints.maxHeight
                        val placeable = measurable.measure(
                            androidx.compose.ui.unit.Constraints.fixed(w + marginPx * 2, h + marginPx * 2),
                        )
                        layout(w, h) { placeable.place(-marginPx, -marginPx) }
                    }
                    .graphicsLayer {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            val surfaceW = size.width - marginPx * 2
                            val surfaceH = size.height - marginPx * 2
                            val effect = when (mode) {
                                GlassRenderMode.SHADER -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) shaderHolder?.let { holder ->
                                    val corner = cornerRadiusOf(shape, Size(surfaceW, surfaceH), this)
                                    val pos = touch.position
                                    holder.effect(
                                        surfaceWidth = surfaceW,
                                        surfaceHeight = surfaceH,
                                        insetPx = marginPx.toFloat(),
                                        cornerRadiusPx = corner,
                                        refraction = refractionStrength,
                                        touchX = if (pos.isSpecified()) pos.x else surfaceW / 2f,
                                        touchY = if (pos.isSpecified()) pos.y else surfaceH / 2f,
                                        touchStrength = press.value,
                                        timeSeconds = touch.timeSeconds,
                                        rimIntensity = rimAlpha,
                                        tintArgb = glassTint.copy(alpha = tintAlpha).toArgb(),
                                        blurRadiusPx = blurPx,
                                    )
                                } ?: GlassShaders.blurEffect(blurPx) else GlassShaders.blurEffect(blurPx)
                                GlassRenderMode.BLUR -> GlassShaders.blurEffect(blurPx)
                                else -> null
                            }
                            renderEffect = effect?.asComposeRenderEffect()
                        }
                    }
                    .drawBehind {
                        val o = origin.value
                        drawBackdrop(
                            backdrop = backdrop,
                            originInRoot = Offset(o.x - marginPx, o.y - marginPx),
                            useBlurred = mode == GlassRenderMode.PREBLURRED,
                        )
                    },
            )
        }

        // Tint, sheen, glow, grain, touch light and specular rim.
        Spacer(
            Modifier
                .matchParentSize()
                .drawWithCache {
                    val outline = shape.createOutline(size, layoutDirection, this)
                    if (plain) {
                        val fill = glassTint.copy(alpha = tintAlpha)
                        val lit = Color.White.copy(alpha = if (isLight) 0.10f else 0.08f)
                        val edge = Color.White.copy(alpha = (if (isLight) 0.5f else 0.22f) * rimAlpha)
                        val edgeStroke = Stroke(width = borderHighlightWidth.toPx() * 2f)
                        return@drawWithCache onDrawBehind {
                            drawRect(fill)
                            if (press.value > 0.01f) drawRect(lit, alpha = press.value.coerceIn(0f, 1f))
                            drawOutline(outline, edge, style = edgeStroke)
                        }
                    }
                    val rimPx = borderHighlightWidth.toPx()
                    val shaderMode = mode == GlassRenderMode.SHADER
                    val tintFill = if (shaderMode) Color.Transparent else glassTint.copy(alpha = tintAlpha)
                    val sheen = Brush.linearGradient(
                        0f to Color.White.copy(alpha = if (isLight) 0.22f else 0.14f),
                        0.45f to Color.White.copy(alpha = 0.03f),
                        1f to Color.Transparent,
                        start = Offset.Zero,
                        end = Offset(size.width * 0.7f, size.height),
                    )
                    val depth = Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.7f to Color.Transparent,
                        1f to Color.Black.copy(alpha = if (isLight) 0.04f else 0.10f),
                    )
                    val glowWide = Stroke(width = min(size.minDimension * 0.18f, 14.dp.toPx()))
                    val glowTight = Stroke(width = 5.dp.toPx())
                    val glowColor = Color.White.copy(alpha = if (isLight) 0.10f else 0.05f)
                    onDrawBehind {
                        if (tintFill.alpha > 0f) drawRect(tintFill)
                        if (!shaderMode) {
                            drawRect(sheen)
                            drawOutline(outline, glowColor, style = glowWide)
                            drawOutline(outline, glowColor, style = glowTight)
                        }
                        drawRect(depth)
                        if (enableNoise) drawRect(GlassNoise.brush, alpha = if (isLight) 0.035f else 0.05f)
                        val strength = press.value
                        val pos = touch.position
                        if (!shaderMode && strength > 0.01f && pos.isSpecified()) {
                            val radius = size.maxDimension * 0.6f
                            drawCircle(
                                brush = Brush.radialGradient(
                                    0f to Color.White.copy(alpha = 0.22f * strength),
                                    1f to Color.Transparent,
                                    center = pos,
                                    radius = radius,
                                ),
                                radius = radius,
                                center = pos,
                            )
                        }
                        drawSpecularRim(outline, rimPx, if (shaderMode) rimAlpha * 0.55f else rimAlpha, isLight)
                    }
                },
        )
        content()
    }
}

private fun Offset.isSpecified(): Boolean = this != Offset.Unspecified && !x.isNaN() && !y.isNaN()

/** Equivalent corner radius used by the SDF in the shader. */
private fun cornerRadiusOf(shape: Shape, size: Size, density: androidx.compose.ui.unit.Density): Float {
    if (size.width <= 0f || size.height <= 0f) return 0f
    return when (val outline = shape.createOutline(size, LayoutDirection.Ltr, density)) {
        is Outline.Rounded -> outline.roundRect.topLeftCornerRadius.x
        is Outline.Rectangle -> 0f
        is Outline.Generic -> size.minDimension * 0.24f
    }
}
