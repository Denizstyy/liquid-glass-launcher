package com.liquidglass.launcher.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.util.LruCache
import androidx.core.graphics.createBitmap
import com.liquidglass.launcher.data.apps.rotation
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

/** The pictures of photo widgets, kept in [dir] no larger than a screen shows them. */
class Photos(private val dir: File) {
    /** So that a page turned back to has them at once. */
    private val recent = LruCache<String, Bitmap>(4)

    fun ready(id: String): Bitmap? = recent.get(id)

    /** Null when there is none, such as after a backup from another phone. */
    fun load(id: String): Bitmap? {
        // It becomes a file name; a backup may come from anyone.
        if (!ID.matches(id)) return null
        recent.get(id)?.let { return it }
        return try {
            file(id).readBytes().let { BitmapFactory.decodeByteArray(it, 0, it.size) }?.also { recent.put(id, it) }
        } catch (e: IOException) {
            null
        } catch (e: OutOfMemoryError) {
            null
        }
    }

    /** Keeps [bytes] and gives its name. @throws IOException when it is not a picture, or cannot be written. */
    fun save(bytes: ByteArray, used: Set<String>): String {
        val photo = fitted(bytes) ?: throw IOException("not a picture")
        val id = UUID.randomUUID().toString()
        dir.mkdirs()
        file(id).outputStream().use { if (!photo.compress(Bitmap.CompressFormat.JPEG, 88, it)) throw IOException("not written") }
        // An earlier home screen may still name an unused one, so the newest of those stay.
        dir.listFiles().orEmpty().filter { it.name.removeSuffix(".jpg") !in used + id }.sortedByDescending { it.lastModified() }.drop(SPARE).forEach { it.delete() }
        return id
    }

    private fun file(id: String) = File(dir, "$id.jpg")

    /** The whole picture, the right way up. */
    private fun fitted(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (minOf(bounds.outWidth, bounds.outHeight) <= 0) return null
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= SIZE) sample *= 2
        val picture = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val scale = minOf(1f, SIZE / max(picture.width, picture.height).toFloat())
        val angle = rotation(bytes)
        val lies = angle == 90f || angle == 270f
        val width = ((if (lies) picture.height else picture.width) * scale).roundToInt().coerceAtLeast(1)
        val height = ((if (lies) picture.width else picture.height) * scale).roundToInt().coerceAtLeast(1)
        val turn = Matrix().apply {
            postTranslate(-picture.width / 2f, -picture.height / 2f)
            postScale(scale, scale)
            postRotate(angle)
            postTranslate(width / 2f, height / 2f)
        }
        return createBitmap(width, height).also { Canvas(it).drawBitmap(picture, turn, Paint(Paint.FILTER_BITMAP_FLAG)) }
    }

    private companion object {
        const val SIZE = 1280
        const val SPARE = 20
        val ID = Regex("[0-9a-f-]{1,40}")
    }
}
