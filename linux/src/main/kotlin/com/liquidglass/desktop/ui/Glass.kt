package com.liquidglass.desktop.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.liquidglass.desktop.model.normalizeHexColor
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Liquid Glass panel: the blurred wallpaper region exactly behind the panel (so it reads as
 * real refraction of what is underneath), a tint whose strength follows the glass intensity,
 * a top specular sheen and a light-catching rim.
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(28.dp),
    rimWidth: Dp = 1.dp,
    tintBoost: Float = 0f,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit,
) {
    val palette = LocalPalette.current
    val intensity = LocalGlassIntensity.current
    val wallpaper = LocalWallpaper.current
    val root = LocalRootSize.current
    val origin = LocalWindowOrigin.current
    var position by remember { mutableStateOf(Offset.Zero) }
    val tintAlpha = (0.12f + intensity * 0.5f + tintBoost).coerceIn(0f, 0.92f)
    Box(
        modifier = modifier
            .onGloballyPositioned { position = it.positionInRoot() }
            .clip(shape)
            .drawBehind {
                if (wallpaper != null && root.width > 0 && root.height > 0) {
                    drawCover(wallpaper.blurred, root, position + origin)
                } else {
                    drawRect(fallbackGradient(palette.dark))
                }
                drawRect(palette.tint.copy(alpha = tintAlpha))
                drawRect(
                    Brush.verticalGradient(
                        0f to palette.highlight,
                        0.45f to Color.Transparent,
                        endY = size.height,
                    ),
                )
            }
            .border(
                width = rimWidth,
                brush = Brush.linearGradient(
                    0f to palette.rimStrong,
                    0.35f to palette.rimWeak,
                    0.7f to palette.rimWeak,
                    1f to palette.rimStrong.copy(alpha = palette.rimStrong.alpha * 0.6f),
                ),
                shape = shape,
            ),
        contentAlignment = contentAlignment,
        content = content,
    )
}

/** Draws [image] scaled like ContentScale.Crop over [root], shifted so it lines up with the window. */
fun DrawScope.drawCover(image: ImageBitmap, root: IntSize, position: Offset) {
    val scale = max(root.width.toFloat() / image.width, root.height.toFloat() / image.height)
    val w = (image.width * scale).roundToInt()
    val h = (image.height * scale).roundToInt()
    val x = ((root.width - w) / 2f - position.x).roundToInt()
    val y = ((root.height - h) / 2f - position.y).roundToInt()
    drawImage(
        image = image,
        srcOffset = IntOffset.Zero,
        srcSize = IntSize(image.width, image.height),
        dstOffset = IntOffset(x, y),
        dstSize = IntSize(w, h),
        filterQuality = FilterQuality.Medium,
    )
}

fun fallbackGradient(dark: Boolean): Brush = if (dark) {
    Brush.linearGradient(listOf(Color(0xFF1B2A4A), Color(0xFF3B1F4F), Color(0xFF0F3B47)))
} else {
    Brush.linearGradient(listOf(Color(0xFFBFD7FF), Color(0xFFF3D1E8), Color(0xFFC9F1E8)))
}

/** "#RRGGBB" as a color; black for anything else. */
fun String.toColor(): Color = Color(0xFF000000 or (normalizeHexColor(this)?.substring(1)?.toLong(16) ?: 0L))
