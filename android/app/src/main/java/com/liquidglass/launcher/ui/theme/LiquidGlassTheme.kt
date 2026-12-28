package com.liquidglass.launcher.ui.theme

import com.liquidglass.launcher.data.LocalCarefulStart
import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.liquidglass.launcher.model.AccentColor
import com.liquidglass.launcher.model.GlassThemeMode
import com.liquidglass.launcher.model.hexColorArgb
import com.liquidglass.launcher.model.LabelColor
import com.liquidglass.launcher.model.LauncherSettings
import com.liquidglass.launcher.model.PlainGlass
import com.liquidglass.launcher.ui.widgets.rememberBatterySaver

/** Resolved glass appearance for the current settings and wallpaper. */
@Immutable
data class GlassStyle(
    val isLight: Boolean,
    val tint: Color,
    val content: Color,
    val secondaryContent: Color,
    val blurRadius: Dp,
    val refraction: Float,
    val glassAlpha: Float,
    val rimIntensity: Float,
    val enableNoise: Boolean,
    /** One even layer instead of blur, refraction, sheen and grain. */
    val plain: Boolean = false,
    /** Home screen label color (drawn directly on the wallpaper). */
    val labelColor: Color,
    val labelShadow: Color,
    /** The same for the names of icons, where the user has a say. */
    val iconLabelColor: Color = labelColor,
    val iconLabelShadow: Color = labelShadow,
    val iconLabelScale: Float = 1f,
    /** Dark status bar icons when true. */
    val lightSystemBars: Boolean,
    val accent: Color,
) {
    companion object {
        val Default = GlassStyle(
            isLight = false,
            tint = GlassColors.DarkTint,
            content = GlassColors.Snow,
            secondaryContent = GlassColors.SnowSecondary,
            blurRadius = 28.dp,
            refraction = 0.55f,
            glassAlpha = 0.4f,
            rimIntensity = 0.7f,
            enableNoise = true,
            labelColor = GlassColors.White,
            labelShadow = GlassColors.LabelShadow,
            lightSystemBars = false,
            accent = GlassColors.SystemBlue,
        )
    }
}

val LocalGlassStyle = staticCompositionLocalOf { GlassStyle.Default }

fun resolveGlassStyle(settings: LauncherSettings, palette: WallpaperPalette, accent: Color = GlassColors.SystemBlue, plain: Boolean = false): GlassStyle {
    val light = when (settings.themeMode) {
        GlassThemeMode.AUTO_WALLPAPER -> palette.isLight
        GlassThemeMode.DARK_GLASS -> false
        GlassThemeMode.LIGHT_GLASS -> true
    }
    // Labels sit directly on the wallpaper: only switch to dark text on very bright wallpapers.
    val veryLightWallpaper = settings.themeMode != GlassThemeMode.DARK_GLASS && palette.luminance > 0.72f
    val darkNames = when (settings.labelColor) {
        LabelColor.AUTO -> veryLightWallpaper
        LabelColor.LIGHT -> false
        LabelColor.DARK -> true
    }
    return GlassStyle(
        isLight = light,
        tint = if (light) GlassColors.LightTint else GlassColors.DarkTint,
        content = if (light) GlassColors.Ink else GlassColors.Snow,
        secondaryContent = if (light) GlassColors.InkSecondary else GlassColors.SnowSecondary,
        blurRadius = (8f + settings.blurIntensity * 36f).dp,
        refraction = settings.refractionStrength,
        glassAlpha = settings.glassAlpha,
        rimIntensity = settings.rimIntensity,
        enableNoise = settings.enableNoise && !plain,
        plain = plain,
        labelColor = if (veryLightWallpaper) GlassColors.Ink else GlassColors.White,
        labelShadow = if (veryLightWallpaper) Color(0x55FFFFFF) else GlassColors.LabelShadow,
        iconLabelColor = if (darkNames) GlassColors.Ink else GlassColors.White,
        iconLabelShadow = if (darkNames) Color(0x55FFFFFF) else GlassColors.LabelShadow,
        iconLabelScale = settings.labelScale,
        lightSystemBars = palette.isTopLight && settings.themeMode != GlassThemeMode.DARK_GLASS,
        accent = accent,
    )
}

/** Android 12 and later make a palette from the wallpaper; the launcher's blue stands in before that. */
@Composable
private fun accentOf(chosen: AccentColor): Color {
    val hex = chosen.hex
    return when {
        hex != null -> Color(hexColorArgb(hex, GlassColors.SystemBlue.toArgb()))
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> colorResource(android.R.color.system_accent1_500)
        else -> GlassColors.SystemBlue
    }
}

@Composable
fun LiquidGlassTheme(
    settings: LauncherSettings,
    palette: WallpaperPalette,
    /** Null: the colour chosen in [settings]. */
    accent: Color? = null,
    content: @Composable () -> Unit,
) {
    val plain = LocalCarefulStart.current || when (settings.plainGlass) {
        PlainGlass.ALWAYS -> true
        PlainGlass.NEVER -> false
        PlainGlass.IN_BATTERY_SAVER -> rememberBatterySaver()
    }
    val shownAccent = accent ?: accentOf(settings.accentColor)
    val style = remember(settings, palette, shownAccent, plain) { resolveGlassStyle(settings, palette, shownAccent, plain) }
    // A new scheme redraws every text under it, so it is made only when its colours change.
    val colors = remember(style.isLight, style.accent) {
        if (style.isLight) {
            lightColorScheme(
                primary = style.accent,
                onPrimary = Color.White,
                surface = GlassColors.LightTint,
                onSurface = GlassColors.Ink,
                background = Color.Transparent,
                onBackground = GlassColors.Ink,
            )
        } else {
            darkColorScheme(
                primary = style.accent,
                onPrimary = Color.White,
                surface = GlassColors.DarkTint,
                onSurface = GlassColors.Snow,
                background = Color.Transparent,
                onBackground = GlassColors.Snow,
            )
        }
    }
    MaterialTheme(colorScheme = colors, typography = LauncherTypography) {
        CompositionLocalProvider(LocalGlassStyle provides style, content = content)
    }
}
