package com.liquidglass.launcher.ui.glass

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Builds the light-catching rim brush: bright at the top-left (key light), dim along the
 * middle, with a softer bounce highlight at the bottom-right — the way a thick glass edge reads.
 */
fun specularRimBrush(width: Float, height: Float, rimAlpha: Float, isLight: Boolean): Brush {
    val a = rimAlpha.coerceIn(0f, 1f)
    val key = Color.White.copy(alpha = (if (isLight) 0.95f else 0.75f) * a)
    val mid = Color.White.copy(alpha = (if (isLight) 0.22f else 0.10f) * a)
    val bounce = Color.White.copy(alpha = (if (isLight) 0.55f else 0.38f) * a)
    return Brush.linearGradient(
        0f to key,
        0.38f to mid,
        0.62f to mid,
        1f to bounce,
        start = Offset.Zero,
        end = Offset(width, height),
    )
}

/** Draws the specular rim for an already-created [outline]. */
fun DrawScope.drawSpecularRim(outline: Outline, strokeWidthPx: Float, rimAlpha: Float, isLight: Boolean) {
    if (rimAlpha <= 0.01f || strokeWidthPx <= 0f) return
    val brush = specularRimBrush(size.width, size.height, rimAlpha, isLight)
    // The outline sits on the clip edge: stroke twice the width so the visible inner half matches.
    drawOutline(outline, brush, style = Stroke(width = strokeWidthPx * 2f))
}

/** Modifier form for surfaces that are not full [GlassSurface]s (e.g. icon plates). */
fun Modifier.specularBorder(
    shape: Shape,
    width: Dp = 1.dp,
    rimAlpha: Float = 0.7f,
    isLight: Boolean = false,
): Modifier = drawWithCache {
    val outline = shape.createOutline(size, layoutDirection, this)
    val stroke = Stroke(width = width.toPx() * 2f)
    val brush = specularRimBrush(size.width, size.height, rimAlpha, isLight)
    onDrawWithContent {
        drawContent()
        if (rimAlpha > 0.01f) drawOutline(outline, brush, style = stroke)
    }
}
