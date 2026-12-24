package com.liquidglass.desktop.state

import java.awt.GradientPaint
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import java.io.IOException
import javax.imageio.ImageIO

/**
 * Writes a top-to-bottom gradient PNG into [dir] for the assistant's wallpaper colours. A new file
 * name each time, so the launcher's image cache sees the change; older ones are removed.
 */
class WallpaperPainter(private val dir: File, private val width: Int = 1920, private val height: Int = 1080) {

    fun paint(top: Int, bottom: Int): String? {
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        val g = image.createGraphics()
        return try {
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
            g.setRenderingHint(RenderingHints.KEY_DITHERING, RenderingHints.VALUE_DITHER_ENABLE)
            g.paint = GradientPaint(0f, 0f, java.awt.Color(top), 0f, height.toFloat(), java.awt.Color(bottom))
            g.fillRect(0, 0, width, height)
            if (!dir.isDirectory && !dir.mkdirs()) return null
            val file = File(dir, "tini-wallpaper-${System.currentTimeMillis()}.png")
            if (!ImageIO.write(image, "png", file)) return null
            dir.listFiles { f -> f.name.startsWith("tini-wallpaper-") && f.name.endsWith(".png") && f != file }?.forEach { it.delete() }
            file.absolutePath
        } catch (e: IOException) {
            null
        } catch (e: SecurityException) {
            null
        } finally {
            g.dispose()
        }
    }
}
