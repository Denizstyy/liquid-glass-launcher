package com.liquidglass.desktop.tray

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import com.liquidglass.desktop.desktop.IconResolver
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo
import java.io.File

/** An icon; a [symbolic] one has a single colour and takes that of the text around it. */
data class TrayPicture(val image: ImageBitmap, val symbolic: Boolean = false)

/** The pictures of tray icons and their menus, from the icon theme, files or raw pixels. */
class TrayIcons(private val resolver: IconResolver) {

    /**
     * [name] is an icon name or a file. [themePath] is a folder of the application's own, laid
     * out as a theme or flat; its files are read every time, since applications rewrite them.
     */
    fun named(name: String?, themePath: String?): TrayPicture? {
        if (name.isNullOrBlank()) return null
        load(name, themePath)?.let { return TrayPicture(it, name.endsWith(SYMBOLIC)) }
        // Adwaita has many icons in this form only.
        return load(name + SYMBOLIC, themePath)?.let { TrayPicture(it, symbolic = true) }
    }

    private fun load(name: String, themePath: String?): ImageBitmap? {
        if (name.startsWith("/")) return resolver.loadFile(File(name))
        if ('/' in name) return null
        val own = themePath?.takeIf { it.startsWith("/") }?.let { find(File(it), name) }
        return own?.let(resolver::loadFile) ?: resolver.load(name)
    }

    private fun find(dir: File, name: String): File? {
        val names = listOf("svg", "png").map { "$name.$it" }
        names.map { File(dir, it) }.firstOrNull { it.isFile }?.let { return it }
        // theme/size/category/name; the largest picture scales down best.
        return dir.walkTopDown().maxDepth(4).take(MAX_FILES).filter { it.name in names && it.isFile }
            .maxByOrNull { if (it.extension == "svg") Long.MAX_VALUE else it.length() }
    }

    /** The best of `a(iiay)`: width, height and ARGB32 in network byte order. */
    fun pixmap(value: Any?): ImageBitmap? {
        val all = (value as? List<*>).orEmpty().mapNotNull { entry ->
            val (w, h, data) = (entry as? List<*>)?.takeIf { it.size == 3 } ?: return@mapNotNull null
            if (w !is Int || h !is Int || data !is ByteArray) return@mapNotNull null
            if (w !in 1..MAX_SIDE || h !in 1..MAX_SIDE || data.size < w * h * 4) null else Triple(w, h, data)
        }
        val (w, h, argb) = all.filter { it.first >= SHARP }.minByOrNull { it.first } ?: all.maxByOrNull { it.first } ?: return null
        val bgra = ByteArray(w * h * 4) { argb[it xor 3] }
        val bitmap = Bitmap()
        bitmap.allocPixels(ImageInfo(w, h, ColorType.BGRA_8888, ColorAlphaType.UNPREMUL))
        bitmap.installPixels(bgra)
        return bitmap.asComposeImageBitmap()
    }

    /** A PNG inside a menu. */
    fun encoded(data: ByteArray?): ImageBitmap? = data?.takeIf { it.isNotEmpty() }?.let(resolver::loadEncoded)

    private companion object {
        const val SYMBOLIC = "-symbolic"

        /** Icons are drawn 20 dp large; this stays sharp on a 2x screen. */
        const val SHARP = 40
        const val MAX_SIDE = 1024
        const val MAX_FILES = 5_000
    }
}
