package com.liquidglass.launcher.model

import android.content.pm.ApplicationInfo
import android.os.Build
import kotlinx.serialization.Serializable

/** App Library categories, ordered the way they are shown. */
@Serializable
enum class AppCategory(val displayName: String) {
    SOCIAL("Sosyal"),
    GAMES("Oyunlar"),
    PRODUCTIVITY("Üretkenlik"),
    UTILITIES("Araçlar"),
    MEDIA("Medya & Eğlence"),
    OTHER("Diğer"),
    ;

    companion object {
        fun named(name: String?): AppCategory? = entries.firstOrNull { it.name == name }
    }
}

/**
 * Maps an app to an [AppCategory]. The manifest category declared by the developer wins;
 * otherwise package / label keywords are used. Pure function, safe on any dispatcher.
 */
object AppCategoryClassifier {

    private val socialKeywords = listOf(
        "whatsapp", "telegram", "instagram", "facebook", "twitter", "snapchat", "tiktok", "musically",
        "discord", "messenger", "linkedin", "reddit", "signal", "viber", "skype", "wechat", "line.android",
        "threads", "mastodon", "bluesky", "messaging", "mms", "sms", "contacts", "dialer", "phone",
        "zoom", "teams", "slack", "bip", "pinterest", "tumblr", "clubhouse",
    )
    private val gameKeywords = listOf(
        "game", "games", "unity3d", "supercell", "king.", "rovio", "gameloft", "miniclip", "mojang",
        "roblox", "epicgames", "activision", "ea.gp", "zynga", "playrix", "pubg", "tencent.ig", "chess",
        "puzzle", "arcade", "candy", "clash", "minecraft", "garena", "nintendo",
    )
    private val productivityKeywords = listOf(
        "docs", "office", "sheets", "slides", "drive", "notes", "keep", "calendar", "mail", "gmail",
        "outlook", "todo", "tasks", "notion", "evernote", "pdf", "word", "excel", "powerpoint", "onenote",
        "trello", "asana", "dropbox", "onedrive", "scanner", "translate", "dictionary", "banking", "bank",
        "wallet", "finance", "authenticator", "authy", "1password", "bitwarden", "lastpass", "docusign",
    )
    private val mediaKeywords = listOf(
        "music", "video", "youtube", "spotify", "netflix", "player", "camera", "gallery", "photos",
        "radio", "podcast", "tv", "twitch", "prime", "disney", "hbo", "deezer", "soundcloud", "shazam",
        "vlc", "mxtech", "fmradio", "audible", "kindle", "reader", "news", "imdb", "exxen", "blutv",
        "snapseed", "lightroom", "picsart", "capcut", "imageeditor",
    )
    private val utilityKeywords = listOf(
        "settings", "calculator", "clock", "deskclock", "files", "filemanager", "documentsui", "weather",
        "compass", "flashlight", "torch", "browser", "chrome", "firefox", "opera", "brave", "maps",
        "navigation", "waze", "vpn", "recorder", "keyboard", "inputmethod", "vending", "store", "launcher",
        "battery", "cleaner", "backup", "security", "antivirus", "wifi", "bluetooth", "measure", "qr",
        "barcode", "health", "fitness", "assistant", "googlequicksearchbox", "search", "uber", "taxi",
    )

    fun classify(packageName: String, label: String, applicationInfo: ApplicationInfo?): AppCategory {
        val declared = applicationInfo?.let { fromManifest(it) }
        if (declared != null) return declared
        val haystack = (packageName + " " + label).lowercase()
        return when {
            gameKeywords.any { haystack.contains(it) } -> AppCategory.GAMES
            socialKeywords.any { haystack.contains(it) } -> AppCategory.SOCIAL
            mediaKeywords.any { haystack.contains(it) } -> AppCategory.MEDIA
            productivityKeywords.any { haystack.contains(it) } -> AppCategory.PRODUCTIVITY
            utilityKeywords.any { haystack.contains(it) } -> AppCategory.UTILITIES
            else -> AppCategory.OTHER
        }
    }

    @Suppress("DEPRECATION")
    private fun fromManifest(info: ApplicationInfo): AppCategory? {
        if (info.flags and ApplicationInfo.FLAG_IS_GAME != 0) return AppCategory.GAMES
        return when (info.category) {
            ApplicationInfo.CATEGORY_GAME -> AppCategory.GAMES
            ApplicationInfo.CATEGORY_SOCIAL -> AppCategory.SOCIAL
            ApplicationInfo.CATEGORY_AUDIO,
            ApplicationInfo.CATEGORY_VIDEO,
            ApplicationInfo.CATEGORY_IMAGE,
            ApplicationInfo.CATEGORY_NEWS -> AppCategory.MEDIA
            ApplicationInfo.CATEGORY_PRODUCTIVITY -> AppCategory.PRODUCTIVITY
            ApplicationInfo.CATEGORY_MAPS -> AppCategory.UTILITIES
            else -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                info.category == ApplicationInfo.CATEGORY_ACCESSIBILITY
            ) {
                AppCategory.UTILITIES
            } else {
                null
            }
        }
    }
}
