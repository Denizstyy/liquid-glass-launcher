package com.liquidglass.launcher.model

import kotlinx.serialization.Serializable

/** How an icon tells that its app has notifications. */
@Serializable
enum class BadgeStyle(val displayName: String) {
    NUMBER("Sayı"),
    DOT("Nokta"),
}
