package com.liquidglass.launcher.data.apps

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.core.graphics.createBitmap
import androidx.core.graphics.get
import com.liquidglass.launcher.model.IconLook
import com.liquidglass.launcher.model.IconShape
import com.liquidglass.launcher.ui.glass.iconPath
import kotlin.math.max
import kotlin.math.sqrt

/** What the icons are painted with: [tint] is the wallpaper's colour, [onLight] whether it is a bright one. */
data class IconPaint(val look: IconLook = IconLook.COLOR, val tint: Int = Color.WHITE, val onLight: Boolean = false) {
    /** Only what shows in [look], so that a new wallpaper does not repaint icons for nothing. */
    val key: String
        get() = when (look) {
            IconLook.COLOR, IconLook.DARK -> look.name
            IconLook.CLEAR -> "${look.name}$onLight"
            IconLook.TINTED -> "${look.name}$tint"
        }
}

/**
 * Icons on a dark, clear or tinted plate instead of their own. The sign on an icon is taken from the
 * layers of an adaptive icon; from a flat one, it is whatever differs from the colour of its plate.
 */
object IconLooks {

    /**
     * [flat] is the icon as it normally looks, cut to [shape]; [source] the app's own drawable, null for
     * an icon from a pack.
     */
    fun paint(flat: Bitmap, source: Drawable?, shape: IconShape, paint: IconPaint): Bitmap {
        if (paint.look == IconLook.COLOR) return flat
        val size = flat.width
        val dark = paint.look == IconLook.DARK
        val layers = source as? AdaptiveIconDrawable
        val front = layers?.foreground?.let { layer(it, size) }?.takeIf(::isSign)
        val sign = when {
            dark -> (front?.let { inColour(it, layers) } ?: outOf(flat, keepColour = true))?.let { sign -> each(sign) { c, _ -> lifted(c) } }
            else -> monochrome(layers, size) ?: front?.let(::inWhite) ?: outOf(flat, keepColour = false)
        }
        if (sign == null) return dimmed(flat, paint)
        val out = createBitmap(size, size)
        val canvas = Canvas(out)
        plate(canvas, size.toFloat(), shape, paint)
        val brush = Paint(Paint.FILTER_BITMAP_FLAG)
        if (paint.look == IconLook.TINTED) brush.colorFilter = android.graphics.PorterDuffColorFilter(light(paint.tint), android.graphics.PorterDuff.Mode.SRC_IN)
        canvas.drawBitmap(sign, 0f, 0f, brush)
        return out
    }

    private fun plate(canvas: Canvas, size: Float, shape: IconShape, paint: IconPaint) {
        val path = shape.iconPath(size)
        val (top, bottom) = when {
            paint.look != IconLook.CLEAR -> 0xFF303036.toInt() to 0xFF141417.toInt()
            // White signs need something darker behind them on a bright wallpaper.
            paint.onLight -> 0x59000000 to 0x73000000
            else -> 0x57FFFFFF to 0x29FFFFFF
        }
        canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = LinearGradient(0f, 0f, 0f, size, top, bottom, Shader.TileMode.CLAMP) })
        canvas.save()
        canvas.clipPath(path)
        // Half of it falls outside: the light on the rim of the glass.
        val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = size * 0.035f
            shader = LinearGradient(0f, 0f, size, size, 0x99FFFFFF.toInt(), 0x1AFFFFFF, Shader.TileMode.CLAMP)
        }
        canvas.drawPath(path, rim)
        canvas.restore()
    }

    /** One layer of an adaptive icon: 108dp of which the middle 72dp show. */
    private fun layer(drawable: Drawable, size: Int): Bitmap {
        val inset = size / 4
        val out = createBitmap(size, size)
        drawable.setBounds(-inset, -inset, size + inset, size + inset)
        drawable.draw(Canvas(out))
        return out
    }

    private fun monochrome(icon: AdaptiveIconDrawable?, size: Int): Bitmap? {
        if (icon == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        val drawable = icon.monochrome ?: return null
        // Only its outline counts, whatever colour the app gave it.
        return layer(drawable, size).takeIf(::isSign)?.let { each(it) { c, _ -> Color.argb(Color.alpha(c), 255, 255, 255) } }
    }

    /** Something with room around it; a layer that fills the icon is a picture, not a sign. */
    private fun isSign(layer: Bitmap): Boolean {
        val pixels = pixels(layer)
        val covered = pixels.count { Color.alpha(it) > 128 } / pixels.size.toFloat()
        return covered in 0.02f..0.62f
    }

    /** White, with what is darker in the sign standing back. */
    private fun inWhite(sign: Bitmap): Bitmap {
        val inside = pixels(sign).filter { Color.alpha(it) > 128 }.map(::luminance)
        val low = inside.min()
        val range = inside.max() - low
        return each(sign) { c, _ ->
            val strength = if (range < 0.15f) 1f else 0.45f + 0.55f * ((luminance(c) - low) / range).coerceIn(0f, 1f)
            Color.argb((Color.alpha(c) * strength).toInt(), 255, 255, 255)
        }
    }

    /** The sign in its own colours; a grey or white one takes the colour of the plate it used to stand on. */
    private fun inColour(sign: Bitmap, icon: AdaptiveIconDrawable): Bitmap? {
        val inside = pixels(sign).filter { Color.alpha(it) > 128 }
        val hsv = FloatArray(3)
        val colourful = inside.count { Color.colorToHSV(it, hsv); hsv[1] > 0.25f && hsv[2] > 0.25f } / inside.size.toFloat()
        if (colourful > 0.25f) return sign
        val behind = icon.background?.let { average(pixels(layer(it, 24))) } ?: Color.WHITE
        val shade = light(behind)
        return each(inWhite(sign)) { c, _ -> Color.argb(Color.alpha(c), Color.red(shade), Color.green(shade), Color.blue(shade)) }
    }

    /** The sign on a flat icon; null when it is a picture without a plate of one colour. */
    private fun outOf(flat: Bitmap, keepColour: Boolean): Bitmap? {
        val size = flat.width
        val near = (size * 0.09f).toInt()
        val rim = listOf(size / 2 to near, near to size / 2, size - 1 - near to size / 2, size / 2 to size - 1 - near)
            .map { (x, y) -> flat[x, y] }
        if (rim.any { Color.alpha(it) <= 200 }) {
            // Not filled to the edges: an icon with a free outline is all sign.
            val small = createBitmap(size, size)
            val pad = size * 0.14f
            Canvas(small).drawBitmap(flat, null, android.graphics.RectF(pad, pad, size - pad, size - pad), Paint(Paint.FILTER_BITMAP_FLAG))
            if (pixels(small).none { Color.alpha(it) > 128 }) return null
            return if (keepColour) small else inWhite(small)
        }
        val (top, left, right, bottom) = rim
        // A plate may run from one colour to another, but evenly.
        if (distance(mix(top, bottom), mix(left, right)) > 0.1f) return null
        val middle = mix(mix(top, bottom), mix(left, right))
        val span = (size - 1 - 2 * near).toFloat()
        val pixels = pixels(flat)
        val apart = FloatArray(pixels.size)
        var far = 0f
        for (i in pixels.indices) {
            if (Color.alpha(pixels[i]) == 0) continue
            val across = (i % size - size / 2) / span
            val down = (i / size - size / 2) / span
            fun channel(of: (Int) -> Int) = of(middle) + (of(right) - of(left)) * across + (of(bottom) - of(top)) * down
            apart[i] = distance(pixels[i], channel(Color::red), channel(Color::green), channel(Color::blue))
            if (Color.alpha(pixels[i]) > 200) far = max(far, apart[i])
        }
        if (far < 0.12f) return null
        return each(flat) { c, i ->
            val strength = ((apart[i] / far - 0.12f) / 0.45f).coerceIn(0f, 1f)
            val alpha = (Color.alpha(c) * strength).toInt()
            if (keepColour) Color.argb(alpha, Color.red(c), Color.green(c), Color.blue(c)) else Color.argb(alpha, 255, 255, 255)
        }
    }

    /** For pictures: the same, but quieter, and without colours where the look has none. */
    private fun dimmed(flat: Bitmap, paint: IconPaint): Bitmap {
        val shade = if (paint.look == IconLook.TINTED) light(paint.tint) else Color.WHITE
        return each(flat) { c, _ ->
            if (paint.look == IconLook.DARK) {
                Color.argb(Color.alpha(c), Color.red(c) * 3 / 4, Color.green(c) * 3 / 4, Color.blue(c) * 3 / 4)
            } else {
                val grey = luminance(c) * 0.85f
                Color.argb(Color.alpha(c), (Color.red(shade) * grey).toInt(), (Color.green(shade) * grey).toInt(), (Color.blue(shade) * grey).toInt())
            }
        }
    }

    /** A colour too dark for a dark plate, brought up. */
    private fun lifted(c: Int): Int {
        val most = max(Color.red(c), max(Color.green(c), Color.blue(c)))
        if (most >= LEAST) return c
        if (most < 40) return Color.argb(Color.alpha(c), LEAST, LEAST, LEAST)
        return Color.argb(Color.alpha(c), Color.red(c) * LEAST / most, Color.green(c) * LEAST / most, Color.blue(c) * LEAST / most)
    }

    private const val LEAST = 190

    private fun mix(a: Int, b: Int): Int =
        Color.rgb((Color.red(a) + Color.red(b)) / 2, (Color.green(a) + Color.green(b)) / 2, (Color.blue(a) + Color.blue(b)) / 2)

    /** Bright enough to be read on a dark plate. */
    internal fun light(colour: Int): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(colour, hsv)
        hsv[1] = hsv[1].coerceAtMost(0.62f)
        hsv[2] = max(hsv[2], 0.94f)
        return Color.HSVToColor(hsv)
    }

    private fun pixels(b: Bitmap): IntArray = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }

    private inline fun each(b: Bitmap, change: (Int, Int) -> Int): Bitmap {
        val p = pixels(b)
        for (i in p.indices) if (Color.alpha(p[i]) != 0) p[i] = change(p[i], i)
        return createBitmap(b.width, b.height).also { it.setPixels(p, 0, b.width, 0, 0, b.width, b.height) }
    }

    private fun average(colours: IntArray): Int {
        val seen = colours.filter { Color.alpha(it) > 128 }
        if (seen.isEmpty()) return Color.WHITE
        return Color.rgb(seen.sumOf { Color.red(it) } / seen.size, seen.sumOf { Color.green(it) } / seen.size, seen.sumOf { Color.blue(it) } / seen.size)
    }

    private fun luminance(c: Int): Float = (0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)) / 255f

    /** 0 for the same colour, 1 from black to white. */
    private fun distance(a: Int, b: Int): Float = distance(a, Color.red(b).toFloat(), Color.green(b).toFloat(), Color.blue(b).toFloat())

    private fun distance(a: Int, red: Float, green: Float, blue: Float): Float {
        val r = (Color.red(a) - red) / 255f
        val g = (Color.green(a) - green) / 255f
        val b = (Color.blue(a) - blue) / 255f
        return sqrt((r * r + g * g + b * b) / 3f)
    }
}
