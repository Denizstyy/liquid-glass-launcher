package com.liquidglass.desktop.desktop

import androidx.compose.ui.graphics.ImageBitmap
import java.io.File
import java.security.MessageDigest

/** The picture for a file in the search results: a preview when there is one, otherwise its kind. */
class FileIcons(private val icons: IconResolver, private val cache: File = File(System.getenv("XDG_CACHE_HOME")?.takeIf { it.startsWith("/") } ?: "${System.getProperty("user.home")}/.cache")) {

    /** Reads the disk; call from a background dispatcher. */
    fun load(file: File, folder: Boolean): ImageBitmap? = when {
        folder -> first("folder", "inode-directory")
        else -> thumbnail(file) ?: first(*names(file.name).toTypedArray())
    }

    private fun first(vararg names: String): ImageBitmap? = names.firstNotNullOfOrNull(icons::load)

    /** The desktop's own preview (freedesktop thumbnail cache), or a small picture itself. */
    private fun thumbnail(file: File): ImageBitmap? {
        val name = thumbnailName(file)
        SIZES.map { File(cache, "thumbnails/$it/$name") }.firstOrNull { it.isFile && it.lastModified() >= file.lastModified() }?.let { icons.loadFile(it)?.let { image -> return image } }
        return if (type(file.name) == "image" && file.length() in 1..MAX_IMAGE) icons.loadFile(file) else null
    }

    companion object {
        private val SIZES = listOf("normal", "large", "x-large")
        private const val MAX_IMAGE = 3 * 1024 * 1024L

        /** Thumbnail files are named after the MD5 of the file's address. */
        fun thumbnailName(file: File): String {
            val uri = "file://" + file.absolutePath.toByteArray().joinToString("") { b ->
                val c = b.toInt() and 0xFF
                if (c.toChar().isAsciiName()) c.toChar().toString() else "%%%02X".format(c)
            }
            return MessageDigest.getInstance("MD5").digest(uri.toByteArray()).joinToString("") { "%02x".format(it) } + ".png"
        }

        /** The characters GLib leaves as they are in a path. */
        private fun Char.isAsciiName() = this in 'a'..'z' || this in 'A'..'Z' || this in '0'..'9' || this in "-._~!$&'()*+,;=:@/"

        private val TYPES = mapOf(
            "image" to "png jpg jpeg gif webp bmp svg heic avif tiff xcf",
            "video" to "mp4 mkv avi mov webm mpg wmv",
            "audio" to "mp3 flac ogg opus wav m4a aac",
            "package" to "zip tar gz xz zst 7z rar bz2 deb rpm",
            "x-office-document" to "doc docx odt rtf",
            "x-office-spreadsheet" to "xls xlsx ods csv",
            "x-office-presentation" to "ppt pptx odp",
            "pdf" to "pdf",
            "html" to "html htm",
            "script" to "sh py js ts kt java c cpp h rs go rb lua",
        ).flatMap { (type, ends) -> ends.split(' ').map { it to type } }.toMap()

        private fun type(name: String) = TYPES[name.substringAfterLast('.', "").lowercase()]

        /** Icon theme names for [name], best first. */
        fun names(name: String): List<String> = when (val type = type(name)) {
            "image", "video", "audio", "package" -> listOf("$type-x-generic")
            "pdf" -> listOf("application-pdf", "x-office-document")
            "html" -> listOf("text-html")
            "script" -> listOf("text-x-script")
            null -> emptyList()
            else -> listOf(type)
        } + "text-x-generic"
    }
}
