package com.liquidglass.desktop.desktop

import com.liquidglass.desktop.model.DesktopApp
import java.io.File
import java.text.Collator
import java.util.Locale

/**
 * Finds every visible application in the XDG data directories (plus Flatpak and Snap exports),
 * resolving duplicate desktop file ids by directory priority as the specification requires.
 */
class AppScanner(
    private val env: Map<String, String> = System.getenv(),
    private val home: String = System.getProperty("user.home"),
) {

    val locales: List<String> = DesktopEntryParser.localeCandidates(
        env["LC_ALL"]?.ifEmpty { null } ?: env["LC_MESSAGES"]?.ifEmpty { null } ?: env["LANG"],
    )

    private val currentDesktops: List<String> =
        env["XDG_CURRENT_DESKTOP"].orEmpty().split(':').map { it.trim() }.filter { it.isNotEmpty() }

    private val pathDirs: List<File> =
        env["PATH"].orEmpty().split(':').filter { it.isNotBlank() }.map(::File)

    /** application directories, highest priority first. */
    fun applicationDirs(): List<File> {
        val dataHome = env["XDG_DATA_HOME"]?.takeIf { it.startsWith("/") } ?: "$home/.local/share"
        val dataDirs = env["XDG_DATA_DIRS"]?.split(':')?.filter { it.startsWith("/") }?.ifEmpty { null }
            ?: listOf("/usr/local/share", "/usr/share")
        val extra = listOf(
            "$home/.local/share/flatpak/exports/share",
            "/var/lib/flatpak/exports/share",
            "/var/lib/snapd/desktop",
        )
        return (listOf(dataHome) + dataDirs + extra)
            .map { File(it.trimEnd('/'), "applications") }
            .distinctBy { it.absolutePath }
    }

    fun executableExists(name: String): Boolean {
        if (name.startsWith("/")) return File(name).let { it.isFile && it.canExecute() }
        return pathDirs.any { File(it, name).let { f -> f.isFile && f.canExecute() } }
    }

    fun scan(): List<DesktopApp> {
        val seen = HashSet<String>()
        val apps = ArrayList<DesktopApp>()
        for (dir in applicationDirs()) {
            if (!dir.isDirectory) continue
            val files = try {
                dir.walkTopDown().maxDepth(4).filter { it.isFile && it.name.endsWith(".desktop") }.toList()
            } catch (e: SecurityException) {
                emptyList()
            }
            for (file in files.sortedBy { it.path }) {
                val id = file.relativeTo(dir).path.replace(File.separatorChar, '-')
                // The first directory that defines an id wins, even when its entry is hidden.
                if (!seen.add(id)) continue
                val text = try {
                    if (file.length() > MAX_FILE_BYTES) continue
                    file.readText(Charsets.UTF_8)
                } catch (e: java.io.IOException) {
                    continue
                }
                DesktopEntryParser.parse(text, id, file.absolutePath, locales, currentDesktops, ::executableExists)
                    ?.takeIf { it.id != OWN_ID && "liquid-glass-launcher" !in it.exec }
                    ?.let(apps::add)
            }
        }
        val collator = Collator.getInstance(Locale.forLanguageTag("tr")).apply { strength = Collator.PRIMARY }
        return apps.sortedWith { a, b -> collator.compare(a.name, b.name) }
    }

    /** Cheap change detector: directory modification times change when entries come or go. */
    /** Directories whose changes mean apps were installed or removed. */
    fun watchDirs(): List<java.io.File> =
        applicationDirs().filter { it.isDirectory }.flatMap { dir -> listOf(dir) + (dir.listFiles()?.filter { it.isDirectory }.orEmpty()) }

    fun fingerprint(): Long {
        var hash = 17L
        for (dir in applicationDirs()) {
            if (!dir.isDirectory) continue
            hash = hash * 31 + dir.lastModified()
            dir.listFiles()?.forEach { f -> if (f.isDirectory) hash = hash * 31 + f.lastModified() }
        }
        return hash
    }

    companion object {
        const val OWN_ID = "liquid-glass-launcher.desktop"
        private const val MAX_FILE_BYTES = 512 * 1024L
    }
}
