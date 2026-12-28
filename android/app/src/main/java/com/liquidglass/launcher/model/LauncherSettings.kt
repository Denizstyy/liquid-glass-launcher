package com.liquidglass.launcher.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

@Immutable
@Serializable
data class LauncherSettings(
    /** 0..1, mapped to a blur radius. */
    val blurIntensity: Float = 0.6f,
    /** 0..1, lens refraction at the glass bezel. */
    val refractionStrength: Float = 0.55f,
    /** 0..1, opacity of the glass tint. */
    val glassAlpha: Float = 0.4f,
    /** 0..1, specular rim brightness. */
    val rimIntensity: Float = 0.7f,
    val gridPreset: GridPreset = GridPreset.GRID_4X6,
    /** Multiplier on the base 60dp icon. */
    val iconScale: Float = 1f,
    /** Outline every icon and folder tile is cut to. */
    val iconShape: IconShape = IconShape.SQUIRCLE,
    /** What the icons are painted with. */
    val iconLook: IconLook = IconLook.COLOR,
    val showLabels: Boolean = true,
    /** Size of the names under the icons, over the phone's own font size. */
    val labelScale: Float = 1f,
    val labelColor: LabelColor = LabelColor.AUTO,
    val iconPackPackage: String? = null,
    val dockStyle: DockStyle = DockStyle.FLOATING,
    /** Like [iconScale], for the icons in the dock. */
    val dockIconScale: Float = 1f,
    /** Names of the [WorldCity]s on world clock widgets. */
    val worldCities: List<String> = WorldCity.DEFAULT,
    val swipeDown: SwipeDownAction = SwipeDownAction.SEARCH,
    /** Swiping up on a home page opens the App Library. */
    val swipeUpLibrary: Boolean = true,
    /** Keys of apps kept out of the App Library, search and Tini. */
    val hiddenApps: List<String> = emptyList(),
    /** Keys of apps that the launcher opens only for whoever can unlock the phone. */
    val lockedApps: List<String> = emptyList(),
    val focusMode: FocusMode = FocusMode.OFF,
    /** When the time of the study widget is over, in milliseconds since 1970; until then [focusApps] ask as in the focus mode. */
    val studyUntil: Long = 0,
    /** Minutes worked with the study widget, by day since 1970: see [StudyTime]. */
    val studied: Map<Long, Int> = emptyMap(),
    /** Keys of the apps that distract: see [FocusMode]. */
    val focusApps: List<String> = emptyList(),
    /** Minutes a day after which the launcher asks before it opens an app, by app key. */
    val appLimits: Map<String, Int> = emptyMap(),
    /** Keys of the apps whose notifications say nothing on the lock screen, whatever the others do. */
    val lockPrivateApps: List<String> = emptyList(),
    /** Names the user gave to apps, by key. */
    val appNames: Map<String, String> = emptyMap(),
    /** Icons picked for single apps, by app key: see OwnIcon. */
    val appIcons: Map<String, String> = emptyMap(),
    /** [AppCategory] names the user put apps in, by app key. */
    val appCategories: Map<String, String> = emptyMap(),
    /** Nothing on the home screen can be moved or removed by touch. */
    val lockLayout: Boolean = false,
    /** Puts a newly installed app on the home screen. */
    val addNewApps: Boolean = false,
    /** Tells in the evening what the to-do lists want done by the next day. */
    val remindTodos: Boolean = false,
    val lessonReminders: LessonReminders = LessonReminders.OFF,
    /** Lets the home and lock screens turn with a phone; tablets always turn. */
    val autoRotate: Boolean = false,
    val accentColor: AccentColor = AccentColor.BLUE,
    val themeMode: GlassThemeMode = GlassThemeMode.AUTO_WALLPAPER,
    val backdropSource: BackdropSource = BackdropSource.SYSTEM_WALLPAPER,
    val enableNoise: Boolean = true,
    val plainGlass: PlainGlass = PlainGlass.IN_BATTERY_SAVER,
    val wallpaperPermissionAsked: Boolean = false,
    /** Red count bubbles on icons; needs notification access. */
    val notificationBadges: Boolean = true,
    val badgeStyle: BadgeStyle = BadgeStyle.NUMBER,
    /** Double tap on an empty spot of the home screen locks the phone; needs the accessibility service. */
    val doubleTapLock: Boolean = false,
    /** What a double tap does while [doubleTapLock] is off; read it through [onDoubleTap]. */
    val doubleTap: DoubleTapAction = DoubleTapAction.NONE,
    /** Liquid Glass layer shown above the system keyguard after the screen turns off. */
    val lockScreenEnabled: Boolean = false,
    val lockShowNotifications: Boolean = true,
    /** How much of a notification can be read on the lock screen. Not part of its look: resetting that must not reveal anything. */
    val lockNotificationPrivacy: LockNotificationPrivacy = LockNotificationPrivacy.FULL,
    val lockShowMedia: Boolean = true,
    val lockClockStyle: LockClockStyle = LockClockStyle.THIN,
    val lockClockFont: LockClockFont = LockClockFont.SYSTEM,
    val lockClockSize: LockClockSize = LockClockSize.MEDIUM,
    val lockClockLayout: LockClockLayout = LockClockLayout.INLINE,
    /** "#RRGGBB" of the clock and the date. */
    val lockClockColor: String = DEFAULT_LOCK_CLOCK_COLOR,
    /** "#RRGGBB" washed over the wallpaper behind the lock screen, or null for none. */
    val lockTint: String? = null,
    /** 0..1, how much the wallpaper is darkened so the text stays legible. */
    val lockDim: Float = DEFAULT_LOCK_DIM,
    val lockShowDate: Boolean = true,
    /** Charging and next-alarm chips under the clock. */
    val lockShowInfoChips: Boolean = true,
    /** The lesson of the timetable widget and how much of the to-do lists is due, among those chips. Read by whoever holds the phone, so it is asked for. */
    val lockShowToday: Boolean = false,
    /** Torch and camera buttons at the bottom. */
    val lockShowShortcuts: Boolean = true,
    /** A short line under the clock (owner contact, a motto); blank for none. */
    val lockMessage: String = "",
    /** How much the interface animates. */
    val motionLevel: MotionLevel = MotionLevel.RICH,
    val pageTransition: PageTransition = PageTransition.SLIDE,
    /** Claude assistant entry points (Spotlight row, sparkle button). */
    val assistantEnabled: Boolean = true,
    /** Keeps Tini's model in memory once loaded and loads it soon after start (about 1.5 GB of RAM). */
    val tiniKeepLoaded: Boolean = true,
    /** Checks GitHub for new releases and downloads them on Wi-Fi; installing always asks. */
    val autoUpdate: Boolean = true,
    /** Sums and unit conversions worked out in search. */
    val searchAnswers: Boolean = true,
    /** Pages of the phone's settings among the search results. */
    val searchPhoneSettings: Boolean = true,
    /** What apps offer in the menu of their icon, such as "Yeni sekme". */
    val searchShortcuts: Boolean = true,
    /** The apps opened last, shown before anything is typed in search. Off forgets them. */
    val searchRecents: Boolean = true,
    /** "Search the web" and "search the store" under the results. */
    val searchWeb: Boolean = true,
    val webEngine: WebEngine = WebEngine.PHONE,
    /** Short vibrations when something is held, picked up or snaps into place. */
    val haptics: Boolean = true,
    /** The launcher paints another of its wallpapers each day. */
    val dailyWallpaper: Boolean = false,
    /** Code mode covers the home screen; the layout and every other setting stay as they are under it. */
    val codeMode: Boolean = false,
) {
    /** The lock has a switch of its own since 1.11, so it goes first. */
    val onDoubleTap: DoubleTapAction get() = if (doubleTapLock) DoubleTapAction.LOCK else doubleTap

    fun withDoubleTap(action: DoubleTapAction): LauncherSettings =
        copy(doubleTapLock = action == DoubleTapAction.LOCK, doubleTap = if (action == DoubleTapAction.LOCK) DoubleTapAction.NONE else action)

    /** Clamps values that may come from an older or corrupted store. */
    fun sanitized(): LauncherSettings = copy(
        blurIntensity = blurIntensity.finiteOr(0.6f).coerceIn(0f, 1f),
        refractionStrength = refractionStrength.finiteOr(0.55f).coerceIn(0f, 1f),
        glassAlpha = glassAlpha.finiteOr(0.4f).coerceIn(0f, 1f),
        rimIntensity = rimIntensity.finiteOr(0.7f).coerceIn(0f, 1f),
        iconScale = iconScale.finiteOr(1f).coerceIn(MIN_ICON_SCALE, MAX_ICON_SCALE),
        labelScale = labelScale.finiteOr(1f).coerceIn(MIN_LABEL_SCALE, MAX_LABEL_SCALE),
        dockIconScale = dockIconScale.finiteOr(1f).coerceIn(MIN_ICON_SCALE, MAX_ICON_SCALE),
        worldCities = WorldCity.of(worldCities).map { it.name },
        hiddenApps = hiddenApps.distinct(),
        lockedApps = lockedApps.distinct(),
        focusApps = focusApps.distinct(),
        lockPrivateApps = lockPrivateApps.distinct(),
        appLimits = appLimits.filterValues { it in 1..24 * 60 },
        appNames = appNames.mapValues { it.value.trim().take(MAX_APP_NAME) }.filterValues { it.isNotEmpty() },
        appCategories = appCategories.filterValues { AppCategory.named(it) != null },
        iconPackPackage = iconPackPackage?.takeIf { it.isNotBlank() },
        lockClockColor = normalizeHexColor(lockClockColor) ?: DEFAULT_LOCK_CLOCK_COLOR,
        lockTint = normalizeHexColor(lockTint),
        lockDim = lockDim.finiteOr(DEFAULT_LOCK_DIM).coerceIn(0f, MAX_LOCK_DIM),
        lockMessage = cleanLockMessage(lockMessage),
    )

    /** Every lock screen look option back at its default; enabling and permissions are kept. */
    fun withDefaultLockLook(): LauncherSettings = withLockLookOf(LauncherSettings())

    /** The lock screen's look taken from [d], everything else kept. */
    fun withLockLookOf(d: LauncherSettings): LauncherSettings {
        return copy(
            lockShowNotifications = d.lockShowNotifications,
            lockShowMedia = d.lockShowMedia,
            lockClockStyle = d.lockClockStyle,
            lockClockFont = d.lockClockFont,
            lockClockSize = d.lockClockSize,
            lockClockLayout = d.lockClockLayout,
            lockClockColor = d.lockClockColor,
            lockTint = d.lockTint,
            lockDim = d.lockDim,
            lockShowDate = d.lockShowDate,
            lockShowInfoChips = d.lockShowInfoChips,
            lockShowToday = d.lockShowToday,
            lockShowShortcuts = d.lockShowShortcuts,
            lockMessage = d.lockMessage,
        )
    }

    /** Every home screen look option back at its default; layout, apps and permissions are kept. */
    fun withDefaultHomeLook(): LauncherSettings = withHomeLookOf(LauncherSettings())

    /** The home screen's look taken from [d], everything else kept. */
    fun withHomeLookOf(d: LauncherSettings): LauncherSettings {
        return copy(
            blurIntensity = d.blurIntensity,
            refractionStrength = d.refractionStrength,
            glassAlpha = d.glassAlpha,
            rimIntensity = d.rimIntensity,
            iconScale = d.iconScale,
            iconShape = d.iconShape,
            iconLook = d.iconLook,
            showLabels = d.showLabels,
            labelScale = d.labelScale,
            labelColor = d.labelColor,
            dockStyle = d.dockStyle,
            dockIconScale = d.dockIconScale,
            accentColor = d.accentColor,
            themeMode = d.themeMode,
            backdropSource = d.backdropSource,
            enableNoise = d.enableNoise,
            plainGlass = d.plainGlass,
            notificationBadges = d.notificationBadges,
            badgeStyle = d.badgeStyle,
            motionLevel = d.motionLevel,
            pageTransition = d.pageTransition,
        )
    }

    companion object {
        const val MAX_APP_NAME = 40
        const val MIN_ICON_SCALE = 0.8f
        const val MAX_ICON_SCALE = 1.15f
        const val MIN_LABEL_SCALE = 0.8f
        const val MAX_LABEL_SCALE = 1.4f
        const val DEFAULT_LOCK_CLOCK_COLOR = "#FFFFFF"
        const val DEFAULT_LOCK_DIM = 0.3f
        const val MAX_LOCK_DIM = 0.85f
        const val MAX_LOCK_MESSAGE = 80

        /** The lock screen text as it is stored. */
        fun cleanLockMessage(text: String): String = text.replace(Regex("\\s+"), " ").trim().take(MAX_LOCK_MESSAGE)
    }
}

/** Outline of app icons and folder tiles; the paths are in ui/glass/IconShapes.kt. */
@Serializable
enum class IconShape(val displayName: String) {
    SQUIRCLE("Yumuşak"),
    CIRCLE("Yuvarlak"),
    SQUARE("Kare"),
    TEARDROP("Damla"),
}

@Serializable
enum class IconLook(val displayName: String) {
    COLOR("Renkli"),
    DARK("Koyu"),
    CLEAR("Saydam"),
    TINTED("Tonlu"),
}

/** What the dock stands on. */
@Serializable
enum class DockStyle(val displayName: String) {
    FLOATING("Yüzen"),
    WIDE("Tam genişlik"),
    CLEAR("Zeminsiz"),
}

/** Animation richness; REDUCED also applies when the system turns animations off. */
@Serializable
enum class MotionLevel(val displayName: String) {
    REDUCED("Az"),
    STANDARD("Normal"),
    RICH("Bol"),
}

@Serializable
enum class LockNotificationPrivacy(val displayName: String) {
    FULL("Tam"),
    HIDDEN("İçerik gizli"),
    COUNT("Yalnızca sayı"),
}

/** Weight of the large lock screen clock. */
@Serializable
enum class LockClockStyle(val displayName: String) {
    THIN("İnce"),
    REGULAR("Normal"),
    BOLD("Kalın"),
}

/** Typeface of the lock screen clock. */
@Serializable
enum class LockClockFont(val displayName: String) {
    SYSTEM("Sistem"),
    SERIF("Klasik"),
    MONO("Dijital"),
    CURSIVE("El yazısı"),
}

@Serializable
enum class LockClockSize(val displayName: String, val sp: Int) {
    SMALL("Küçük", 80),
    MEDIUM("Orta", 104),
    LARGE("Büyük", 128),
}

/** INLINE shows 09:41 on one line; STACKED puts the hours above the minutes. */
@Serializable
enum class LockClockLayout(val displayName: String) {
    INLINE("Yan yana"),
    STACKED("Alt alta"),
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

/** ARGB int of a "#RRGGBB" string (opaque); [fallback] when it is not one. */
fun hexColorArgb(raw: String?, fallback: Int): Int =
    normalizeHexColor(raw)?.let { (0xFF000000 or it.substring(1).toLong(16)).toInt() } ?: fallback

private fun Float.finiteOr(fallback: Float): Float = if (isNaN() || isInfinite()) fallback else this

/** What two quick taps on an empty spot of the home screen do. */
@Serializable
enum class DoubleTapAction(val displayName: String) {
    NONE("Kapalı"),
    LOCK("Kilitle"),
    TORCH("Fener"),
    TINI("Tini"),
}

/** What pulling a home page down does. */
@Serializable
enum class SwipeDownAction(val displayName: String) {
    SEARCH("Arama"),
    NOTIFICATIONS("Bildirimler"),
    NONE("Kapalı"),
}
