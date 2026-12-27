package com.liquidglass.launcher.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.util.Log
import android.util.TypedValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import com.liquidglass.code.CodeSheet
import com.liquidglass.code.CodeTheme
import com.liquidglass.launcher.ui.glass.GlassBackdrop
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Code mode's backdrop: a page of the launcher's own source, coloured like an editor. It is an
 * ordinary bitmap, so every glass surface refracts it the way it refracts a photo wallpaper.
 */
object CodeWallpaper {

    private const val TAG = "CodeWallpaper"
    private const val TEXT_ALPHA = 120
    private const val GUTTER_CHARS = 4

    /** Dark enough for white labels everywhere. */
    private val palette = WallpaperPalette(
        luminance = 0.012f,
        topLuminance = 0.012f,
        bottomLuminance = 0.012f,
        dominant = Color(CodeTheme.PAGE_TOP),
        secondary = Color(CodeTheme.ACCENT),
    )

    /** Without an image (out of memory) the mode still works on a plain page. */
    fun create(context: Context): WallpaperState {
        val metrics = context.resources.displayMetrics
        val width = max(1, (min(metrics.widthPixels, metrics.heightPixels) * GlassBackdrop.PARALLAX_WIDTH).roundToInt())
        val height = max(1, max(metrics.widthPixels, metrics.heightPixels))
        val images = try {
            val page = paint(width, height, TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 12.5f, metrics))
            val blurred = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                BoxBlur.blur(page.scale(max(1, width / 6), max(1, height / 6)), 8)
            } else {
                null
            }
            WallpaperImages(page.also { it.prepareToDraw() }.asImageBitmap(), blurred?.asImageBitmap(), generation = 0)
        } catch (e: OutOfMemoryError) {
            Log.w(TAG, "Not enough memory for the code backdrop")
            WallpaperImages.None
        }
        return WallpaperState(palette = palette, images = images)
    }

    private fun paint(width: Int, height: Int, textSize: Float): Bitmap {
        val bitmap = createBitmap(width, height)
        val canvas = Canvas(bitmap)
        val page = Paint().apply {
            shader = LinearGradient(0f, 0f, 0f, height.toFloat(), CodeTheme.PAGE_TOP, CodeTheme.PAGE_BOTTOM, Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), page)
        val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.MONOSPACE
            this.textSize = textSize
        }
        val step = textSize * 1.62f
        val char = pen.measureText("0")
        val left = char * (GUTTER_CHARS + 1.5f)
        val lines = CodeSheet.lines
        val fadeFrom = textSize * 5f
        val fadeOver = textSize * 9f
        var y = step
        var index = 0
        while (y < height + step) {
            // The first lines sit behind the title and the clock, so the page fades in below them.
            val ink = (TEXT_ALPHA * ((y - fadeFrom) / fadeOver).coerceIn(0f, 1f)).roundToInt()
            val number = (index + 1).toString()
            pen.color = CodeTheme.LINE_NUMBER
            pen.alpha = ink
            canvas.drawText(number, char * (GUTTER_CHARS - number.length), y, pen)
            var x = left
            for (token in lines[index % lines.size]) {
                pen.color = CodeTheme.ink(token.ink)
                pen.alpha = ink
                canvas.drawText(token.text, x, y, pen)
                x += pen.measureText(token.text)
            }
            index++
            y += step
        }
        return bitmap
    }
}
