package com.liquidglass.desktop.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

/** One launchable application, read from a freedesktop .desktop file. */
@Immutable
data class DesktopApp(
    /** Desktop file id, e.g. "org.gnome.Nautilus.desktop". Unique across the scan. */
    val id: String,
    val name: String,
    val genericName: String?,
    val comment: String?,
    val keywords: List<String>,
    val categories: List<String>,
    val icon: String?,
    /** Raw Exec value after string unescaping; field codes are expanded at launch time. */
    val exec: String,
    val terminal: Boolean,
    val workingDirectory: String?,
    /** Absolute path of the .desktop file. */
    val filePath: String,
    /** StartupWMClass, used to match open windows to this app. */
    val startupWmClass: String? = null,
)

@Serializable
enum class ThemeMode(val displayName: String) { DARK("Koyu"), LIGHT("Açık") }

/** How much the interface moves. REDUCED keeps only short fades. */
@Serializable
enum class MotionLevel(val displayName: String) { REDUCED("Az"), STANDARD("Normal"), RICH("Bol") }

@Serializable
enum class ViewMode(val displayName: String) { HOME("Uygulamalar"), LIBRARY("Kütüphane") }

/** Persisted user preferences. Every field has a default so older files keep loading. */
@Immutable
@Serializable
data class LauncherSettings(
    val theme: ThemeMode = ThemeMode.DARK,
    val iconSize: Int = 72,
    val columns: Int = 7,
    val rows: Int = 4,
    /** 0 = clear glass, 1 = frosted / opaque glass. */
    val glassIntensity: Float = 0.55f,
    val blurRadius: Int = 48,
    val wallpaperPath: String? = null,
    val favorites: List<String> = emptyList(),
    /**
     * Apps shown on the home pages, in order. Null until the first scan picks the starting
     * system apps; everything else stays in the Library and search until the user adds it.
     */
    val homeApps: List<String>? = null,
    val showWidgets: Boolean = true,
    val showSuggestions: Boolean = true,
    val hideOnLaunch: Boolean = true,
    val hideOnFocusLoss: Boolean = true,
    val defaultView: ViewMode = ViewMode.HOME,
    val motion: MotionLevel = MotionLevel.RICH,
    val assistantEnabled: Boolean = true,
    /** Keeps Tini's model in memory between questions, so it is read from disk only once. */
    val tiniKeepLoaded: Boolean = true,
    /** Looks for new releases on GitHub and installs them; a .deb install asks for the password. */
    val autoUpdate: Boolean = true,
    /** Background of the screen locker (swaylock, i3lock), "#RRGGBB". */
    val lockColor: String = DEFAULT_LOCK_COLOR,
    /** Ring and typing highlight of swaylock's indicator, "#RRGGBB". */
    val lockAccent: String = DEFAULT_LOCK_ACCENT,
    /** Show the launcher wallpaper behind the locker instead of a flat color, when it can. */
    val lockUseWallpaper: Boolean = false,
    /** The ring that reacts to typing; off shows only the background. */
    val lockShowIndicator: Boolean = true,
    val lockShowFailedAttempts: Boolean = true,
    /** Enter on an empty password does nothing instead of counting as a wrong attempt. */
    val lockIgnoreEmptyPassword: Boolean = true,
    /**
     * Code mode is on. Theme, wallpaper and home page above stay the user's own while it is, so
     * leaving the mode only clears this flag.
     */
    val codeMode: Boolean = false,
    /** Search providers the user turned off, and those that start off which they turned on. */
    val searchOff: List<String> = emptyList(),
    val searchOn: List<String> = emptyList(),
    /** Provider ids in the order their results are shown; the ones missing here follow. */
    val searchOrder: List<String> = emptyList(),
    /** Files, recent files and what other apps offer stay out of the search. */
    val searchPrivate: Boolean = false,
    /** Look for files in the whole home folder instead of only Documents, Downloads and the like. */
    val searchWholeHome: Boolean = true,
) {
    fun sanitized(): LauncherSettings = copy(
        iconSize = iconSize.coerceIn(MIN_ICON, MAX_ICON),
        columns = columns.coerceIn(4, 10),
        rows = rows.coerceIn(2, 7),
        glassIntensity = glassIntensity.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0.55f,
        blurRadius = blurRadius.coerceIn(0, 120),
        favorites = favorites.distinct().take(MAX_FAVORITES),
        homeApps = homeApps?.distinct()?.take(MAX_HOME_APPS),
        searchOff = searchOff.distinct().take(MAX_SEARCH_PROVIDERS),
        searchOn = searchOn.distinct().take(MAX_SEARCH_PROVIDERS),
        searchOrder = searchOrder.distinct().take(MAX_SEARCH_PROVIDERS),
        lockColor = normalizeHexColor(lockColor) ?: DEFAULT_LOCK_COLOR,
        lockAccent = normalizeHexColor(lockAccent) ?: DEFAULT_LOCK_ACCENT,
    )

    /** Every screen locker option back at its default. */
    fun withDefaultLockLook(): LauncherSettings = withLockLookOf(LauncherSettings())

    /** The locker's look taken from [d], everything else kept. */
    fun withLockLookOf(d: LauncherSettings): LauncherSettings {
        return copy(
            lockColor = d.lockColor,
            lockAccent = d.lockAccent,
            lockUseWallpaper = d.lockUseWallpaper,
            lockShowIndicator = d.lockShowIndicator,
            lockShowFailedAttempts = d.lockShowFailedAttempts,
            lockIgnoreEmptyPassword = d.lockIgnoreEmptyPassword,
        )
    }

    companion object {
        const val MIN_ICON = 48
        const val MAX_ICON = 112
        const val MAX_FAVORITES = 14
        const val MAX_HOME_APPS = 400
        const val MAX_SEARCH_PROVIDERS = 200
        /** How many apps a fresh home page starts with. */
        const val STARTING_HOME_APPS = 5
        const val DEFAULT_LOCK_COLOR = "#1B1D2A"
        const val DEFAULT_LOCK_ACCENT = "#0A84FF"
    }
}

@Immutable
data class BatteryStatus(val percent: Int, val charging: Boolean)

@Immutable
data class MediaInfo(
    val player: String,
    val title: String,
    val artist: String,
    val playing: Boolean,
)

/** A freedesktop main category with its Turkish title, used by the App Library. */
enum class AppCategory(val title: String, val keys: Set<String>) {
    INTERNET("İnternet", setOf("Network", "WebBrowser", "Email", "Chat", "InstantMessaging", "P2P")),
    OFFICE("Ofis", setOf("Office", "WordProcessor", "Spreadsheet", "Presentation", "Calendar", "ContactManagement")),
    GRAPHICS("Grafik", setOf("Graphics", "Photography", "2DGraphics", "3DGraphics", "RasterGraphics", "VectorGraphics")),
    MEDIA("Ses ve Video", setOf("AudioVideo", "Audio", "Video", "Player", "Music", "Recorder")),
    DEVELOPMENT("Geliştirme", setOf("Development", "IDE", "TextEditor", "Debugger", "WebDevelopment")),
    GAMES("Oyunlar", setOf("Game")),
    EDUCATION("Eğitim ve Bilim", setOf("Education", "Science", "Math")),
    SYSTEM("Sistem", setOf("System", "Settings", "Monitor", "TerminalEmulator", "PackageManager", "FileManager", "DesktopSettings", "HardwareSettings")),
    UTILITIES("Araçlar", setOf("Utility", "Accessories", "Archiving", "Calculator", "Clock", "Viewer")),
    OTHER("Diğer", emptySet());

    companion object {
        /** First matching category in declaration order; OTHER when nothing matches. */
        fun of(app: DesktopApp): AppCategory =
            entries.firstOrNull { c -> c != OTHER && app.categories.any { it in c.keys } } ?: OTHER
    }
}

/** "#abc", "abc", "#aabbcc" or "aabbcc" as "#AABBCC"; null for anything else. */
fun normalizeHexColor(raw: String?): String? {
    val hex = raw?.trim()?.removePrefix("#") ?: return null
    if (hex.isEmpty() || hex.any { it !in '0'..'9' && it.lowercaseChar() !in 'a'..'f' }) return null
    return when (hex.length) {
        3 -> "#" + hex.map { "$it$it" }.joinToString("").uppercase()
        6 -> "#" + hex.uppercase()
        else -> null
    }
}
