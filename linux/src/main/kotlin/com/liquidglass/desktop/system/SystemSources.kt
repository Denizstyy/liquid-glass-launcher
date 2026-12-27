package com.liquidglass.desktop.system

import com.liquidglass.desktop.desktop.runCommand
import com.liquidglass.desktop.model.BatteryStatus
import com.liquidglass.desktop.model.MediaInfo
import java.io.File
import java.net.URI

/** Reads the first system battery from sysfs; null on desktops without one. */
class BatteryReader(private val root: File = File("/sys/class/power_supply")) {
    fun read(): BatteryStatus? {
        val supplies = root.listFiles() ?: return null
        val battery = supplies.sortedBy { it.name }.firstOrNull { dir ->
            File(dir, "type").readSafe()?.trim() == "Battery" && File(dir, "scope").readSafe()?.trim() != "Device"
        } ?: return null
        val capacity = File(battery, "capacity").readSafe()?.trim()?.toIntOrNull() ?: return null
        val status = File(battery, "status").readSafe()?.trim().orEmpty()
        val onAc = supplies.any { File(it, "type").readSafe()?.trim() == "Mains" && File(it, "online").readSafe()?.trim() == "1" }
        return BatteryStatus(capacity.coerceIn(0, 100), status == "Charging" || status == "Full" || onAc)
    }
}

/** MPRIS media players through `playerctl`, when installed. */
class MediaSource(private val shell: Shell = Shell.System) {
    private val available: Boolean by lazy { shell.has("playerctl") }

    fun isAvailable(): Boolean = available

    fun read(): MediaInfo? {
        if (!available) return null
        val out = shell.run(
            listOf("playerctl", "metadata", "--format", "{{playerName}}\u001f{{status}}\u001f{{title}}\u001f{{artist}}"),
        )?.trim() ?: return null
        val parts = out.split('\u001f')
        if (parts.size < 4) return null
        val status = parts[1]
        if (status != "Playing" && status != "Paused") return null
        val title = parts[2].ifBlank { return null }
        return MediaInfo(player = parts[0], title = title, artist = parts[3], playing = status == "Playing")
    }

    fun playPause() = command("play-pause")
    fun next() = command("next")
    fun previous() = command("previous")

    private fun command(action: String) {
        if (available) shell.run(listOf("playerctl", action))
    }
}

/** Finds the desktop wallpaper on GNOME, Cinnamon, MATE, XFCE and KDE Plasma. */
class WallpaperLocator(
    private val home: String = System.getProperty("user.home"),
    private val env: Map<String, String> = System.getenv(),
) {
    fun locate(dark: Boolean): File? {
        val candidates = ArrayList<String>()
        val gnomeKeys = if (dark) listOf("picture-uri-dark", "picture-uri") else listOf("picture-uri", "picture-uri-dark")
        for (key in gnomeKeys) gsettings("org.gnome.desktop.background", key)?.let(candidates::add)
        gsettings("org.cinnamon.desktop.background", "picture-uri")?.let(candidates::add)
        gsettings("org.mate.background", "picture-filename")?.let(candidates::add)
        xfceWallpaper()?.let(candidates::add)
        kdeWallpaper()?.let(candidates::add)
        return candidates.asSequence().mapNotNull(::toFile).firstOrNull { it.isFile && it.canRead() && it.extension.lowercase() in IMAGE_EXTENSIONS }
    }

    private fun gsettings(schema: String, key: String): String? =
        runCommand(listOf("gsettings", "get", schema, key))?.trim()?.trim('\'')?.takeIf { it.isNotBlank() && it != "''" }

    private fun xfceWallpaper(): String? {
        if (!env["XDG_CURRENT_DESKTOP"].orEmpty().contains("XFCE", ignoreCase = true)) return null
        val list = runCommand(listOf("xfconf-query", "-c", "xfce4-desktop", "-l")) ?: return null
        val prop = list.lines().firstOrNull { it.endsWith("/last-image") } ?: return null
        return runCommand(listOf("xfconf-query", "-c", "xfce4-desktop", "-p", prop))?.trim()
    }

    private fun kdeWallpaper(): String? {
        val file = File("$home/.config/plasma-org.kde.plasma.desktop-appletsrc")
        if (!file.isFile) return null
        return try {
            file.readLines().firstOrNull { it.startsWith("Image=") }?.substringAfter('=')?.trim()
        } catch (e: java.io.IOException) {
            null
        }
    }

    private fun toFile(value: String): File? = try {
        if (value.startsWith("file:")) File(URI(value)) else File(value)
    } catch (e: IllegalArgumentException) {
        null
    } catch (e: java.net.URISyntaxException) {
        null
    }

    companion object {
        val IMAGE_EXTENSIONS = setOf("png", "jpg", "jpeg", "webp", "bmp")
    }
}

/** ~/.config/autostart entry that starts the launcher hidden at login. */
class Autostart(
    private val home: String = System.getProperty("user.home"),
    private val env: Map<String, String> = System.getenv(),
) {
    private val file: File
        get() {
            val config = env["XDG_CONFIG_HOME"]?.takeIf { it.startsWith("/") } ?: "$home/.config"
            return File(config, "autostart/liquid-glass-launcher.desktop")
        }

    fun isEnabled(): Boolean = file.isFile

    fun setEnabled(enabled: Boolean, command: String): Boolean = try {
        if (enabled) {
            file.parentFile.mkdirs()
            file.writeText(
                """
                [Desktop Entry]
                Type=Application
                Name=Liquid Glass Launcher
                Comment=Liquid Glass uygulama başlatıcı (arka planda)
                Exec=${quoteExec(command)} --hidden
                Icon=liquid-glass-launcher
                X-GNOME-Autostart-enabled=true
                NoDisplay=true
                """.trimIndent() + "\n",
            )
        } else {
            file.delete()
        }
        true
    } catch (e: java.io.IOException) {
        false
    } catch (e: SecurityException) {
        false
    }

    private fun quoteExec(path: String): String =
        if (path.any { it == ' ' || it == '"' || it == '\\' }) "\"" + path.replace("\\", "\\\\").replace("\"", "\\\"") + "\"" else path
}

/** The command that starts this launcher: the jpackage launcher when installed, else java. */
fun selfCommand(): String =
    // Packages start the app as "…-app" through a script that answers shortcuts without a JVM.
    System.getProperty("jpackage.app-path")?.removeSuffix("-app")?.takeIf { File(it).canExecute() }
        ?: "/opt/liquid-glass-launcher/bin/liquid-glass-launcher".takeIf { File(it).canExecute() }
        ?: "liquid-glass-launcher"

private fun File.readSafe(): String? = try {
    if (isFile) readText() else null
} catch (e: java.io.IOException) {
    null
}
