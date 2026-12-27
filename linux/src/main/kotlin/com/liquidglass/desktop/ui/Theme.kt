package com.liquidglass.desktop.ui

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.IntSize
import com.liquidglass.desktop.desktop.IconResolver
import com.liquidglass.desktop.model.LauncherSettings
import com.liquidglass.desktop.model.ThemeMode
import com.liquidglass.desktop.system.WallpaperImages

@Immutable
data class GlassPalette(
    val dark: Boolean,
    val content: Color,
    val secondary: Color,
    val tint: Color,
    val rimStrong: Color,
    val rimWeak: Color,
    val highlight: Color,
    val scrim: Color,
    val accent: Color,
    val selection: Color,
) {
    companion object {
        fun of(mode: ThemeMode): GlassPalette = when (mode) {
            ThemeMode.DARK -> GlassPalette(
                dark = true,
                content = Color(0xFFF7F8FA),
                secondary = Color(0xB3EBEEF5),
                tint = Color(0xFF14161C),
                rimStrong = Color(0x8CFFFFFF),
                rimWeak = Color(0x14FFFFFF),
                highlight = Color(0x2EFFFFFF),
                scrim = Color(0x59000000),
                accent = Color(0xFF5EA8FF),
                selection = Color(0x335EA8FF),
            )
            ThemeMode.LIGHT -> GlassPalette(
                dark = false,
                content = Color(0xFF111318),
                secondary = Color(0xA6202430),
                tint = Color(0xFFF6F7FB),
                rimStrong = Color(0xE6FFFFFF),
                rimWeak = Color(0x33FFFFFF),
                highlight = Color(0x66FFFFFF),
                scrim = Color(0x1AFFFFFF),
                accent = Color(0xFF0A6CFF),
                selection = Color(0x260A6CFF),
            )
        }

        /** The palette on the screen now: the user's theme, or code mode's own colours over it. */
        fun of(settings: LauncherSettings): GlassPalette = if (settings.codeMode) CODE else of(settings.theme)

        val CODE = GlassPalette(
            dark = true,
            content = Color(0xFFF7F8FA),
            secondary = Color(0xB3E4E7FA),
            tint = Color(0xFF12142C),
            rimStrong = Color(0x80FFFFFF),
            rimWeak = Color(0x14FFFFFF),
            highlight = Color(0x1FFFFFFF),
            scrim = Color.Transparent,
            accent = Color(0xFF8F7DF2),
            selection = Color(0x338F7DF2),
        )
    }
}

val LocalPalette = staticCompositionLocalOf { GlassPalette.of(ThemeMode.DARK) }
val LocalGlassIntensity = compositionLocalOf { 0.55f }
val LocalWallpaper = compositionLocalOf<WallpaperImages?> { null }
val LocalRootSize = compositionLocalOf { IntSize.Zero }

/** Where this window's origin sits inside [LocalRootSize], in pixels (non-zero for shell panels). */
val LocalWindowOrigin = compositionLocalOf { androidx.compose.ui.geometry.Offset.Zero }
val LocalIconResolver = staticCompositionLocalOf<IconResolver?> { null }
