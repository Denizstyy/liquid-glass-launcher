package com.liquidglass.launcher.data.apps

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import androidx.core.graphics.createBitmap
import com.liquidglass.launcher.model.IconShape
import com.liquidglass.launcher.ui.glass.iconPath
import kotlin.math.abs

/** Finds the solid plate an icon pack drew its icon on, if a shape can be cut out of it without holes. */
internal object PackPlate {
    private const val SOLID = 200
    private const val MIN_SIDE = 0.7f
    private const val MAX_SKEW = 0.06f
    private const val MIN_FILL = 0.99f

    /** The square of [icon] to cut [shape] from, or null when the icon does not fill it. */
    fun find(icon: Bitmap, shape: IconShape): Rect? {
        val size = icon.width
        val pixels = IntArray(size * size)
        icon.getPixels(pixels, 0, size, 0, 0, size, size)
        fun solid(x: Int, y: Int) = pixels[y * size + x] ushr 24 >= SOLID

        var left = size
        var top = size
        var right = -1
        var bottom = -1
        for (y in 0 until size) for (x in 0 until size) {
            if (!solid(x, y)) continue
            if (x < left) left = x
            if (x > right) right = x
            if (y < top) top = y
            if (y > bottom) bottom = y
        }
        val width = right - left + 1
        val height = bottom - top + 1
        val side = minOf(width, height)
        if (side < size * MIN_SIDE || abs(width - height) > size * MAX_SKEW) return null
        val x0 = left + (width - side) / 2
        val y0 = top + (height - side) / 2

        val mask = createBitmap(side, side)
        Canvas(mask).drawPath(shape.iconPath(side.toFloat()), Paint(Paint.ANTI_ALIAS_FLAG))
        val inside = IntArray(side * side)
        mask.getPixels(inside, 0, side, 0, 0, side, side)
        mask.recycle()
        var wanted = 0
        var filled = 0
        for (y in 0 until side) for (x in 0 until side) {
            if (inside[y * side + x] ushr 24 < SOLID) continue
            wanted++
            if (solid(x0 + x, y0 + y)) filled++
        }
        return Rect(x0, y0, x0 + side, y0 + side).takeIf { filled >= wanted * MIN_FILL }
    }
}
