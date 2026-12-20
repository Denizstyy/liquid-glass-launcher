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

enum class Glyph {
    Search, Settings, Play, Pause, Next, Previous, Close, Bolt, Grid, Library, Refresh,
    Volume, Mute, Wifi, Ethernet, Offline, Power, Lock, Logout, Moon, Sun, Pin, Plus, Folder, Terminal, Minimize,
    Sparkle, Send, Stop, Key,
}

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
            Glyph.Volume, Glyph.Mute -> {
                drawPath(
                    Path().apply {
                        moveTo(w * 0.1f, h * 0.38f); lineTo(w * 0.28f, h * 0.38f); lineTo(w * 0.5f, h * 0.16f)
                        lineTo(w * 0.5f, h * 0.84f); lineTo(w * 0.28f, h * 0.62f); lineTo(w * 0.1f, h * 0.62f); close()
                    },
                    color,
                )
                if (glyph == Glyph.Volume) {
                    drawArc(color, -50f, 100f, false, topLeft = Offset(w * 0.38f, h * 0.3f), size = Size(w * 0.36f, h * 0.4f), style = Stroke(w * 0.08f, cap = StrokeCap.Round))
                    drawArc(color, -55f, 110f, false, topLeft = Offset(w * 0.34f, h * 0.14f), size = Size(w * 0.58f, h * 0.72f), style = Stroke(w * 0.08f, cap = StrokeCap.Round))
                } else {
                    drawLine(color, Offset(w * 0.62f, h * 0.36f), Offset(w * 0.9f, h * 0.64f), strokeWidth = w * 0.09f, cap = StrokeCap.Round)
                    drawLine(color, Offset(w * 0.9f, h * 0.36f), Offset(w * 0.62f, h * 0.64f), strokeWidth = w * 0.09f, cap = StrokeCap.Round)
                }
            }
            Glyph.Wifi -> {
                for (i in 0 until 3) {
                    val r = w * (0.2f + i * 0.2f)
                    drawArc(color, -135f, 90f, false, topLeft = Offset(w * 0.5f - r, h * 0.82f - r), size = Size(r * 2, r * 2), style = Stroke(w * 0.09f, cap = StrokeCap.Round))
                }
                drawCircle(color, radius = w * 0.07f, center = Offset(w * 0.5f, h * 0.8f))
            }
            Glyph.Ethernet -> {
                drawRoundRect(color, Offset(w * 0.38f, h * 0.1f), Size(w * 0.24f, h * 0.24f), CornerRadius(w * 0.04f))
                drawLine(color, Offset(w * 0.5f, h * 0.34f), Offset(w * 0.5f, h * 0.55f), strokeWidth = w * 0.08f)
                drawLine(color, Offset(w * 0.18f, h * 0.55f), Offset(w * 0.82f, h * 0.55f), strokeWidth = w * 0.08f, cap = StrokeCap.Round)
                for (cx in listOf(0.18f, 0.82f)) {
                    drawLine(color, Offset(w * cx, h * 0.55f), Offset(w * cx, h * 0.66f), strokeWidth = w * 0.08f)
                    drawRoundRect(color, Offset(w * (cx - 0.12f), h * 0.66f), Size(w * 0.24f, h * 0.24f), CornerRadius(w * 0.04f))
                }
            }
            Glyph.Offline -> {
                drawArc(color, -135f, 90f, false, topLeft = Offset(w * 0.1f, h * 0.42f), size = Size(w * 0.8f, h * 0.8f), style = Stroke(w * 0.09f, cap = StrokeCap.Round))
                drawLine(color, Offset(w * 0.15f, h * 0.15f), Offset(w * 0.85f, h * 0.85f), strokeWidth = w * 0.09f, cap = StrokeCap.Round)
            }
            Glyph.Power -> {
                drawArc(color, -60f, 300f, false, topLeft = Offset(w * 0.16f, h * 0.18f), size = Size(w * 0.68f, h * 0.68f), style = Stroke(w * 0.1f, cap = StrokeCap.Round))
                drawLine(color, Offset(w * 0.5f, h * 0.08f), Offset(w * 0.5f, h * 0.46f), strokeWidth = w * 0.1f, cap = StrokeCap.Round)
            }
            Glyph.Lock -> {
                drawArc(color, 180f, 180f, false, topLeft = Offset(w * 0.3f, h * 0.12f), size = Size(w * 0.4f, h * 0.42f), style = Stroke(w * 0.09f))
                drawLine(color, Offset(w * 0.3f, h * 0.33f), Offset(w * 0.3f, h * 0.46f), strokeWidth = w * 0.09f)
                drawLine(color, Offset(w * 0.7f, h * 0.33f), Offset(w * 0.7f, h * 0.46f), strokeWidth = w * 0.09f)
                drawRoundRect(color, Offset(w * 0.2f, h * 0.44f), Size(w * 0.6f, h * 0.46f), CornerRadius(w * 0.08f))
            }
            Glyph.Logout -> {
                drawLine(color, Offset(w * 0.4f, h * 0.15f), Offset(w * 0.15f, h * 0.15f), strokeWidth = w * 0.09f, cap = StrokeCap.Round)
                drawLine(color, Offset(w * 0.15f, h * 0.15f), Offset(w * 0.15f, h * 0.85f), strokeWidth = w * 0.09f, cap = StrokeCap.Round)
                drawLine(color, Offset(w * 0.15f, h * 0.85f), Offset(w * 0.4f, h * 0.85f), strokeWidth = w * 0.09f, cap = StrokeCap.Round)
                drawLine(color, Offset(w * 0.38f, h * 0.5f), Offset(w * 0.88f, h * 0.5f), strokeWidth = w * 0.09f, cap = StrokeCap.Round)
                drawLine(color, Offset(w * 0.7f, h * 0.32f), Offset(w * 0.88f, h * 0.5f), strokeWidth = w * 0.09f, cap = StrokeCap.Round)
                drawLine(color, Offset(w * 0.7f, h * 0.68f), Offset(w * 0.88f, h * 0.5f), strokeWidth = w * 0.09f, cap = StrokeCap.Round)
            }
            Glyph.Moon -> {
                val moon = Path().apply {
                    addOval(androidx.compose.ui.geometry.Rect(w * 0.12f, h * 0.12f, w * 0.88f, h * 0.88f))
                }
                val cut = Path().apply {
                    addOval(androidx.compose.ui.geometry.Rect(w * 0.36f, h * 0.0f, w * 1.04f, h * 0.68f))
                }
                drawPath(Path.combine(androidx.compose.ui.graphics.PathOperation.Difference, moon, cut), color)
            }
            Glyph.Sun -> {
                drawCircle(color, radius = w * 0.18f, center = center)
                for (i in 0 until 8) {
                    val a = Math.toRadians(i * 45.0)
                    val c = kotlin.math.cos(a).toFloat()
                    val sn = kotlin.math.sin(a).toFloat()
                    drawLine(color, Offset(center.x + w * 0.3f * c, center.y + h * 0.3f * sn), Offset(center.x + w * 0.42f * c, center.y + h * 0.42f * sn), strokeWidth = w * 0.08f, cap = StrokeCap.Round)
                }
            }
            Glyph.Pin -> {
                drawRoundRect(color, Offset(w * 0.32f, h * 0.1f), Size(w * 0.36f, h * 0.34f), CornerRadius(w * 0.06f))
                drawLine(color, Offset(w * 0.2f, h * 0.5f), Offset(w * 0.8f, h * 0.5f), strokeWidth = w * 0.1f, cap = StrokeCap.Round)
                drawLine(color, Offset(w * 0.5f, h * 0.5f), Offset(w * 0.5f, h * 0.92f), strokeWidth = w * 0.08f, cap = StrokeCap.Round)
            }
            Glyph.Plus -> {
                drawLine(color, Offset(w * 0.5f, h * 0.18f), Offset(w * 0.5f, h * 0.82f), strokeWidth = w * 0.1f, cap = StrokeCap.Round)
                drawLine(color, Offset(w * 0.18f, h * 0.5f), Offset(w * 0.82f, h * 0.5f), strokeWidth = w * 0.1f, cap = StrokeCap.Round)
            }
            Glyph.Folder -> {
                drawRoundRect(color, Offset(w * 0.08f, h * 0.2f), Size(w * 0.38f, h * 0.2f), CornerRadius(w * 0.06f))
                drawRoundRect(color, Offset(w * 0.08f, h * 0.3f), Size(w * 0.84f, h * 0.52f), CornerRadius(w * 0.08f))
            }
            Glyph.Terminal -> {
                drawRoundRect(color, Offset(w * 0.08f, h * 0.16f), Size(w * 0.84f, h * 0.68f), CornerRadius(w * 0.1f), style = Stroke(w * 0.08f))
                drawLine(color, Offset(w * 0.26f, h * 0.38f), Offset(w * 0.4f, h * 0.5f), strokeWidth = w * 0.08f, cap = StrokeCap.Round)
                drawLine(color, Offset(w * 0.4f, h * 0.5f), Offset(w * 0.26f, h * 0.62f), strokeWidth = w * 0.08f, cap = StrokeCap.Round)
                drawLine(color, Offset(w * 0.48f, h * 0.64f), Offset(w * 0.72f, h * 0.64f), strokeWidth = w * 0.08f, cap = StrokeCap.Round)
            }
            Glyph.Minimize -> drawLine(color, Offset(w * 0.22f, h * 0.7f), Offset(w * 0.78f, h * 0.7f), strokeWidth = w * 0.1f, cap = StrokeCap.Round)
            Glyph.Refresh -> {
                drawArc(color, 30f, 280f, false, topLeft = Offset(w * 0.18f, h * 0.18f), size = Size(w * 0.64f, h * 0.64f), style = stroke)
                drawPath(Path().apply { moveTo(w * 0.72f, h * 0.08f); lineTo(w * 0.86f, h * 0.34f); lineTo(w * 0.58f, h * 0.34f); close() }, color)
            }
            Glyph.Sparkle -> {
                fun star(cx: Float, cy: Float, r: Float) = Path().apply {
                    moveTo(cx, cy - r)
                    quadraticTo(cx + r * 0.12f, cy - r * 0.12f, cx + r, cy)
                    quadraticTo(cx + r * 0.12f, cy + r * 0.12f, cx, cy + r)
                    quadraticTo(cx - r * 0.12f, cy + r * 0.12f, cx - r, cy)
                    quadraticTo(cx - r * 0.12f, cy - r * 0.12f, cx, cy - r)
                    close()
                }
                drawPath(star(w * 0.42f, h * 0.56f, w * 0.36f), color)
                drawPath(star(w * 0.8f, h * 0.2f, w * 0.16f), color)
            }
            Glyph.Send -> {
                drawLine(color, Offset(w * 0.5f, h * 0.84f), Offset(w * 0.5f, h * 0.18f), strokeWidth = w * 0.12f, cap = StrokeCap.Round)
                drawLine(color, Offset(w * 0.22f, h * 0.44f), Offset(w * 0.5f, h * 0.16f), strokeWidth = w * 0.12f, cap = StrokeCap.Round)
                drawLine(color, Offset(w * 0.78f, h * 0.44f), Offset(w * 0.5f, h * 0.16f), strokeWidth = w * 0.12f, cap = StrokeCap.Round)
            }
            Glyph.Stop -> drawRoundRect(color, Offset(w * 0.24f, h * 0.24f), Size(w * 0.52f, h * 0.52f), CornerRadius(w * 0.1f))
            Glyph.Key -> {
                drawCircle(color, radius = w * 0.2f, center = Offset(w * 0.32f, h * 0.5f), style = stroke)
                drawLine(color, Offset(w * 0.52f, h * 0.5f), Offset(w * 0.9f, h * 0.5f), strokeWidth = w * 0.1f, cap = StrokeCap.Round)
                drawLine(color, Offset(w * 0.78f, h * 0.5f), Offset(w * 0.78f, h * 0.68f), strokeWidth = w * 0.1f, cap = StrokeCap.Round)
            }
        }
    }
}
