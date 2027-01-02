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
    PHOTO("Fotoğraf", "Galerinden seçtiğin bir resim; dokununca değiştirirsin"),
    COUNTDOWN("Geri Sayım", "Seçtiğin güne kaç gün kaldığı"),
    PHONE_STATE("Telefon Durumu", "Depolama ve bellek; dokununca depolama ayarı açılır"),
    PEOPLE("Kişiler", "Sık aradıkların; dokununca numarayla telefon uygulaması açılır"),
    SUGGESTIONS("Öneriler", "Bu saatlerde en çok açtığın uygulamalar"),
    TODO("Yapılacaklar", "Dokununca işaretlenen bir liste"),
    HABITS("Alışkanlıklar", "Her gün yapacakların; kaç gündür aksatmadığın"),
    TIMETABLE("Ders Programı", "Günün dersleri; şu anki ders ve kalan süre"),
    MARKS("Not Ortalaması", "Derslerinin ortalaması; geçmek için kaç alman gerektiği"),
    SCREEN_TIME("Ekran Süresi", "Bugün telefona ne kadar baktığın ve en çok hangi uygulamalara"),
    CARDS("Kelime Kartları", "Ezberleyeceklerin; bildiklerin giderek daha seyrek sorulur"),
    TODAY("Bugün", "Dersin, yarına kadar işlerin, alarmın ve geri sayımların bir arada"),
    STUDY("Çalışma", "Süre tutar; bitene kadar dikkat dağıtan uygulamalar önce sorar"),
    TIMERS("Zamanlayıcı", "5, 10, 25 dakika… tek dokunuşta saat uygulamasında"),
    CONTROLS("Kontroller", "Fener, titreşim, Wi-Fi, ses, ekranı kilitleme ve daha fazlası"),
    ;

    /** Has something of its own behind it; the others only have buttons. */
    val opens: Boolean get() = this != MEDIA && this != SUGGESTIONS && this != CONTROLS && this != TIMERS && this != STUDY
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
        /** What a note says, what is on a list ([TodoList]), what a countdown is for, or which photo it is. */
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

    /**
     * Two or more [widgets] in one place, swiped through; [shown] is the one in front. Each of them has
     * the stack's size; where they lie themselves means nothing.
     */
    @Immutable
    @Serializable
    @SerialName("widget_stack")
    data class WidgetStack(
        override val id: String,
        val widgets: List<HomeItem>,
        override val x: Int = 0,
        override val y: Int = 0,
        override val spanX: Int = 2,
        override val spanY: Int = 2,
        val shown: Int = 0,
    ) : HomeItem {
        /** Null only when a damaged store left the stack empty. */
        val front: HomeItem? get() = widgets.getOrNull(shown) ?: widgets.firstOrNull()
        override fun moveTo(x: Int, y: Int): HomeItem = copy(x = x, y = y)

        companion object {
            const val MAX = 6
        }
    }
}

val HomeItem.isWidget: Boolean
    get() = this is HomeItem.BuiltInWidget || this is HomeItem.AndroidWidget || this is HomeItem.WidgetStack

/** The single widgets this item consists of; none for icons. */
val HomeItem.singleWidgets: List<HomeItem>
    get() = when (this) {
        is HomeItem.WidgetStack -> widgets
        is HomeItem.BuiltInWidget, is HomeItem.AndroidWidget -> listOf(this)
        else -> emptyList()
    }

/** A widget over that many cells, with everything stacked in it; an icon stays as it is. */
fun HomeItem.withSpan(spanX: Int, spanY: Int): HomeItem = when (this) {
    is HomeItem.BuiltInWidget -> copy(spanX = spanX, spanY = spanY)
    is HomeItem.AndroidWidget -> copy(spanX = spanX, spanY = spanY)
    is HomeItem.WidgetStack -> copy(spanX = spanX, spanY = spanY, widgets = widgets.map { it.withSpan(spanX, spanY) })
    else -> this
}

/** App keys referenced by this item (folders reference several). */
val HomeItem.appKeys: List<String>
    get() = when (this) {
        is HomeItem.App -> listOf(appKey)
        is HomeItem.Folder -> folder.appKeys
        else -> emptyList()
    }
