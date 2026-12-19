package com.liquidglass.launcher.model

import kotlinx.serialization.Serializable

@Serializable
enum class GlassThemeMode(val displayName: String) {
    AUTO_WALLPAPER("Otomatik"),
    DARK_GLASS("Koyu Cam"),
    LIGHT_GLASS("Açık Cam"),
}

/** Where the glass gets the image it refracts. */
@Serializable
enum class BackdropSource(val displayName: String) {
    SYSTEM_WALLPAPER("Sistem Duvar Kağıdı"),
    LIQUID_AURORA("Liquid Aurora"),
}
