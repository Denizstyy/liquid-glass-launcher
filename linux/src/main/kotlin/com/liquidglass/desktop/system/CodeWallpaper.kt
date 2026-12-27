package com.liquidglass.desktop.system

import com.liquidglass.code.CodeSheet
import com.liquidglass.code.CodeTheme
import org.jetbrains.skia.Color4f
import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.Font
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.FontStyle
import org.jetbrains.skia.Gradient
import org.jetbrains.skia.Image
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Shader
import org.jetbrains.skia.Surface
import org.jetbrains.skia.Typeface
import java.awt.GraphicsEnvironment
import java.awt.HeadlessException
import kotlin.math.ceil

/**
 * Code mode's wallpaper: the launcher's own source, coloured like an editor and, on a wide screen,
 * split into panes. It is an ordinary image, so glass panels refract it like any other wallpaper.
 */
object CodeWallpaper {

    private const val TEXT_ALPHA = 120
    private const val GUTTER_CHARS = 4
    private const val PANE_WIDTH = 760f
    private const val MAX_WIDTH = 5120

    /** Painted for the main screen, pixel for pixel, so the text stays crisp. */
    fun create(blurRadius: Int): WallpaperImages {
        val (width, height, scale) = screen()
        return WallpaperProcessor.fromImage(paint(width, height, scale), blurRadius, SOURCE, MAX_WIDTH)
    }

    private fun screen(): Triple<Int, Int, Float> {
        val fallback = Triple(1920, 1080, 1f)
        return try {
            val config = GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice.defaultConfiguration
            val scale = config.defaultTransform.scaleX
            val width = (config.bounds.width * scale).toInt()
            val height = (config.bounds.height * scale).toInt()
            if (width < 320 || height < 240 || width > MAX_WIDTH || height > MAX_WIDTH) fallback else Triple(width, height, scale.toFloat())
        } catch (e: HeadlessException) {
            fallback
        }
    }

    internal fun paint(width: Int, height: Int, scale: Float): Image {
        val surface = Surface.makeRasterN32Premul(width, height)
        val canvas = surface.canvas
        val page = Paint().apply {
            val colors = arrayOf(Color4f(CodeTheme.PAGE_TOP), Color4f(CodeTheme.PAGE_BOTTOM))
            shader = Shader.makeLinearGradient(0f, 0f, 0f, height.toFloat(), Gradient(Gradient.Colors(colors, tileMode = FilterTileMode.CLAMP)))
            isDither = true
        }
        canvas.drawRect(Rect.makeWH(width.toFloat(), height.toFloat()), page)
        // Without any font the page stays plain; the mode itself does not need the text.
        val typeface = monospace() ?: return surface.makeImageSnapshot()
        val font = Font(typeface, 13.5f * scale)
        val pen = Paint().apply { isAntiAlias = true }
        val step = font.size * 1.62f
        val char = font.measureTextWidth("0")
        val lines = CodeSheet.lines
        val rows = ceil(height / step).toInt()
        val panes = (width / (PANE_WIDTH * scale)).toInt().coerceIn(1, 4)
        val paneWidth = width.toFloat() / panes
        // The first lines sit behind the search field and the title, so the page fades in below them.
        val fadeFrom = 160f * scale
        val fadeOver = 130f * scale
        for (pane in 0 until panes) {
            val left = pane * paneWidth
            canvas.save()
            canvas.clipRect(Rect.makeXYWH(left, 0f, paneWidth - char, height.toFloat()))
            for (row in 0..rows) {
                val y = (row + 1) * step
                val alpha = (TEXT_ALPHA * ((y - fadeFrom) / fadeOver).coerceIn(0f, 1f)).toInt()
                if (alpha == 0) continue
                val index = pane * rows + row
                val number = (index + 1).toString()
                pen.color = CodeTheme.LINE_NUMBER
                pen.alpha = alpha
                canvas.drawString(number, left + char * (GUTTER_CHARS - number.length), y, font, pen)
                var x = left + char * (GUTTER_CHARS + 1.5f)
                for (token in lines[index % lines.size]) {
                    pen.color = CodeTheme.ink(token.ink)
                    pen.alpha = alpha
                    canvas.drawString(token.text, x, y, font, pen)
                    x += font.measureTextWidth(token.text)
                }
            }
            canvas.restore()
        }
        return surface.makeImageSnapshot()
    }

    /** The desktop's own monospace font, else one that nearly every distribution has. */
    private fun monospace(): Typeface? = listOf("monospace", "DejaVu Sans Mono", "Liberation Mono", "Noto Sans Mono", "Ubuntu Mono", "JetBrains Mono")
        .firstNotNullOfOrNull { FontMgr.default.matchFamilyStyle(it, FontStyle.NORMAL) }

    private const val SOURCE = "code-mode"
}
