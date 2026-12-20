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
    val showLabels: Boolean = true,
    val iconPackPackage: String? = null,
    val themeMode: GlassThemeMode = GlassThemeMode.AUTO_WALLPAPER,
    val backdropSource: BackdropSource = BackdropSource.SYSTEM_WALLPAPER,
    val enableNoise: Boolean = true,
    val wallpaperPermissionAsked: Boolean = false,
    /** Red count bubbles on icons; needs notification access. */
    val notificationBadges: Boolean = true,
    /** Liquid Glass layer shown above the system keyguard after the screen turns off. */
    val lockScreenEnabled: Boolean = false,
    val lockShowNotifications: Boolean = true,
    val lockShowMedia: Boolean = true,
    val lockClockStyle: LockClockStyle = LockClockStyle.THIN,
    /** How much the interface animates. */
    val motionLevel: MotionLevel = MotionLevel.RICH,
    /** Claude assistant entry points (Spotlight row, sparkle button). */
    val assistantEnabled: Boolean = true,
) {
    /** Clamps values that may come from an older or corrupted store. */
    fun sanitized(): LauncherSettings = copy(
        blurIntensity = blurIntensity.finiteOr(0.6f).coerceIn(0f, 1f),
        refractionStrength = refractionStrength.finiteOr(0.55f).coerceIn(0f, 1f),
        glassAlpha = glassAlpha.finiteOr(0.4f).coerceIn(0f, 1f),
        rimIntensity = rimIntensity.finiteOr(0.7f).coerceIn(0f, 1f),
        iconScale = iconScale.finiteOr(1f).coerceIn(MIN_ICON_SCALE, MAX_ICON_SCALE),
        iconPackPackage = iconPackPackage?.takeIf { it.isNotBlank() },
    )

    companion object {
        const val MIN_ICON_SCALE = 0.8f
        const val MAX_ICON_SCALE = 1.15f
    }
}

/** Animation richness; REDUCED also applies when the system turns animations off. */
@Serializable
enum class MotionLevel(val displayName: String) {
    REDUCED("Az"),
    STANDARD("Normal"),
    RICH("Bol"),
}

/** Weight of the large lock screen clock. */
@Serializable
enum class LockClockStyle(val displayName: String) {
    THIN("İnce"),
    REGULAR("Normal"),
    BOLD("Kalın"),
}

private fun Float.finiteOr(fallback: Float): Float = if (isNaN() || isInfinite()) fallback else this
