package com.liquidglass.desktop.desktop

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import org.jetbrains.skia.Data
import org.jetbrains.skia.Image
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.Surface
import org.jetbrains.skia.svg.SVGDOM
import org.jetbrains.skia.svg.SVGLength
import org.jetbrains.skia.svg.SVGLengthUnit
import java.io.File
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * Icon theme lookup (freedesktop Icon Theme Specification, simplified): the user's theme, its
 * Inherits chain, then hicolor and /usr/share/pixmaps. PNG and SVG are decoded with Skia into
 * square bitmaps of [targetPx]; XPM and broken files resolve to null (the UI draws a monogram).
 */
class IconResolver(
    private val targetPx: Int = 128,
    private val env: Map<String, String> = System.getenv(),
    private val home: String = System.getProperty("user.home"),
    private val themeOverride: String? = null,
) {
    private val cache = ConcurrentHashMap<String, Result>()

    private data class Result(val image: ImageBitmap?)

    private val baseDirs: List<File> by lazy {
        val dataDirs = env["XDG_DATA_DIRS"]?.split(':')?.filter { it.startsWith("/") }?.ifEmpty { null }
            ?: listOf("/usr/local/share", "/usr/share")
        val dataHome = env["XDG_DATA_HOME"]?.takeIf { it.startsWith("/") } ?: "$home/.local/share"
        (listOf("$home/.icons", "$dataHome/icons") + dataDirs.map { "$it/icons" } +
            listOf("/var/lib/flatpak/exports/share/icons", "$home/.local/share/flatpak/exports/share/icons"))
            .map(::File).filter { it.isDirectory }.distinctBy { it.absolutePath }
    }

    private val themeChain: List<String> by lazy {
        val chain = ArrayList<String>()
        fun add(theme: String, depth: Int) {
            if (depth > 8 || theme.isBlank() || theme in chain) return
            chain += theme
            inherits(theme).forEach { add(it, depth + 1) }
        }
        add(themeOverride ?: detectTheme() ?: "Adwaita", 0)
        if ("hicolor" !in chain) chain += "hicolor"
        chain
    }

    /** Cached synchronous lookup; call from a background dispatcher. */
    fun load(icon: String?): ImageBitmap? {
        if (icon.isNullOrBlank()) return null
        cache[icon]?.let { return it.image }
        val image = attempt { findFile(icon)?.let(::decode) }
        cache[icon] = Result(image)
        return image
    }

    /** What [load] already found for [icon]; never touches the disk, so the UI may ask while it draws. */
    fun peek(icon: String?): ImageBitmap? = icon?.let { cache[it]?.image }

    /** Decodes [file] every time, for pictures an application may rewrite. */
    fun loadFile(file: File): ImageBitmap? = attempt { if (file.isFile && file.canRead()) decode(file) else null }

    /** A PNG or similar held in memory. */
    fun loadEncoded(bytes: ByteArray): ImageBitmap? = attempt { scaled(Image.makeFromEncoded(bytes)) }

    private fun attempt(decode: () -> ImageBitmap?): ImageBitmap? = try {
        decode()
    } catch (e: Exception) {
        null
    } catch (e: OutOfMemoryError) {
        null
    }

    fun findFile(icon: String): File? {
        if (icon.startsWith("/")) return File(icon).takeIf { it.isFile && it.canRead() }
        val name = icon.removeSuffix(".png").removeSuffix(".svg").removeSuffix(".xpm")
        for (theme in themeChain) {
            for (base in baseDirs) {
                val dir = File(base, theme)
                if (!dir.isDirectory) continue
                for (sub in orderedSubdirs(dir)) {
                    for (ext in EXTENSIONS) {
                        val f = File(sub, "$name.$ext")
                        if (f.isFile) return f
                    }
                }
            }
        }
        for (ext in EXTENSIONS) {
            val f = File("/usr/share/pixmaps", "$name.$ext")
            if (f.isFile) return f
        }
        return null
    }

    private val subdirCache = ConcurrentHashMap<String, List<File>>()

    /** Theme subdirectories best-first: scalable, then the size closest to (and above) target. */
    private fun orderedSubdirs(themeDir: File): List<File> = subdirCache.getOrPut(themeDir.absolutePath) {
        val index = File(themeDir, "index.theme")
        val declared = if (index.isFile) parseDirectories(index.readTextSafe()) else emptyList()
        val entries = declared.ifEmpty {
            // No index: guess from the usual "<size>/apps" or "<size>x<size>/apps" layout.
            themeDir.listFiles()?.filter { it.isDirectory }?.flatMap { size ->
                size.listFiles()?.filter { it.isDirectory }?.map { DirInfo(size.name + "/" + it.name, guessSize(size.name), size.name == "scalable") }.orEmpty()
            }.orEmpty()
        }
        entries
            .sortedWith(compareBy<DirInfo>({ score(it) }, { it.path }))
            .map { File(themeDir, it.path) }
            .filter { it.isDirectory }
    }

    private data class DirInfo(val path: String, val size: Int, val scalable: Boolean)

    private fun score(d: DirInfo): Int = when {
        d.scalable -> 0
        d.size >= targetPx -> 1 + (d.size - targetPx) / 8
        else -> 1000 + (targetPx - d.size)
    }

    private fun parseDirectories(text: String): List<DirInfo> {
        val groups = LinkedHashMap<String, MutableMap<String, String>>()
        var current: MutableMap<String, String>? = null
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.startsWith("[") && line.endsWith("]")) {
                current = groups.getOrPut(line.substring(1, line.length - 1)) { HashMap() }
            } else if ('=' in line && current != null) {
                current[line.substringBefore('=').trim()] = line.substringAfter('=').trim()
            }
        }
        val main = groups["Icon Theme"] ?: return emptyList()
        val dirs = (main["Directories"].orEmpty() + "," + main["ScaledDirectories"].orEmpty())
            .split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        return dirs.map { path ->
            val g = groups[path].orEmpty()
            val scale = g["Scale"]?.toIntOrNull() ?: 1
            val size = (g["Size"]?.toIntOrNull() ?: guessSize(path)) * scale
            DirInfo(path, size, g["Type"].equals("Scalable", ignoreCase = true))
        }
    }

    private fun guessSize(name: String): Int =
        Regex("(\\d+)").find(name)?.groupValues?.get(1)?.toIntOrNull() ?: if (name.contains("scalable")) 512 else 48

    private fun inherits(theme: String): List<String> {
        for (base in baseDirs) {
            val index = File(base, "$theme/index.theme")
            if (!index.isFile) continue
            val line = index.readTextSafe().lineSequence().firstOrNull { it.trim().startsWith("Inherits=") } ?: return emptyList()
            return line.substringAfter('=').split(',').map { it.trim() }.filter { it.isNotEmpty() }
        }
        return emptyList()
    }

    private fun detectTheme(): String? {
        runCommand(listOf("gsettings", "get", "org.gnome.desktop.interface", "icon-theme"))
            ?.trim()?.trim('\'')?.takeIf { it.isNotBlank() }?.let { return it }
        val kde = File("$home/.config/kdeglobals")
        if (kde.isFile) {
            var inIcons = false
            for (line in kde.readTextSafe().lineSequence()) {
                val t = line.trim()
                if (t.startsWith("[")) inIcons = t == "[Icons]"
                else if (inIcons && t.startsWith("Theme=")) return t.substringAfter('=').trim().ifEmpty { null }
            }
            return "breeze"
        }
        return null
    }

    private fun decode(file: File): ImageBitmap? {
        if (file.length() > 8L * 1024 * 1024) return null
        val bytes = file.readBytes()
        val image = when (file.extension.lowercase()) {
            "svg" -> renderSvg(bytes)
            "png", "jpg", "jpeg", "webp", "bmp", "ico" -> scaled(Image.makeFromEncoded(bytes))
            else -> null
        }
        // Some SVGs use features Skia ignores and render fully transparent; the monogram is better.
        return image?.takeUnless(::isBlank)
    }

    private fun isBlank(image: ImageBitmap): Boolean {
        val pixels = image.toPixelMap()
        val step = (image.width / 16).coerceAtLeast(1)
        for (y in 0 until image.height step step) {
            for (x in 0 until image.width step step) {
                if (pixels[x, y].alpha > 0.04f) return false
            }
        }
        return true
    }

    private fun renderSvg(bytes: ByteArray): ImageBitmap? {
        val dom = SVGDOM(Data.makeFromBytes(bytes))
        val root = dom.root ?: return null
        val size = targetPx.toFloat()
        // Without a viewBox, overriding width/height would only enlarge the canvas and leave
        // the artwork at its original size; derive one from the declared size first.
        if (root.viewBox == null) {
            val w = root.width.absoluteOr(48f)
            val h = root.height.absoluteOr(w)
            root.viewBox = Rect.makeWH(w, h)
        }
        // Icons often declare only a viewBox; force the viewport to the target square.
        root.width = SVGLength(size, SVGLengthUnit.PX)
        root.height = SVGLength(size, SVGLengthUnit.PX)
        dom.setContainerSize(size, size)
        val surface = Surface.makeRasterN32Premul(targetPx, targetPx)
        dom.render(surface.canvas)
        return surface.makeImageSnapshot().toComposeImageBitmap()
    }

    private fun SVGLength.absoluteOr(fallback: Float): Float =
        if ((unit == SVGLengthUnit.PX || unit == SVGLengthUnit.NUMBER) && value > 0f) value else fallback

    private fun scaled(image: Image): ImageBitmap {
        if (image.width == targetPx && image.height == targetPx) return image.toComposeImageBitmap()
        val surface = Surface.makeRasterN32Premul(targetPx, targetPx)
        val scale = minOf(targetPx.toFloat() / image.width, targetPx.toFloat() / image.height)
        val w = image.width * scale
        val h = image.height * scale
        val left = (targetPx - w) / 2f
        val top = (targetPx - h) / 2f
        surface.canvas.drawImageRect(
            image,
            Rect.makeWH(image.width.toFloat(), image.height.toFloat()),
            Rect.makeXYWH(left, top, w, h),
            SamplingMode.LINEAR,
            null,
            true,
        )
        return surface.makeImageSnapshot().toComposeImageBitmap()
    }

    private fun File.readTextSafe(): String = try {
        readText()
    } catch (e: java.io.IOException) {
        ""
    }

    companion object {
        private val EXTENSIONS = listOf("svg", "png", "xpm")
    }
}

/** Runs a short command and returns stdout, or null on any failure or after [timeoutMs]. */
internal fun runCommand(command: List<String>, timeoutMs: Long = 2_000): String? {
    val process = try {
        ProcessBuilder(command).redirectErrorStream(false).redirectError(ProcessBuilder.Redirect.DISCARD).start()
    } catch (e: java.io.IOException) {
        return null
    }
    // Reading blocks until the command closes its output, so a hanging one would hold the caller
    // for good; the timeout only counts when somebody else reads.
    val output = CompletableFuture<String?>()
    Thread({
        output.complete(
            try {
                process.inputStream.bufferedReader().use { it.readText() }
            } catch (e: java.io.IOException) {
                null
            },
        )
    }, "read-${command.first()}").apply { isDaemon = true }.start()
    return try {
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs)
        if (!process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)) {
            process.stopTree()
            null
        } else if (process.exitValue() != 0) {
            null
        } else {
            output.get((deadline - System.nanoTime()).coerceAtLeast(OUTPUT_GRACE_NS), TimeUnit.NANOSECONDS)
        }
    } catch (e: TimeoutException) {
        null
    } catch (e: InterruptedException) {
        process.stopTree()
        Thread.currentThread().interrupt()
        null
    }
}

/** A script's children keep running, and keep its output open, when only the script is stopped. */
private fun Process.stopTree() {
    val children = descendants().toList()
    destroyForcibly()
    children.forEach { it.destroyForcibly() }
}

/** For a command that ends right at its timeout: its output is already there and only has to be read. */
private const val OUTPUT_GRACE_NS = 200_000_000L
