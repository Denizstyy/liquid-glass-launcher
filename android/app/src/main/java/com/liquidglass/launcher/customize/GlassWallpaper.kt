package com.liquidglass.launcher.customize

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader

/** Wallpapers that come with the launcher: a gradient with three soft lights on it, so that the glass has something to bend. */
enum class GlassWallpaper(val displayName: String, private val top: Int, private val bottom: Int, private vararg val lights: Int) {
    DUSK("Gün batımı", 0xFF2B1457.toInt(), 0xFFFF7A3D.toInt(), 0xFFFF4F7B.toInt(), 0xFFFFB35C.toInt(), 0xFF6A35C9.toInt()),
    OCEAN("Okyanus", 0xFF3FB8E0.toInt(), 0xFF082A52.toInt(), 0xFF7BE3E8.toInt(), 0xFF1766B8.toInt(), 0xFF14A2A8.toInt()),
    AURORA("Kuzey ışıkları", 0xFF07142E.toInt(), 0xFF0E3B45.toInt(), 0xFF2FD19A.toInt(), 0xFF5B6CF0.toInt(), 0xFF9BF0B8.toInt()),
    FOREST("Orman", 0xFF5DB075.toInt(), 0xFF0F2F24.toInt(), 0xFFBFE38A.toInt(), 0xFF1F7A56.toInt(), 0xFF2C9A7A.toInt()),
    SAKURA("Kiraz çiçeği", 0xFFFFD3E2.toInt(), 0xFFF28CB1.toInt(), 0xFFFFF1F5.toInt(), 0xFFE86A9A.toInt(), 0xFFFFC2A8.toInt()),
    NIGHT("Gece", 0xFF050A1F.toInt(), 0xFF1F2A5A.toInt(), 0xFF3A4FA8.toInt(), 0xFF7A4BC2.toInt(), 0xFF14275E.toInt()),
    LAVENDER("Lavanta", 0xFF8E79D6.toInt(), 0xFFE7DCFF.toInt(), 0xFFFFC4E6.toInt(), 0xFF6F8BF0.toInt(), 0xFFF5EEFF.toInt()),
    DAWN("Şafak", 0xFF4E6FD0.toInt(), 0xFFFFC38A.toInt(), 0xFFFF9E9E.toInt(), 0xFFFFE3B3.toInt(), 0xFF8AA6F2.toInt()),
    EMBER("Kor", 0xFF1A0B0E.toInt(), 0xFF7A1B1B.toInt(), 0xFFFF6B2C.toInt(), 0xFFC2213A.toInt(), 0xFFFFA940.toInt()),
    MINT("Nane", 0xFFD7FBEA.toInt(), 0xFF7FD6C2.toInt(), 0xFFFFFFFF.toInt(), 0xFF5BC0DE.toInt(), 0xFFB5F0A8.toInt()),
    NEON("Neon", 0xFF14062E.toInt(), 0xFF2B1BFF.toInt(), 0xFFFF2E93.toInt(), 0xFF18E0FF.toInt(), 0xFF9A2BFF.toInt()),
    GRAPHITE("Grafit", 0xFF2B2F38.toInt(), 0xFF0C0E12.toInt(), 0xFF5A6374.toInt(), 0xFF3B4252.toInt(), 0xFF747E90.toInt()),
    ;

    fun draw(canvas: Canvas, width: Int, height: Int) {
        val w = width.toFloat()
        val h = height.toFloat()
        val paint = Paint(Paint.DITHER_FLAG)
        paint.shader = LinearGradient(0f, 0f, w * 0.3f, h, top, bottom, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, paint)
        PLACES.zip(lights.asList()).forEach { (place, light) ->
            val (x, y, size) = place
            paint.shader = RadialGradient(w * x, h * y, h * size, light and 0x00FFFFFF or (0xB8 shl 24), light and 0x00FFFFFF, Shader.TileMode.CLAMP)
            canvas.drawRect(0f, 0f, w, h, paint)
        }
    }

    private companion object {
        /** Middle and radius, as parts of the width and the height. */
        val PLACES = listOf(Triple(0.85f, 0.24f, 0.30f), Triple(0.10f, 0.52f, 0.34f), Triple(0.80f, 0.84f, 0.28f))
    }
}
