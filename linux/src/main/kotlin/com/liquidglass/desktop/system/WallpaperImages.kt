package com.liquidglass.desktop.system

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageFilter
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.Surface
import java.io.File

/** The wallpaper as drawn behind the launcher and as the source for glass panels. */
@Immutable
class WallpaperImages(val sharp: ImageBitmap, val blurred: ImageBitmap, val source: String)

object WallpaperProcessor {

    /** Decodes, downsizes and pre-blurs [file]. Null when the file cannot be decoded. */
    fun process(file: File, blurRadius: Int): WallpaperImages? {
        if (!file.isFile || file.length() > 64L * 1024 * 1024) return null
        val image = try {
            Image.makeFromEncoded(file.readBytes())
        } catch (e: IllegalArgumentException) {
            return null
        } catch (e: java.io.IOException) {
            return null
        } catch (e: OutOfMemoryError) {
            return null
        }
        return fromImage(image, blurRadius, file.absolutePath)
    }

    fun fromImage(image: Image, blurRadius: Int, source: String, maxWidth: Int = 2560): WallpaperImages {
        val sharp = resize(image, maxWidth)
        // Blur a quarter-size copy: four times cheaper and indistinguishable once stretched.
        val small = resize(image, 640)
        val sigma = (blurRadius / 4f).coerceAtLeast(0.5f)
        val surface = Surface.makeRasterN32Premul(small.width, small.height)
        val paint = Paint().apply { imageFilter = ImageFilter.makeBlur(sigma, sigma, FilterTileMode.CLAMP) }
        surface.canvas.drawImage(small, 0f, 0f, paint)
        return WallpaperImages(sharp.toComposeImageBitmap(), surface.makeImageSnapshot().toComposeImageBitmap(), source)
    }

    private fun resize(image: Image, maxWidth: Int): Image {
        if (image.width <= maxWidth) return image
        val scale = maxWidth.toFloat() / image.width
        val w = maxWidth
        val h = (image.height * scale).toInt().coerceAtLeast(1)
        val surface = Surface.makeRasterN32Premul(w, h)
        surface.canvas.drawImageRect(
            image,
            Rect.makeWH(image.width.toFloat(), image.height.toFloat()),
            Rect.makeWH(w.toFloat(), h.toFloat()),
            SamplingMode.LINEAR,
            null,
            true,
        )
        return surface.makeImageSnapshot()
    }
}
