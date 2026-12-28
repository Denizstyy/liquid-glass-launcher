package com.liquidglass.launcher.data.search

import android.provider.Settings
import com.liquidglass.launcher.data.apps.AppSearchEngine

/**
 * Settings pages search can open. [action] is Android's intent for the page, or null for the
 * launcher's own settings. [words] are further names people use for it.
 */
enum class PhoneSetting(val title: String, val action: String?, words: String) {
    LAUNCHER("Liquid Glass ayarları", null, "launcher,başlatıcı,cam,tema,simge,ikon,kilit ekranı,ayarlar"),
    WIFI("Wi-Fi", Settings.ACTION_WIFI_SETTINGS, "wifi,kablosuz,internet,ağ"),
    BLUETOOTH("Bluetooth", Settings.ACTION_BLUETOOTH_SETTINGS, "kulaklık"),
    MOBILE_DATA("Mobil ağ", Settings.ACTION_WIRELESS_SETTINGS, "mobil veri,internet,hotspot,vpn"),
    AIRPLANE("Uçak modu", Settings.ACTION_AIRPLANE_MODE_SETTINGS, "uçuş modu"),
    NFC("NFC", Settings.ACTION_NFC_SETTINGS, "temassız"),
    LOCATION("Konum", Settings.ACTION_LOCATION_SOURCE_SETTINGS, "gps"),
    DISPLAY("Ekran", Settings.ACTION_DISPLAY_SETTINGS, "parlaklık,karanlık mod,yazı boyutu,ekran zaman aşımı"),
    SOUND("Ses ve titreşim", Settings.ACTION_SOUND_SETTINGS, "zil sesi,titreşim,sessiz"),
    BATTERY("Pil", android.content.Intent.ACTION_POWER_USAGE_SUMMARY, "batarya,şarj,güç"),
    STORAGE("Depolama", Settings.ACTION_INTERNAL_STORAGE_SETTINGS, "hafıza,bellek,yer"),
    APPS("Uygulamalar", Settings.ACTION_APPLICATION_SETTINGS, "izinler"),
    SECURITY("Güvenlik", Settings.ACTION_SECURITY_SETTINGS, "parmak izi,pin,şifre,ekran kilidi,yüz tanıma"),
    PRIVACY("Gizlilik", Settings.ACTION_PRIVACY_SETTINGS, "izinler"),
    ACCESSIBILITY("Erişilebilirlik", Settings.ACTION_ACCESSIBILITY_SETTINGS, "büyütme,talkback"),
    LANGUAGE("Dil", Settings.ACTION_LOCALE_SETTINGS, "türkçe,language"),
    KEYBOARD("Klavye", Settings.ACTION_INPUT_METHOD_SETTINGS, "yazım,giriş yöntemi"),
    DATE("Tarih ve saat", Settings.ACTION_DATE_SETTINGS, "saat dilimi"),
    ACCOUNTS("Hesaplar", Settings.ACTION_SYNC_SETTINGS, "google hesabı,senkronizasyon,eşitleme"),
    ABOUT("Telefon hakkında", Settings.ACTION_DEVICE_INFO_SETTINGS, "sürüm,android sürümü,model"),
    DEVELOPER("Geliştirici seçenekleri", Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS, "usb hata ayıklama,adb"),
    ALL("Telefon ayarları", Settings.ACTION_SETTINGS, "ayarlar,sistem"),
    ;

    private val names = (listOf(title) + words.split(',')).map(AppSearchEngine::normalize)

    companion object {
        private const val MAX_RESULTS = 3

        fun search(query: String): List<PhoneSetting> = searchNames(entries, query, MAX_RESULTS) { it.names }
    }
}

/** Higher is better, 0 for no match. Only starts of names and words count: a page is not worth a loose guess. */
private fun score(names: List<String>, q: String): Int = names.mapIndexed { i, name ->
    val base = if (i == 0) 10 else 0
    when {
        name == q -> base + 30
        name.startsWith(q) -> base + 20
        name.split(' ').any { it.startsWith(q) } -> base + 10
        else -> 0
    }
}.max()

/** The best [limit] of [all] for [query]; the first of an entry's names is its title. */
internal fun <T> searchNames(all: List<T>, query: String, limit: Int, names: (T) -> List<String>): List<T> {
    // "wifi ayarları" and "wifi" mean the same page.
    val whole = AppSearchEngine.normalize(query)
    val q = whole.replace(Regex("(?<=\\S) ayar(lar)?i?$"), "")
    if (q.length < 2) return emptyList()
    return all.map { it to maxOf(score(names(it), q), score(names(it), whole)) }.filter { it.second > 0 }
        .sortedByDescending { it.second }.take(limit).map { it.first }
}
