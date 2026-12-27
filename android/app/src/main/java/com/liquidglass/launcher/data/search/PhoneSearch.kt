package com.liquidglass.launcher.data.search

import android.provider.Settings
import androidx.compose.runtime.Immutable
import com.liquidglass.launcher.model.LauncherSettings
import com.liquidglass.search.Answer
import com.liquidglass.search.Money
import com.liquidglass.search.QuickAnswer
import com.liquidglass.search.Symbols
import com.liquidglass.tini.Words

/** What the search finds besides applications. */
@Immutable
sealed interface PhoneHit {
    /** Tapping copies [Answer.copy]. */
    data class Result(val answer: Answer) : PhoneHit

    /** A page of the phone's settings; [action] opens it, null opens the launcher's own. */
    data class Page(val title: String, val action: String?) : PhoneHit

    data class Emoji(val symbol: String, val name: String) : PhoneHit

    /** Offers to turn on exchange rates, which need the internet. */
    data object TurnOnCurrency : PhoneHit
}

/** The [hits] for [query]; an older query's are never opened with Enter. */
@Immutable
data class PhoneHits(val query: String = "", val hits: List<PhoneHit> = emptyList())

object PhoneSearch {
    private const val MAX_PAGES = 3
    private const val MAX_SYMBOLS = 12

    /**
     * Everything that needs no waiting; cheap enough for each letter on a background thread.
     * [canDraw] tells whether this phone has a picture for a symbol; older ones lack newer emoji.
     */
    fun quick(query: String, settings: LauncherSettings, canDraw: (String) -> Boolean = { true }): List<PhoneHit> {
        if (query.isBlank()) return emptyList()
        return buildList {
            if (settings.searchAnswers) QuickAnswer.of(query)?.let { add(PhoneHit.Result(it)) }
            if (!settings.searchCurrency && Money.parse(query) != null) add(PhoneHit.TurnOnCurrency)
            if (settings.searchPages) addAll(pages(query))
            if (settings.searchEmoji) Symbols.search(query, 3 * MAX_SYMBOLS).filter { canDraw(it.symbol) }.take(MAX_SYMBOLS).mapTo(this) { PhoneHit.Emoji(it.symbol, it.name) }
        }
    }

    private class Source(val title: String, val words: String, val action: String?)

    private val PAGES = listOf(
        Source("Wi-Fi", "wifi kablosuz ağ internet wireless", Settings.ACTION_WIFI_SETTINGS),
        Source("Bluetooth", "kulaklık cihaz eşleştir", Settings.ACTION_BLUETOOTH_SETTINGS),
        Source("Ağ ve İnternet", "mobil veri sim uçak modu hotspot vpn network", Settings.ACTION_WIRELESS_SETTINGS),
        Source("Ekran", "parlaklık koyu tema yazı boyutu zaman aşımı display brightness", Settings.ACTION_DISPLAY_SETTINGS),
        Source("Ses", "titreşim zil sesi medya sound volume", Settings.ACTION_SOUND_SETTINGS),
        Source("Pil", "batarya güç tasarrufu battery power", android.content.Intent.ACTION_POWER_USAGE_SUMMARY),
        Source("Depolama", "bellek yer alan disk storage", Settings.ACTION_INTERNAL_STORAGE_SETTINGS),
        Source("Uygulamalar", "izin varsayılan kaldır apps", Settings.ACTION_APPLICATION_SETTINGS),
        Source("Konum", "gps location", Settings.ACTION_LOCATION_SOURCE_SETTINGS),
        Source("Güvenlik", "ekran kilidi parmak izi şifre pin security", Settings.ACTION_SECURITY_SETTINGS),
        Source("Gizlilik", "kamera mikrofon izinleri privacy", Settings.ACTION_PRIVACY_SETTINGS),
        Source("Hesaplar", "google eşitleme account sync", Settings.ACTION_SYNC_SETTINGS),
        Source("Dil", "sistem dili language", Settings.ACTION_LOCALE_SETTINGS),
        Source("Klavye", "yazım giriş yöntemi keyboard input", Settings.ACTION_INPUT_METHOD_SETTINGS),
        Source("Tarih ve Saat", "saat dilimi zaman date time", Settings.ACTION_DATE_SETTINGS),
        Source("Erişilebilirlik", "talkback büyütme accessibility", Settings.ACTION_ACCESSIBILITY_SETTINGS),
        Source("NFC", "temassız ödeme", Settings.ACTION_NFC_SETTINGS),
        Source("Yazdırma", "yazıcı printer", Settings.ACTION_PRINT_SETTINGS),
        Source("Telefon Hakkında", "sürüm model cihaz bilgisi about", Settings.ACTION_DEVICE_INFO_SETTINGS),
        Source("Sistem Ayarları", "ayarlar settings", Settings.ACTION_SETTINGS),
        Source("Liquid Glass Ayarları", "ayarlar başlatıcı tema cam kilit ekranı güncelleme yedekleme settings", null),
    )

    /** Every word of [query] has to begin a word of the page; pages named so come first. */
    private fun pages(query: String): List<PhoneHit.Page> {
        val parts = Words.fold(query).split(' ').filter { it.isNotEmpty() }
        if (parts.joinToString("").length < 2) return emptyList()
        return PAGES.mapNotNull { page ->
            val title = Words.fold(page.title).split(' ')
            val words = Words.fold(page.words).split(' ')
            when {
                Words.fold(page.title) == parts.joinToString(" ") || words.first() == parts.singleOrNull() -> page to 3
                parts.all { p -> title.any { it.startsWith(p) } } -> page to 2
                parts.all { p -> p.length > 2 && (title + words).any { it.startsWith(p) } } -> page to 1
                else -> null
            }
        }.sortedByDescending { it.second }.take(MAX_PAGES).map { (page, _) -> PhoneHit.Page(page.title, page.action) }
    }
}
