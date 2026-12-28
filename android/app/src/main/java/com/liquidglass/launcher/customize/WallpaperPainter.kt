package com.liquidglass.launcher.customize

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.Build
import android.util.Log
import java.io.IOException

/**
 * Paints a plain colour, a top-to-bottom gradient or a [GlassWallpaper] as the system wallpaper. Runs on the
 * caller's (background) thread; returns false when Android refuses, never throws.
 */
class WallpaperPainter(context: Context) {
    private val appContext = context.applicationContext

    fun paint(top: Int, bottom: Int): Boolean = paint { canvas, width, height ->
        val paint = Paint(Paint.DITHER_FLAG).apply {
            shader = LinearGradient(0f, 0f, 0f, height.toFloat(), OPAQUE or top, OPAQUE or bottom, Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
    }

    fun paint(wallpaper: GlassWallpaper): Boolean = paint(wallpaper::draw)

    private fun paint(draw: (Canvas, Int, Int) -> Unit): Boolean {
        val manager = try {
            WallpaperManager.getInstance(appContext)
        } catch (e: RuntimeException) {
            null
        } ?: return false
        if (!manager.isWallpaperSupported) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && !manager.isSetWallpaperAllowed) return false

        val metrics = appContext.resources.displayMetrics
        // A gradient needs no detail: a quarter-size bitmap is scaled up smoothly and saves memory.
        val width = (metrics.widthPixels / 4).coerceIn(MIN_SIDE, MAX_SIDE)
        val height = (metrics.heightPixels / 4).coerceIn(MIN_SIDE, MAX_SIDE)
        val bitmap = try {
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        } catch (e: OutOfMemoryError) {
            return false
        }
        return try {
            draw(Canvas(bitmap), width, height)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                manager.setBitmap(bitmap, null, true, WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK)
            } else {
                manager.setBitmap(bitmap)
            }
            true
        } catch (e: IOException) {
            Log.w(TAG, "Wallpaper not set", e)
            false
        } catch (e: RuntimeException) {
            // SecurityException on devices that block it, IllegalStateException on some ROMs.
            Log.w(TAG, "Wallpaper not set", e)
            false
        } finally {
            bitmap.recycle()
        }
    }

    private companion object {
        const val TAG = "WallpaperPainter"
        const val OPAQUE = 0xFF000000.toInt()
        const val MIN_SIDE = 64
        const val MAX_SIDE = 1024
    }
}
