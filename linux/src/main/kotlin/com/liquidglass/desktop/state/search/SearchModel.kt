package com.liquidglass.desktop.state.search

import androidx.compose.runtime.Immutable
import com.liquidglass.desktop.model.DesktopApp
import com.liquidglass.desktop.model.LauncherSettings
import com.liquidglass.search.Answer
import java.io.File

/** One line of the search results. [key] is unique within a search. */
@Immutable
sealed interface SearchHit {
    val key: String

    data class App(val app: DesktopApp) : SearchHit {
        override val key get() = "app:" + app.id
    }

    /** Opening it copies [Answer.copy]. */
    data class Result(val answer: Answer, val source: String) : SearchHit {
        override val key get() = "$source:result"
    }

    data class Page(val page: SettingsPage) : SearchHit {
        override val key get() = "page:" + page.id
    }

    data class FileHit(val file: File, val folder: Boolean, val recent: Boolean = false, val inside: Boolean = false) : SearchHit {
        override val key get() = "file:" + file.path
    }

    data class Emoji(val symbol: String, val name: String) : SearchHit {
        override val key get() = "emoji:$symbol"
    }

    /** From another application, over D-Bus. */
    data class External(val provider: ExternalProvider, val id: String, val name: String, val description: String?, val icon: String?, val clipboard: String?) : SearchHit {
        override val key get() = "ext:${provider.desktopId}:$id"
    }

    /** Offers to turn on a provider that starts off. */
    data class TurnOn(val id: String, val text: String, val detail: String) : SearchHit {
        override val key get() = "on:$id"
    }
}

/** A provider's results; [app] is the application behind it, when there is one. */
@Immutable
data class SearchGroup(val id: String, val title: String, val hits: List<SearchHit>, val app: DesktopApp? = null, val external: ExternalProvider? = null)

/** A line in Settings › Arama. */
@Immutable
data class SearchProvider(val id: String, val title: String, val detail: String, val startsOn: Boolean = true, val private: Boolean = false, val app: DesktopApp? = null, val external: ExternalProvider? = null)

object Providers {
    const val ANSWERS = "answers"
    const val CURRENCY = "currency"
    const val APPS = "apps"
    const val PAGES = "settings"
    const val FILES = "files"
    const val RECENT = "recent"
    const val CONTENT = "content"
    const val EMOJI = "emoji"

    /** In the order they are shown until the user changes it. */
    val builtIn = listOf(
        SearchProvider(ANSWERS, "Hesap ve birim çevirme", "25*48, sin(45), 0xFF, 50 km in miles"),
        SearchProvider(CURRENCY, "Kur çevirme", "100 usd to try. İnternet kullanır: günlük kur Avrupa Merkez Bankası'ndan indirilir", startsOn = false),
        SearchProvider(APPS, "Uygulamalar", "Ad, açıklama, anahtar kelime ve komut adı"),
        SearchProvider(PAGES, "Sistem ayarları", "Wi-Fi, Bluetooth, ses, ekran…"),
        SearchProvider(RECENT, "Son kullanılan dosyalar", "Sistemde dosya geçmişi kapalıysa gösterilmez", private = true),
        SearchProvider(FILES, "Dosya ve klasörler", "Adına göre; gizli dosyalar ve parola kasaları aranmaz", private = true),
        SearchProvider(CONTENT, "Dosyaların içi", "Sistemin dosya dizini çalışıyorsa metin, PDF ve belgelerin içinde arar", private = true),
        SearchProvider(EMOJI, "Emoji ve semboller", "Seçince panoya kopyalanır"),
    )

    /** Providers in the user's order; new ones keep their usual place at the end. */
    fun ordered(all: List<SearchProvider>, order: List<String>): List<SearchProvider> {
        val place = order.withIndex().associate { it.value to it.index }
        return all.withIndex().sortedWith(compareBy({ place[it.value.id] ?: Int.MAX_VALUE }, { it.index })).map { it.value }
    }

    fun isOn(provider: SearchProvider, settings: LauncherSettings): Boolean =
        !(provider.private && settings.searchPrivate) && isChosen(provider, settings)

    /** What the switch in Settings shows; private mode does not change it. */
    fun isChosen(provider: SearchProvider, settings: LauncherSettings): Boolean =
        if (provider.startsOn) provider.id !in settings.searchOff else provider.id in settings.searchOn

    fun choose(provider: SearchProvider, on: Boolean, settings: LauncherSettings): LauncherSettings = when {
        provider.startsOn -> settings.copy(searchOff = if (on) settings.searchOff - provider.id else settings.searchOff + provider.id)
        else -> settings.copy(searchOn = if (on) settings.searchOn + provider.id else settings.searchOn - provider.id)
    }

    fun move(all: List<SearchProvider>, id: String, by: Int, settings: LauncherSettings): LauncherSettings {
        val ids = ordered(all, settings.searchOrder).map { it.id }.toMutableList()
        val from = ids.indexOf(id)
        val to = from + by
        if (from < 0 || to !in ids.indices) return settings
        ids.add(to, ids.removeAt(from))
        return settings.copy(searchOrder = ids)
    }

    /**
     * [found] by provider, as the groups on the screen. Applications may fill the [rows] the
     * screen has room for; the others get a share of it, so that none pushes the rest away.
     */
    fun groups(all: List<SearchProvider>, order: List<String>, found: Map<String, List<SearchHit>>, rows: Int): List<SearchGroup> {
        val share = (rows / 3).coerceIn(3, 8)
        val seen = HashSet<String>()
        return ordered(all, order).mapNotNull { provider ->
            val hits = found[provider.id].orEmpty().filter { seen.add(it.key) }.take(if (provider.id == APPS) rows.coerceAtLeast(5) else share)
            if (hits.isEmpty()) null else SearchGroup(provider.id, provider.title, hits, provider.app, provider.external)
        }
    }
}
