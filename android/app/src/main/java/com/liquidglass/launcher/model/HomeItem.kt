package com.liquidglass.launcher.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class BuiltInWidgetType(val displayName: String, val description: String) {
    CLOCK_DATE("Saat & Tarih", "Büyük saat, tarih ve gün"),
    BATTERY_SEARCH("Pil & Hızlı Arama", "Pil durumu ve Spotlight kısayolu"),
    MEDIA("Şimdi Çalıyor", "Çalan müzik ve oynatma kontrolleri"),
    CALENDAR("Takvim", "İçinde bulunduğun ay; dokununca takvim açılır"),
    WORLD_CLOCK("Dünya Saati", "Dört şehirde saat; dokununca şehirleri seçersin"),
    NOTE("Not", "Ana ekranda duran bir not; dokununca yazarsın"),
    COUNTDOWN("Geri Sayım", "Seçtiğin güne kaç gün kaldığı"),
    PHONE_STATE("Telefon Durumu", "Depolama ve bellek; dokununca depolama ayarı açılır"),
}

/**
 * Something placed on a home page cell grid (or in the dock, where [x] is the slot index).
 * Positions are top-left cells; spans are in cells.
 */
@Serializable
sealed interface HomeItem {
    val id: String
    val x: Int
    val y: Int
    val spanX: Int
    val spanY: Int

    fun moveTo(x: Int, y: Int): HomeItem

    @Immutable
    @Serializable
    @SerialName("app")
    data class App(
        override val id: String,
        val appKey: String,
        override val x: Int = 0,
        override val y: Int = 0,
    ) : HomeItem {
        override val spanX: Int get() = 1
        override val spanY: Int get() = 1
        override fun moveTo(x: Int, y: Int): HomeItem = copy(x = x, y = y)
    }

    /**
     * One thing inside an app, such as a web page or a chat, that the app offered for the home screen.
     * Android keeps its icon and what it opens for as long as it is pinned; see AppShortcuts.
     */
    @Immutable
    @Serializable
    @SerialName("shortcut")
    data class Shortcut(
        override val id: String,
        val packageName: String,
        val shortcutId: String,
        val label: String,
        override val x: Int = 0,
        override val y: Int = 0,
    ) : HomeItem {
        override val spanX: Int get() = 1
        override val spanY: Int get() = 1
        override fun moveTo(x: Int, y: Int): HomeItem = copy(x = x, y = y)
    }

    @Immutable
    @Serializable
    @SerialName("folder")
    data class Folder(
        override val id: String,
        val folder: FolderItem,
        override val x: Int = 0,
        override val y: Int = 0,
        /** Two cells wide and high, with its apps open to a tap; never in the dock. */
        val big: Boolean = false,
    ) : HomeItem {
        override val spanX: Int get() = if (big) 2 else 1
        override val spanY: Int get() = spanX
        override fun moveTo(x: Int, y: Int): HomeItem = copy(x = x, y = y)
    }

    @Immutable
    @Serializable
    @SerialName("builtin_widget")
    data class BuiltInWidget(
        override val id: String,
        @SerialName("widgetType")
        val type: BuiltInWidgetType,
        override val x: Int = 0,
        override val y: Int = 0,
        override val spanX: Int = 4,
        override val spanY: Int = 2,
        /** What a note says, or what a countdown is for. */
        val text: String = "",
        /** The day of a countdown, counted from 1970. */
        val day: Long? = null,
    ) : HomeItem {
        override fun moveTo(x: Int, y: Int): HomeItem = copy(x = x, y = y)

        companion object {
            const val MAX_NOTE = 1000
            const val MAX_TITLE = 40
        }
    }

    @Immutable
    @Serializable
    @SerialName("android_widget")
    data class AndroidWidget(
        override val id: String,
        val appWidgetId: Int,
        val provider: String,
        override val x: Int = 0,
        override val y: Int = 0,
        override val spanX: Int = 2,
        override val spanY: Int = 2,
    ) : HomeItem {
        override fun moveTo(x: Int, y: Int): HomeItem = copy(x = x, y = y)
    }
}

val HomeItem.isWidget: Boolean
    get() = this is HomeItem.BuiltInWidget || this is HomeItem.AndroidWidget

/** App keys referenced by this item (folders reference several). */
val HomeItem.appKeys: List<String>
    get() = when (this) {
        is HomeItem.App -> listOf(appKey)
        is HomeItem.Folder -> folder.appKeys
        else -> emptyList()
    }
