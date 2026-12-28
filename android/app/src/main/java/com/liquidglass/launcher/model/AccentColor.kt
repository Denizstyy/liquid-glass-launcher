package com.liquidglass.launcher.model

import kotlinx.serialization.Serializable

/** Colour of buttons, switched-on controls and highlights; white can be read on each of them. */
@Serializable
enum class AccentColor(val displayName: String, /** "#RRGGBB", or null for the colour Android takes from the wallpaper. */ val hex: String?) {
    BLUE("Mavi", "#0A84FF"),
    TEAL("Turkuaz", "#0C8599"),
    GREEN("Yeşil", "#2B8A3E"),
    ORANGE("Turuncu", "#D9620A"),
    RED("Kırmızı", "#E03131"),
    PINK("Pembe", "#D6336C"),
    PURPLE("Mor", "#8250DF"),
    GRAPHITE("Gri", "#6B7280"),
    WALLPAPER("Duvar kağıdından", null),
}
