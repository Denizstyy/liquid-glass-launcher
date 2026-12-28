package com.liquidglass.launcher.model

import kotlinx.serialization.Serializable

/** When the glass is drawn without blur, refraction, sheen and grain, which is less work for the phone. */
@Serializable
enum class PlainGlass(val displayName: String) {
    IN_BATTERY_SAVER("Pil tasarrufunda"),
    ALWAYS("Her zaman"),
    NEVER("Kapalı"),
}
