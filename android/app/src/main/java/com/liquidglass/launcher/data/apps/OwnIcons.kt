package com.liquidglass.launcher.data.apps

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.media.ExifInterface
import androidx.core.graphics.createBitmap
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlin.math.max

/** The icon the user picked for one app; [text] is how the settings keep it. */
sealed interface OwnIcon {
    val text: String

    /** A drawing of an installed icon pack. */
    data class FromPack(val pack: String, val name: String) : OwnIcon {
        override val text get() = "$PACK$pack/$name"
    }

    /** One of [OwnPictures]. */
    data class Picture(val id: String) : OwnIcon {
        override val text get() = "$PICTURE$id"
    }

    companion object {
        private const val PACK = "pack:"
        private const val PICTURE = "picture:"

        fun of(text: String): OwnIcon? = when {
            text.startsWith(PACK) -> text.removePrefix(PACK).split('/').takeIf { it.size == 2 && it.none(String::isBlank) }?.let { (pack, name) -> FromPack(pack, name) }
            // It becomes a file name; a backup may come from anyone.
            text.startsWith(PICTURE) -> text.removePrefix(PICTURE).takeIf { it.matches(Regex("[0-9a-f-]{1,40}")) }?.let(::Picture)
            else -> null
        }
    }
}

/** Pictures used as icons, kept in [dir] as small squares. */
class OwnPictures(private val dir: File) {

    /** Null when it is gone. */
    fun load(id: String): Bitmap? = try {
        file(id).readBytes().let { BitmapFactory.decodeByteArray(it, 0, it.size) }
    } catch (e: IOException) {
        null
    }

    /** Keeps the middle square of a picture. @throws IOException when it is not one, or cannot be written. */
    fun save(bytes: ByteArray, used: Set<String>): OwnIcon.Picture {
        val icon = square(bytes) ?: throw IOException("not a picture")
        val id = UUID.randomUUID().toString()
        dir.mkdirs()
        file(id).outputStream().use { if (!icon.compress(Bitmap.CompressFormat.PNG, 100, it)) throw IOException("not written") }
        // An earlier home screen may still name an unused one, so the newest of those stay.
        dir.listFiles().orEmpty().filter { it.name.removeSuffix(".png") !in used + id }.sortedByDescending { it.lastModified() }.drop(SPARE).forEach { it.delete() }
        return OwnIcon.Picture(id)
    }

    private fun file(id: String) = File(dir, "$id.png")

    private fun square(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val least = minOf(bounds.outWidth, bounds.outHeight)
        if (least <= 0) return null
        var sample = 1
        while (least / (sample * 2) >= SIZE) sample *= 2
        val picture = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val turn = Matrix().apply {
            postTranslate(-picture.width / 2f, -picture.height / 2f)
            val scale = max(SIZE / picture.width.toFloat(), SIZE / picture.height.toFloat())
            postScale(scale, scale)
            postRotate(rotation(bytes))
            postTranslate(SIZE / 2f, SIZE / 2f)
        }
        return createBitmap(SIZE, SIZE).also { Canvas(it).drawBitmap(picture, turn, Paint(Paint.FILTER_BITMAP_FLAG)) }
    }

    /** Cameras store a photo as the sensor saw it and note how the phone was held. */
    private fun rotation(bytes: ByteArray): Float = try {
        when (ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
    } catch (e: IOException) {
        0f
    }

    companion object {
        private const val SIZE = 384
        private const val SPARE = 30
        /** More than any photo; the whole file is read at once. */
        const val MAX_BYTES = 40 * 1024 * 1024
    }
}
