package com.liquidglass.desktop.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class Glyph { Search, Settings, Play, Pause, Next, Previous, Close, Bolt, Grid, Library, Refresh }

/** Small vector glyphs drawn with paths, so the app needs no icon font or resources. */
@Composable
fun GlyphIcon(glyph: Glyph, color: Color, modifier: Modifier = Modifier, size: Dp = 18.dp) {
    Canvas(modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = Stroke(width = w * 0.1f, cap = StrokeCap.Round)
        when (glyph) {
            Glyph.Search -> {
                drawCircle(color, radius = w * 0.3f, center = Offset(w * 0.42f, h * 0.42f), style = stroke)
                drawLine(color, Offset(w * 0.64f, h * 0.64f), Offset(w * 0.9f, h * 0.9f), strokeWidth = w * 0.11f, cap = StrokeCap.Round)
            }
            Glyph.Settings -> {
                drawCircle(color, radius = w * 0.17f, center = center, style = stroke)
                for (i in 0 until 8) {
                    val a = Math.toRadians(i * 45.0)
                    val inner = Offset(center.x + (w * 0.3f * kotlin.math.cos(a)).toFloat(), center.y + (h * 0.3f * kotlin.math.sin(a)).toFloat())
                    val outer = Offset(center.x + (w * 0.45f * kotlin.math.cos(a)).toFloat(), center.y + (h * 0.45f * kotlin.math.sin(a)).toFloat())
                    drawLine(color, inner, outer, strokeWidth = w * 0.12f, cap = StrokeCap.Round)
                }
                drawCircle(color, radius = w * 0.31f, center = center, style = Stroke(width = w * 0.08f))
            }
            Glyph.Play -> drawPath(
                Path().apply { moveTo(w * 0.3f, h * 0.18f); lineTo(w * 0.84f, h * 0.5f); lineTo(w * 0.3f, h * 0.82f); close() },
                color,
            )
            Glyph.Pause -> {
                drawRoundRect(color, Offset(w * 0.24f, h * 0.18f), Size(w * 0.17f, h * 0.64f), CornerRadius(w * 0.05f))
                drawRoundRect(color, Offset(w * 0.59f, h * 0.18f), Size(w * 0.17f, h * 0.64f), CornerRadius(w * 0.05f))
            }
            Glyph.Next, Glyph.Previous -> {
                val flip = glyph == Glyph.Previous
                fun x(v: Float) = if (flip) w - v else v
                drawPath(Path().apply { moveTo(x(w * 0.12f), h * 0.22f); lineTo(x(w * 0.5f), h * 0.5f); lineTo(x(w * 0.12f), h * 0.78f); close() }, color)
                drawPath(Path().apply { moveTo(x(w * 0.48f), h * 0.22f); lineTo(x(w * 0.86f), h * 0.5f); lineTo(x(w * 0.48f), h * 0.78f); close() }, color)
            }
            Glyph.Close -> {
                drawLine(color, Offset(w * 0.25f, h * 0.25f), Offset(w * 0.75f, h * 0.75f), strokeWidth = w * 0.1f, cap = StrokeCap.Round)
                drawLine(color, Offset(w * 0.75f, h * 0.25f), Offset(w * 0.25f, h * 0.75f), strokeWidth = w * 0.1f, cap = StrokeCap.Round)
            }
            Glyph.Bolt -> drawPath(
                Path().apply {
                    moveTo(w * 0.58f, h * 0.05f); lineTo(w * 0.2f, h * 0.56f); lineTo(w * 0.46f, h * 0.56f)
                    lineTo(w * 0.4f, h * 0.95f); lineTo(w * 0.8f, h * 0.42f); lineTo(w * 0.54f, h * 0.42f); close()
                },
                color,
            )
            Glyph.Grid -> for (r in 0 until 3) for (c in 0 until 3) {
                drawRoundRect(color, Offset(w * (0.1f + c * 0.3f), h * (0.1f + r * 0.3f)), Size(w * 0.22f, h * 0.22f), CornerRadius(w * 0.06f))
            }
            Glyph.Library -> {
                drawRoundRect(color, Offset(w * 0.1f, h * 0.1f), Size(w * 0.36f, h * 0.36f), CornerRadius(w * 0.1f))
                drawRoundRect(color, Offset(w * 0.54f, h * 0.1f), Size(w * 0.36f, h * 0.36f), CornerRadius(w * 0.1f))
                drawRoundRect(color, Offset(w * 0.1f, h * 0.54f), Size(w * 0.36f, h * 0.36f), CornerRadius(w * 0.1f))
                for (r in 0 until 2) for (c in 0 until 2) {
                    drawRoundRect(color, Offset(w * (0.56f + c * 0.18f), h * (0.56f + r * 0.18f)), Size(w * 0.14f, h * 0.14f), CornerRadius(w * 0.04f))
                }
            }
            Glyph.Refresh -> {
                drawArc(color, 30f, 280f, false, topLeft = Offset(w * 0.18f, h * 0.18f), size = Size(w * 0.64f, h * 0.64f), style = stroke)
                drawPath(Path().apply { moveTo(w * 0.72f, h * 0.08f); lineTo(w * 0.86f, h * 0.34f); lineTo(w * 0.58f, h * 0.34f); close() }, color)
            }
        }
    }
}
