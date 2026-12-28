package com.liquidglass.launcher.model

import kotlinx.serialization.Serializable

/** Where a web search goes; what is typed replaces %s in [url]. */
@Serializable
enum class WebEngine(val displayName: String, val url: String?) {
    /** Whatever app the phone has for it. */
    PHONE("Telefonunki", null),
    GOOGLE("Google", "https://www.google.com/search?q=%s"),
    DUCKDUCKGO("DuckDuckGo", "https://duckduckgo.com/?q=%s"),
    YANDEX("Yandex", "https://yandex.com.tr/search/?text=%s"),
}
