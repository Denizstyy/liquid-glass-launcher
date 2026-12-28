package com.liquidglass.launcher.ui.components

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
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Vector glyphs drawn directly (no icon font dependency), SF Symbols-like stroke weight. */
enum class Glyph {
    Search, Plus, Minus, Close, Gear, Check, Trash, Grid, Bolt, List, Wallpaper, Home, Widget,
    Play, Pause, Next, Previous, Flashlight, Camera, LockClosed, LockOpen, Alarm, Music, Bell,
    Sparkle, Send, Stop, Key, Pencil, Hidden, Up, Down, Left, Right, Phone, Mail, Wifi, Bluetooth, Volume,
}

@Composable
fun GlassGlyph(glyph: Glyph, color: Color, modifier: Modifier = Modifier, size: Dp = 18.dp, strokeWidth: Dp = 2.dp) {
    Canvas(modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sw = strokeWidth.toPx()
        val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        when (glyph) {
            Glyph.Search -> {
                val r = w * 0.32f
                val c = Offset(w * 0.42f, h * 0.42f)
                drawCircle(color, r, c, style = stroke)
                drawLine(color, Offset(c.x + r * 0.72f, c.y + r * 0.72f), Offset(w * 0.9f, h * 0.9f), sw, StrokeCap.Round)
            }
            Glyph.Wifi -> {
                val c = Offset(w / 2, h * 0.8f)
                drawCircle(color, w * 0.07f, c)
                for (r in listOf(0.28f, 0.5f, 0.72f)) {
                    drawArc(color, 225f, 90f, useCenter = false, topLeft = Offset(c.x - w * r, c.y - w * r), size = Size(w * r * 2, w * r * 2), style = stroke)
                }
            }
            Glyph.Bluetooth -> drawPath(
                Path().apply {
                    moveTo(w * 0.26f, h * 0.3f)
                    lineTo(w * 0.72f, h * 0.7f)
                    lineTo(w / 2, h * 0.92f)
                    lineTo(w / 2, h * 0.08f)
                    lineTo(w * 0.72f, h * 0.3f)
                    lineTo(w * 0.26f, h * 0.7f)
                },
                color, style = stroke,
            )
            Glyph.Volume -> {
                drawPath(
                    Path().apply {
                        moveTo(w * 0.08f, h * 0.38f)
                        lineTo(w * 0.26f, h * 0.38f)
                        lineTo(w * 0.5f, h * 0.18f)
                        lineTo(w * 0.5f, h * 0.82f)
                        lineTo(w * 0.26f, h * 0.62f)
                        lineTo(w * 0.08f, h * 0.62f)
                        close()
                    },
                    color, style = stroke,
                )
                drawArc(color, -45f, 90f, useCenter = false, topLeft = Offset(w * 0.42f, h * 0.34f), size = Size(w * 0.32f, h * 0.32f), style = stroke)
                drawArc(color, -45f, 90f, useCenter = false, topLeft = Offset(w * 0.32f, h * 0.2f), size = Size(w * 0.6f, h * 0.6f), style = stroke)
            }
            Glyph.Plus -> {
                drawLine(color, Offset(w / 2, h * 0.15f), Offset(w / 2, h * 0.85f), sw, StrokeCap.Round)
                drawLine(color, Offset(w * 0.15f, h / 2), Offset(w * 0.85f, h / 2), sw, StrokeCap.Round)
            }
            Glyph.Up, Glyph.Down -> {
                val tip = h * if (glyph == Glyph.Up) 0.32f else 0.68f
                val end = h - tip
                drawPath(Path().apply { moveTo(w * 0.18f, end); lineTo(w / 2, tip); lineTo(w * 0.82f, end) }, color, style = stroke)
            }
            Glyph.Left, Glyph.Right -> {
                val tip = w * if (glyph == Glyph.Left) 0.32f else 0.68f
                val end = w - tip
                drawPath(Path().apply { moveTo(end, h * 0.18f); lineTo(tip, h / 2); lineTo(end, h * 0.82f) }, color, style = stroke)
            }
            Glyph.Phone -> drawPath(
                Path().apply {
                    moveTo(w * 0.12f, h * 0.16f)
                    lineTo(w * 0.34f, h * 0.1f); lineTo(w * 0.44f, h * 0.34f); lineTo(w * 0.33f, h * 0.45f)
                    quadraticTo(w * 0.4f, h * 0.6f, w * 0.55f, h * 0.67f)
                    lineTo(w * 0.66f, h * 0.56f); lineTo(w * 0.9f, h * 0.66f); lineTo(w * 0.84f, h * 0.88f)
                    quadraticTo(w * 0.2f, h * 0.92f, w * 0.12f, h * 0.16f)
                    close()
                },
                color, style = stroke,
            )
            Glyph.Mail -> {
                drawRoundRect(color, Offset(w * 0.08f, h * 0.2f), Size(w * 0.84f, h * 0.6f), CornerRadius(w * 0.1f), style = stroke)
                drawPath(Path().apply { moveTo(w * 0.14f, h * 0.28f); lineTo(w / 2, h * 0.56f); lineTo(w * 0.86f, h * 0.28f) }, color, style = stroke)
            }
            Glyph.Minus -> drawLine(color, Offset(w * 0.2f, h / 2), Offset(w * 0.8f, h / 2), sw, StrokeCap.Round)
            Glyph.Close -> {
                drawLine(color, Offset(w * 0.22f, h * 0.22f), Offset(w * 0.78f, h * 0.78f), sw, StrokeCap.Round)
                drawLine(color, Offset(w * 0.78f, h * 0.22f), Offset(w * 0.22f, h * 0.78f), sw, StrokeCap.Round)
            }
            Glyph.Gear -> {
                val c = Offset(w / 2, h / 2)
                drawCircle(color, w * 0.26f, c, style = stroke)
                drawCircle(color, w * 0.09f, c)
                for (i in 0 until 8) {
                    rotate(i * 45f, c) {
                        drawLine(color, Offset(c.x, h * 0.06f), Offset(c.x, h * 0.2f), sw * 1.3f, StrokeCap.Round)
                    }
                }
            }
            Glyph.Check -> {
                val p = Path().apply {
                    moveTo(w * 0.18f, h * 0.52f)
                    lineTo(w * 0.42f, h * 0.76f)
                    lineTo(w * 0.84f, h * 0.26f)
                }
                drawPath(p, color, style = stroke)
            }
            Glyph.Trash -> {
                drawLine(color, Offset(w * 0.14f, h * 0.24f), Offset(w * 0.86f, h * 0.24f), sw, StrokeCap.Round)
                drawLine(color, Offset(w * 0.38f, h * 0.1f), Offset(w * 0.62f, h * 0.1f), sw, StrokeCap.Round)
                val body = Path().apply {
                    moveTo(w * 0.22f, h * 0.3f)
                    lineTo(w * 0.28f, h * 0.9f)
                    lineTo(w * 0.72f, h * 0.9f)
                    lineTo(w * 0.78f, h * 0.3f)
                }
                drawPath(body, color, style = stroke)
            }
            Glyph.Grid -> {
                val s = w * 0.36f
                val gap = w * 0.12f
                val start = (w - s * 2 - gap) / 2
                for (r in 0..1) for (c in 0..1) {
                    drawRoundRect(
                        color,
                        topLeft = Offset(start + c * (s + gap), start + r * (s + gap)),
                        size = Size(s, s),
                        cornerRadius = CornerRadius(s * 0.3f),
                    )
                }
            }
            Glyph.Bolt -> {
                val p = Path().apply {
                    moveTo(w * 0.58f, h * 0.05f)
                    lineTo(w * 0.2f, h * 0.56f)
                    lineTo(w * 0.48f, h * 0.56f)
                    lineTo(w * 0.4f, h * 0.95f)
                    lineTo(w * 0.8f, h * 0.42f)
                    lineTo(w * 0.52f, h * 0.42f)
                    close()
                }
                drawPath(p, color)
            }
            Glyph.List -> for (i in 0..2) {
                val y = h * (0.25f + i * 0.25f)
                drawCircle(color, sw * 0.8f, Offset(w * 0.14f, y))
                drawLine(color, Offset(w * 0.32f, y), Offset(w * 0.88f, y), sw, StrokeCap.Round)
            }
            Glyph.Wallpaper -> {
                drawRoundRect(color, Offset(w * 0.1f, h * 0.15f), Size(w * 0.8f, h * 0.7f), CornerRadius(w * 0.12f), style = stroke)
                val m = Path().apply {
                    moveTo(w * 0.18f, h * 0.76f)
                    lineTo(w * 0.42f, h * 0.48f)
                    lineTo(w * 0.58f, h * 0.64f)
                    lineTo(w * 0.68f, h * 0.54f)
                    lineTo(w * 0.84f, h * 0.76f)
                }
                drawPath(m, color, style = stroke)
                drawCircle(color, w * 0.07f, Offset(w * 0.68f, h * 0.34f))
            }
            Glyph.Home -> {
                val p = Path().apply {
                    moveTo(w * 0.12f, h * 0.48f)
                    lineTo(w * 0.5f, h * 0.14f)
                    lineTo(w * 0.88f, h * 0.48f)
                    moveTo(w * 0.24f, h * 0.4f)
                    lineTo(w * 0.24f, h * 0.86f)
                    lineTo(w * 0.76f, h * 0.86f)
                    lineTo(w * 0.76f, h * 0.4f)
                }
                drawPath(p, color, style = stroke)
            }
            Glyph.Play -> {
                val p = Path().apply {
                    moveTo(w * 0.26f, h * 0.14f)
                    lineTo(w * 0.86f, h * 0.5f)
                    lineTo(w * 0.26f, h * 0.86f)
                    close()
                }
                drawPath(p, color)
            }
            Glyph.Pause -> {
                drawRoundRect(color, Offset(w * 0.22f, h * 0.14f), Size(w * 0.2f, h * 0.72f), CornerRadius(w * 0.06f))
                drawRoundRect(color, Offset(w * 0.58f, h * 0.14f), Size(w * 0.2f, h * 0.72f), CornerRadius(w * 0.06f))
            }
            Glyph.Next, Glyph.Previous -> {
                val flip = glyph == Glyph.Previous
                fun x(v: Float) = if (flip) w - v else v
                for (start in floatArrayOf(0.1f, 0.46f)) {
                    val p = Path().apply {
                        moveTo(x(w * start), h * 0.2f)
                        lineTo(x(w * (start + 0.4f)), h * 0.5f)
                        lineTo(x(w * start), h * 0.8f)
                        close()
                    }
                    drawPath(p, color)
                }
            }
            Glyph.Flashlight -> {
                val head = Path().apply {
                    moveTo(w * 0.26f, h * 0.08f)
                    lineTo(w * 0.74f, h * 0.08f)
                    lineTo(w * 0.74f, h * 0.24f)
                    lineTo(w * 0.62f, h * 0.4f)
                    lineTo(w * 0.62f, h * 0.92f)
                    lineTo(w * 0.38f, h * 0.92f)
                    lineTo(w * 0.38f, h * 0.4f)
                    lineTo(w * 0.26f, h * 0.24f)
                    close()
                }
                drawPath(head, color, style = stroke)
                drawCircle(color, sw * 0.9f, Offset(w * 0.5f, h * 0.58f))
            }
            Glyph.Camera -> {
                drawRoundRect(color, Offset(w * 0.08f, h * 0.26f), Size(w * 0.84f, h * 0.6f), CornerRadius(w * 0.14f), style = stroke)
                drawLine(color, Offset(w * 0.36f, h * 0.16f), Offset(w * 0.64f, h * 0.16f), sw, StrokeCap.Round)
                drawCircle(color, w * 0.17f, Offset(w * 0.5f, h * 0.56f), style = stroke)
            }
            Glyph.LockClosed, Glyph.LockOpen -> {
                drawRoundRect(color, Offset(w * 0.18f, h * 0.44f), Size(w * 0.64f, h * 0.5f), CornerRadius(w * 0.12f))
                val shackle = Path().apply {
                    if (glyph == Glyph.LockClosed) {
                        moveTo(w * 0.32f, h * 0.46f)
                        lineTo(w * 0.32f, h * 0.3f)
                        cubicTo(w * 0.32f, h * 0.06f, w * 0.68f, h * 0.06f, w * 0.68f, h * 0.3f)
                        lineTo(w * 0.68f, h * 0.46f)
                    } else {
                        moveTo(w * 0.32f, h * 0.46f)
                        lineTo(w * 0.32f, h * 0.24f)
                        cubicTo(w * 0.32f, h * 0.0f, w * 0.68f, h * 0.0f, w * 0.68f, h * 0.2f)
                    }
                }
                drawPath(shackle, color, style = stroke)
            }
            Glyph.Alarm -> {
                val c = Offset(w * 0.5f, h * 0.54f)
                drawCircle(color, w * 0.34f, c, style = stroke)
                drawLine(color, c, Offset(c.x, c.y - h * 0.18f), sw, StrokeCap.Round)
                drawLine(color, c, Offset(c.x + w * 0.13f, c.y + h * 0.08f), sw, StrokeCap.Round)
                drawLine(color, Offset(w * 0.12f, h * 0.2f), Offset(w * 0.26f, h * 0.08f), sw, StrokeCap.Round)
                drawLine(color, Offset(w * 0.88f, h * 0.2f), Offset(w * 0.74f, h * 0.08f), sw, StrokeCap.Round)
            }
            Glyph.Music -> {
                drawLine(color, Offset(w * 0.4f, h * 0.74f), Offset(w * 0.4f, h * 0.14f), sw, StrokeCap.Round)
                drawLine(color, Offset(w * 0.4f, h * 0.14f), Offset(w * 0.82f, h * 0.06f), sw, StrokeCap.Round)
                drawLine(color, Offset(w * 0.82f, h * 0.06f), Offset(w * 0.82f, h * 0.64f), sw, StrokeCap.Round)
                drawCircle(color, w * 0.13f, Offset(w * 0.28f, h * 0.76f))
                drawCircle(color, w * 0.13f, Offset(w * 0.7f, h * 0.66f))
            }
            Glyph.Bell -> {
                val p = Path().apply {
                    moveTo(w * 0.18f, h * 0.74f)
                    lineTo(w * 0.26f, h * 0.62f)
                    lineTo(w * 0.26f, h * 0.42f)
                    cubicTo(w * 0.26f, h * 0.12f, w * 0.74f, h * 0.12f, w * 0.74f, h * 0.42f)
                    lineTo(w * 0.74f, h * 0.62f)
                    lineTo(w * 0.82f, h * 0.74f)
                    close()
                }
                drawPath(p, color, style = stroke)
                drawLine(color, Offset(w * 0.42f, h * 0.88f), Offset(w * 0.58f, h * 0.88f), sw, StrokeCap.Round)
            }
            Glyph.Widget -> {
                drawRoundRect(color, Offset(w * 0.08f, h * 0.08f), Size(w * 0.84f, h * 0.4f), CornerRadius(w * 0.12f), style = stroke)
                drawRoundRect(color, Offset(w * 0.08f, h * 0.56f), Size(w * 0.38f, h * 0.36f), CornerRadius(w * 0.12f), style = stroke)
                drawRoundRect(color, Offset(w * 0.54f, h * 0.56f), Size(w * 0.38f, h * 0.36f), CornerRadius(w * 0.12f), style = stroke)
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
                drawLine(color, Offset(w * 0.5f, h * 0.84f), Offset(w * 0.5f, h * 0.18f), w * 0.12f, StrokeCap.Round)
                drawLine(color, Offset(w * 0.22f, h * 0.44f), Offset(w * 0.5f, h * 0.16f), w * 0.12f, StrokeCap.Round)
                drawLine(color, Offset(w * 0.78f, h * 0.44f), Offset(w * 0.5f, h * 0.16f), w * 0.12f, StrokeCap.Round)
            }
            Glyph.Stop -> drawRoundRect(color, Offset(w * 0.24f, h * 0.24f), Size(w * 0.52f, h * 0.52f), CornerRadius(w * 0.1f))
            Glyph.Pencil -> {
                drawLine(color, Offset(w * 0.2f, h * 0.8f), Offset(w * 0.68f, h * 0.32f), w * 0.2f, StrokeCap.Butt)
                drawLine(color, Offset(w * 0.75f, h * 0.25f), Offset(w * 0.84f, h * 0.16f), w * 0.2f, StrokeCap.Butt)
            }
            Glyph.Hidden -> {
                val eye = Path().apply {
                    moveTo(w * 0.08f, h * 0.5f)
                    quadraticTo(w * 0.5f, h * 0.04f, w * 0.92f, h * 0.5f)
                    quadraticTo(w * 0.5f, h * 0.96f, w * 0.08f, h * 0.5f)
                }
                drawPath(eye, color, style = stroke)
                drawCircle(color, w * 0.11f, Offset(w / 2, h / 2))
                drawLine(color, Offset(w * 0.18f, h * 0.88f), Offset(w * 0.82f, h * 0.12f), sw, StrokeCap.Round)
            }
            Glyph.Key -> {
                drawCircle(color, w * 0.2f, Offset(w * 0.32f, h * 0.5f), style = stroke)
                drawLine(color, Offset(w * 0.52f, h * 0.5f), Offset(w * 0.9f, h * 0.5f), w * 0.1f, StrokeCap.Round)
                drawLine(color, Offset(w * 0.78f, h * 0.5f), Offset(w * 0.78f, h * 0.68f), w * 0.1f, StrokeCap.Round)
            }
        }
    }
}
