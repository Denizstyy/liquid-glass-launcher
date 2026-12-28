package com.liquidglass.launcher.model

import kotlin.math.abs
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
    ;

    companion object {
        /** The one that looks most like "#RRGGBB" [hex]: hues are compared, and what has next to none is grey. */
        fun nearest(hex: String): AccentColor? {
            val rgb = normalizeHexColor(hex)?.drop(1)?.toInt(16) ?: return null
            val hue = hue(rgb) ?: return GRAPHITE
            return entries.filter { it.hex != null && it != GRAPHITE }.minBy { accent ->
                val apart = abs(hue(accent.hex!!.drop(1).toInt(16))!! - hue)
                minOf(apart, 360 - apart)
            }
        }

        /** 0 to 360; null when [rgb] is too grey or too dark to have one. */
        private fun hue(rgb: Int): Float? {
            val r = rgb shr 16 and 0xFF
            val g = rgb shr 8 and 0xFF
            val b = rgb and 0xFF
            val top = maxOf(r, g, b)
            val spread = (top - minOf(r, g, b)).toFloat()
            if (top < 40 || spread / top < 0.2f) return null
            val sixth = when (top) {
                r -> (g - b) / spread
                g -> 2 + (b - r) / spread
                else -> 4 + (r - g) / spread
            }
            return (sixth * 60 + 360) % 360
        }
    }
}
