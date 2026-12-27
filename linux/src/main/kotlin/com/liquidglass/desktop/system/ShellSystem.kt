package com.liquidglass.desktop.system

import androidx.compose.runtime.Immutable
import com.liquidglass.desktop.model.LauncherSettings
import com.liquidglass.desktop.model.normalizeHexColor
import java.io.File
import java.util.Locale

@Immutable
data class VolumeStatus(val percent: Int, val muted: Boolean)

@Immutable
data class NetworkStatus(val kind: Kind, val name: String?, val signal: Int?, val wifiEnabled: Boolean?) {
    enum class Kind { WIFI, WIRED, NONE }
}

/** Default audio output through PipeWire (`wpctl`) or PulseAudio (`pactl`). */
class VolumeControl(private val shell: Shell = Shell.System) {
    private val wpctl by lazy { shell.has("wpctl") }
    private val pactl by lazy { shell.has("pactl") }

    fun read(): VolumeStatus? {
        if (wpctl) {
            // "Volume: 0.45" or "Volume: 0.45 [MUTED]"
            val out = shell.run(listOf("wpctl", "get-volume", "@DEFAULT_AUDIO_SINK@"))?.trim()
            if (out != null) parseWpctl(out)?.let { return it }
        }
        if (pactl) {
            val volume = shell.run(listOf("pactl", "get-sink-volume", "@DEFAULT_SINK@"))
            val mute = shell.run(listOf("pactl", "get-sink-mute", "@DEFAULT_SINK@"))
            if (volume != null) return parsePactl(volume, mute.orEmpty())
        }
        return null
    }

    fun set(percent: Int) {
        val p = percent.coerceIn(0, 150)
        when {
            wpctl -> shell.run(listOf("wpctl", "set-volume", "-l", "1.5", "@DEFAULT_AUDIO_SINK@", String.format(Locale.ROOT, "%.2f", p / 100f)))
            pactl -> shell.run(listOf("pactl", "set-sink-volume", "@DEFAULT_SINK@", "$p%"))
        }
    }

    /**
     * Sound server events (PulseAudio, or PipeWire through pipewire-pulse): a new line for every
     * change. Only output devices and the server (default device) matter; playback streams are
     * ignored because they change constantly while audio plays.
     */
    fun watcher(): LineWatcher? = if (pactl) LineWatcher(listOf("pactl", "subscribe")) else null

    fun isVolumeEvent(line: String): Boolean =
        (line.contains(" sink ") || line.contains(" sink #") || line.contains("server")) && !line.contains("sink-input")

    fun toggleMute() {
        when {
            wpctl -> shell.run(listOf("wpctl", "set-mute", "@DEFAULT_AUDIO_SINK@", "toggle"))
            pactl -> shell.run(listOf("pactl", "set-sink-mute", "@DEFAULT_SINK@", "toggle"))
        }
    }

    fun setMuted(muted: Boolean) {
        val value = if (muted) "1" else "0"
        when {
            wpctl -> shell.run(listOf("wpctl", "set-mute", "@DEFAULT_AUDIO_SINK@", value))
            pactl -> shell.run(listOf("pactl", "set-sink-mute", "@DEFAULT_SINK@", value))
        }
    }

    companion object {
        fun parseWpctl(text: String): VolumeStatus? {
            val value = Regex("""Volume:\s*([0-9.]+)""").find(text)?.groupValues?.get(1)?.toFloatOrNull() ?: return null
            return VolumeStatus((value * 100).toInt().coerceIn(0, 150), text.contains("MUTED"))
        }

        fun parsePactl(volume: String, mute: String): VolumeStatus? {
            val percents = Regex("""(\d+)%""").findAll(volume).map { it.groupValues[1].toInt() }.toList()
            if (percents.isEmpty()) return null
            return VolumeStatus(percents.average().toInt().coerceIn(0, 150), mute.contains("yes"))
        }
    }
}

/** Screen backlight from sysfs; changed through `brightnessctl` (works without root via logind). */
class BrightnessControl(private val root: File = File("/sys/class/backlight"), private val shell: Shell = Shell.System) {
    private val tool by lazy { shell.has("brightnessctl") }

    private fun device(): File? = root.listFiles()?.sortedBy { it.name }?.firstOrNull { File(it, "max_brightness").isFile }

    /** Percent, or null when there is no controllable backlight (most desktop monitors). */
    fun read(): Int? {
        val dev = device() ?: return null
        val max = File(dev, "max_brightness").readSafe()?.trim()?.toIntOrNull()?.takeIf { it > 0 } ?: return null
        val now = File(dev, "brightness").readSafe()?.trim()?.toIntOrNull() ?: return null
        return (now * 100 / max).coerceIn(0, 100)
    }

    fun canSet(): Boolean = tool && device() != null

    fun set(percent: Int) {
        if (canSet()) shell.run(listOf("brightnessctl", "-q", "set", "${percent.coerceIn(1, 100)}%"))
    }
}

/** Network state through NetworkManager (`nmcli`), falling back to sysfs link state. */
class NetworkMonitor(private val netRoot: File = File("/sys/class/net"), private val shell: Shell = Shell.System) {
    private val nmcli by lazy { shell.has("nmcli") }

    fun read(): NetworkStatus {
        if (nmcli) {
            val devices = shell.run(listOf("nmcli", "-t", "-f", "TYPE,STATE,CONNECTION", "device"))
            val radio = shell.run(listOf("nmcli", "-t", "radio", "wifi"))?.trim()
            val wifiEnabled = radio?.let { it == "enabled" }
            if (devices != null) {
                val wifiSignal = if (devices.lines().any { it.startsWith("wifi:connected") }) {
                    shell.run(listOf("nmcli", "-t", "-f", "ACTIVE,SIGNAL", "device", "wifi"))
                        ?.lines()?.firstOrNull { it.startsWith("yes:") }?.substringAfter(':')?.toIntOrNull()
                } else {
                    null
                }
                return parseNmcli(devices, wifiSignal, wifiEnabled)
            }
        }
        val up = netRoot.listFiles()?.filter { it.name != "lo" && File(it, "operstate").readSafe()?.trim() == "up" }.orEmpty()
        val wifi = up.firstOrNull { File(it, "wireless").isDirectory }
        return when {
            wifi != null -> NetworkStatus(NetworkStatus.Kind.WIFI, null, null, true)
            up.isNotEmpty() -> NetworkStatus(NetworkStatus.Kind.WIRED, null, null, null)
            else -> NetworkStatus(NetworkStatus.Kind.NONE, null, null, null)
        }
    }

    fun canToggleWifi(): Boolean = nmcli

    /** NetworkManager prints a line for every connection or device change. */
    fun watcher(): LineWatcher? = if (nmcli) LineWatcher(listOf("nmcli", "monitor")) else null

    fun setWifi(enabled: Boolean) {
        if (nmcli) shell.run(listOf("nmcli", "radio", "wifi", if (enabled) "on" else "off"), 5_000)
    }

    companion object {
        /** `nmcli -t -f TYPE,STATE,CONNECTION device` lines such as `wifi:connected:Ev Ağı`. */
        fun parseNmcli(devices: String, wifiSignal: Int?, wifiEnabled: Boolean?): NetworkStatus {
            val rows = devices.lines().mapNotNull { line ->
                val parts = line.split(':', limit = 3)
                if (parts.size < 3) null else Triple(parts[0], parts[1], parts[2].replace("\\:", ":"))
            }
            rows.firstOrNull { it.first == "ethernet" && it.second == "connected" }?.let {
                return NetworkStatus(NetworkStatus.Kind.WIRED, it.third.ifBlank { null }, null, wifiEnabled)
            }
            rows.firstOrNull { it.first == "wifi" && it.second == "connected" }?.let {
                return NetworkStatus(NetworkStatus.Kind.WIFI, it.third.ifBlank { null }, wifiSignal, wifiEnabled)
            }
            return NetworkStatus(NetworkStatus.Kind.NONE, null, null, wifiEnabled)
        }
    }
}

/** Session actions; each returns an error message, or null on success. */
class PowerActions(private val wayland: Boolean = System.getenv("WAYLAND_DISPLAY") != null, private val shell: Shell = Shell.System) {
    /** The locker [lock] would start, or null when none is installed. */
    fun lockerName(): String? = when {
        wayland && shell.has("swaylock") -> "swaylock"
        wayland && shell.has("gtklock") -> "gtklock"
        shell.has("light-locker-command") -> "light-locker"
        shell.has("xscreensaver-command") -> "xscreensaver"
        shell.has("xdg-screensaver") -> "xdg-screensaver"
        shell.has("i3lock") -> "i3lock"
        else -> null
    }

    /** Locks with the first locker found; swaylock and i3lock follow [look], the others keep their own style. */
    fun lock(look: LockLook = LockLook()): String? = when {
        // Under Wayland only a Wayland locker (ext-session-lock) can cover the screen.
        wayland && shell.has("swaylock") && shell.detach(swaylockCommand(look)) -> null
        wayland && shell.has("gtklock") && shell.detach(listOf("gtklock", "-d")) -> null
        shell.has("light-locker-command") && shell.run(listOf("light-locker-command", "-l"), 3_000) != null -> null
        shell.has("xscreensaver-command") && shell.run(listOf("xscreensaver-command", "-lock"), 3_000) != null -> null
        shell.has("xdg-screensaver") && shell.run(listOf("xdg-screensaver", "lock"), 5_000) != null -> null
        shell.has("i3lock") && shell.detach(i3lockCommand(look)) -> null
        else -> if (wayland) "Ekran kilitleyici bulunamadı (swaylock kur)" else "Ekran kilitleyici bulunamadı (light-locker, xscreensaver veya i3lock kur)"
    }

    fun suspend(): String? = systemctl("suspend")
    fun reboot(): String? = systemctl("reboot")
    fun powerOff(): String? = systemctl("poweroff")

    private fun systemctl(action: String): String? =
        if (shell.run(listOf("systemctl", action), 10_000) != null) null else "İşlem yapılamadı: systemctl $action"
}

/** Opens files, folders and web pages with the user's default application. */
object FileOpener {
    /** A web page in the browser; false when there is no opener. */
    fun openUrl(url: String, shell: Shell = Shell.System): Boolean =
        listOf(listOf("xdg-open", url), listOf("gio", "open", url)).any { shell.has(it[0]) && shell.detach(it) }

    fun open(file: File): Boolean {
        val command = when {
            Shell.System.has("gio") -> listOf("gio", "open", file.absolutePath)
            Shell.System.has("xdg-open") -> listOf("xdg-open", file.absolutePath)
            else -> return false
        }
        return Shell.System.detach(command)
    }
}

/** XDG desktop folder (~/Masaüstü, ~/Desktop or what user-dirs.dirs says). */
fun desktopDirectory(home: String = System.getProperty("user.home"), env: Map<String, String> = System.getenv()): File {
    val config = env["XDG_CONFIG_HOME"]?.takeIf { it.startsWith("/") } ?: "$home/.config"
    val dirs = File(config, "user-dirs.dirs").readSafe()
    val line = dirs?.lines()?.firstOrNull { it.trim().startsWith("XDG_DESKTOP_DIR=") }
    val value = line?.substringAfter('=')?.trim()?.trim('"')?.replace("\$HOME", home)
    if (!value.isNullOrBlank() && value.startsWith("/")) return File(value)
    return listOf(File(home, "Masaüstü"), File(home, "Desktop")).firstOrNull { it.isDirectory } ?: File(home, "Desktop")
}

private fun File.readSafe(): String? = try {
    if (isFile) readText() else null
} catch (e: java.io.IOException) {
    null
}

/** What the screen locker looks like; built from the launcher settings. */
data class LockLook(
    val color: String = LauncherSettings.DEFAULT_LOCK_COLOR,
    val accent: String = LauncherSettings.DEFAULT_LOCK_ACCENT,
    /** An existing image file to show instead of [color], or null. */
    val wallpaper: String? = null,
    val indicator: Boolean = true,
    val failedAttempts: Boolean = true,
    val ignoreEmpty: Boolean = true,
) {
    companion object {
        fun from(settings: LauncherSettings): LockLook = LockLook(
            color = settings.lockColor,
            accent = settings.lockAccent,
            wallpaper = settings.wallpaperPath?.takeIf { settings.lockUseWallpaper && File(it).isFile },
            indicator = settings.lockShowIndicator,
            failedAttempts = settings.lockShowFailedAttempts,
            ignoreEmpty = settings.lockIgnoreEmptyPassword,
        )
    }
}

/** "#1B1D2A" as the "1b1d2a" both lockers take; a safe default for anything malformed. */
private fun lockerHex(color: String, fallback: String): String =
    (normalizeHexColor(color) ?: fallback).removePrefix("#").lowercase()

/** swaylock arguments for [look]; colors in RRGGBB[AA]. */
fun swaylockCommand(look: LockLook): List<String> = buildList {
    add("swaylock")
    add("-f")
    add("-c"); add(lockerHex(look.color, LauncherSettings.DEFAULT_LOCK_COLOR))
    look.wallpaper?.let { add("-i"); add(it); add("-s"); add("fill") }
    if (look.ignoreEmpty) add("-e")
    if (look.failedAttempts) add("-F")
    if (!look.indicator) {
        add("--no-unlock-indicator")
    } else {
        val accent = lockerHex(look.accent, LauncherSettings.DEFAULT_LOCK_ACCENT)
        add("--ring-color"); add(accent)
        add("--key-hl-color"); add("ffffff")
        add("--inside-color"); add("00000066")
        add("--line-color"); add("00000000")
        add("--separator-color"); add("00000000")
        add("--text-color"); add("ffffff")
    }
}

/** i3lock arguments for [look]; i3lock reads only PNG images, so other wallpapers fall back to the color. */
fun i3lockCommand(look: LockLook): List<String> = buildList {
    add("i3lock")
    add("-c"); add(lockerHex(look.color, LauncherSettings.DEFAULT_LOCK_COLOR))
    look.wallpaper?.takeIf { it.endsWith(".png", ignoreCase = true) }?.let { add("-i"); add(it) }
    if (look.ignoreEmpty) add("-e")
    if (look.failedAttempts) add("-f")
    if (!look.indicator) add("-u")
}
