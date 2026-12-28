package com.liquidglass.launcher.model

import kotlinx.serialization.Serializable

/** How one home page gives way to the next. */
@Serializable
enum class PageTransition(val displayName: String) {
    SLIDE("Kaydır"),
    CUBE("Küp"),
    DEPTH("Derinlik"),
    FADE("Solma"),
}
