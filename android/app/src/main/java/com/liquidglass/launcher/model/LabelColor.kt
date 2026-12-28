package com.liquidglass.launcher.model

import kotlinx.serialization.Serializable

/** Colour of the names under the icons, which lie on the wallpaper itself. */
@Serializable
enum class LabelColor(val displayName: String) {
    AUTO("Otomatik"),
    LIGHT("Beyaz"),
    DARK("Siyah"),
}
