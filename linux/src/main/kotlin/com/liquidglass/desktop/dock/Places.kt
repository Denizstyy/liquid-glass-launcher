package com.liquidglass.desktop.dock

import androidx.compose.runtime.Immutable
import com.liquidglass.desktop.system.Shell
import java.io.File
import java.io.IOException

enum class DriveKind { DISK, NETWORK, PHONE }

/** A mounted disk, network folder or phone, as GIO names it. */
@Immutable
data class Drive(val uri: String, val name: String, val icons: List<String>, val kind: DriveKind, val canEject: Boolean)

/** Mounted places from `gio mount`, which also knows network folders and phones (gvfs). */
class Drives(private val shell: Shell = Shell.System) {

    val available: Boolean get() = shell.has("gio")

    /** Prints a line for everything plugged in or taken out. */
    val monitorCommand = listOf("env", "LC_ALL=C", "gio", "mount", "-o")

    fun read(): List<Drive> = parse(shell.run(listOf("env", "LC_ALL=C", "gio", "mount", "-l", "-i"), 4_000).orEmpty())

    fun open(drive: Drive): Boolean = shell.detach(listOf("gio", "open", drive.uri))

    /** Waits until everything is written; false when something still uses it. */
    fun remove(drive: Drive): Boolean =
        shell.run(listOf("gio", "mount", if (drive.canEject) "-e" else "-u", drive.uri), 60_000) != null

    companion object {
        private val MOUNT = Regex("Mount\\(\\d+\\): (.*) -> (\\S+)")
        private val OTHER = Regex("(Drive|Volume)\\(\\d+\\): .*")
        private val ICONS = Regex("\\[([^]]*)]")

        fun parse(text: String): List<Drive> {
            val found = ArrayList<Drive>()
            var name = ""
            var uri: String? = null
            var icons = emptyList<String>()
            var eject = false
            var shadowed = false
            fun finish() {
                val u = uri
                if (u != null && !shadowed) found += Drive(u, name.ifBlank { u }, icons, kindOf(u), eject)
                uri = null
            }
            for (raw in text.lineSequence()) {
                val line = raw.trim()
                val mount = MOUNT.matchEntire(line)
                when {
                    mount != null -> {
                        finish()
                        name = mount.groupValues[1]
                        uri = mount.groupValues[2]
                        icons = emptyList()
                        eject = false
                        shadowed = false
                    }
                    OTHER.matches(line) -> finish()
                    uri == null -> Unit
                    line.startsWith("themed icons:") -> icons = ICONS.findAll(line).map { it.groupValues[1] }.toList()
                    line == "can_eject=1" -> eject = true
                    line == "is_shadowed=1" -> shadowed = true
                }
            }
            finish()
            return found.distinctBy { it.uri }
        }

        private fun kindOf(uri: String): DriveKind = when (uri.substringBefore(':').lowercase()) {
            "file" -> DriveKind.DISK
            "mtp", "gphoto2", "afc" -> DriveKind.PHONE
            else -> DriveKind.NETWORK
        }
    }
}

/** The user's trash can (freedesktop trash specification). */
class TrashCan(
    private val shell: Shell = Shell.System,
    home: String = System.getProperty("user.home"),
    env: Map<String, String> = System.getenv(),
) {
    /** The part of the trash on the home disk; other disks have their own. */
    val dir = File(env["XDG_DATA_HOME"]?.takeIf { it.startsWith("/") } ?: "$home/.local/share", "Trash/files")

    fun isFull(): Boolean = !dir.list().isNullOrEmpty()

    /** So that there is something to watch before the first file is thrown away. */
    fun prepare() {
        try {
            if (!dir.isDirectory) java.nio.file.Files.createDirectories(dir.toPath())
        } catch (e: IOException) {
            // The trash then shows up once something else makes it.
        }
    }

    fun put(files: List<String>): Boolean = shell.run(listOf("gio", "trash", "--") + files, 30_000) != null

    fun empty(): Boolean = shell.run(listOf("gio", "trash", "--empty"), 120_000) != null

    fun open(): Boolean {
        // trash: needs gvfs; without it the folder itself opens.
        val known = shell.run(listOf("gio", "info", "trash:///"), 3_000) != null
        return shell.detach(listOf("gio", "open", if (known) "trash:///" else dir.absolutePath))
    }
}

/** The user's standard folders, by their names on disk. */
object UserFolders {
    private val KEYS = listOf("XDG_DOWNLOAD_DIR", "XDG_DOCUMENTS_DIR", "XDG_PICTURES_DIR")
    private val LINE = Regex("(XDG_[A-Z]+_DIR)=\"?([^\"]*)\"?")

    /** Home, downloads, documents and pictures, as far as they exist. */
    fun quick(home: String = System.getProperty("user.home"), env: Map<String, String> = System.getenv()): List<Pair<String, File>> {
        val file = File(env["XDG_CONFIG_HOME"]?.takeIf { it.startsWith("/") } ?: "$home/.config", "user-dirs.dirs")
        val text = try {
            file.readText()
        } catch (e: IOException) {
            ""
        }
        return listOf("Ev" to File(home)) + parse(text, home).filter { it.isDirectory && it.path != File(home).path }.map { it.name to it }
    }

    internal fun parse(text: String, home: String): List<File> {
        val dirs = text.lines().mapNotNull { LINE.matchEntire(it.trim()) }.associate { it.groupValues[1] to it.groupValues[2].replace("\$HOME", home) }
        return KEYS.mapNotNull { dirs[it] }.filter { it.startsWith("/") }.map(::File)
    }
}
