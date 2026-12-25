package com.liquidglass.desktop.ai

import com.liquidglass.tini.TiniDevice
import com.liquidglass.tini.Words

/** Tini on the Linux desktop: what it says about itself, and the words for the looks it can change here. */
object DesktopTini : TiniDevice() {
    override val prompt = """
        Sen Tini'sin: kullanıcının Linux bilgisayarında yaşayan sıcak, zeki ve biraz şakacı bir arkadaş.
        Kurallar:
        - Doğru ve doğal Türkçe konuş, 'sen' de. En fazla iki üç kısa cümle yaz.
        - Önce kullanıcının son mesajını anla, yalnızca ona cevap ver.
        - "... aç" derse open_app aracını kullan. Masaüstünün ya da kilit ekranının görünümünü değiştirmek isterse customize aracını kullan. Bunun dışında araç kullanma.
        - Bilgi sorusuna doğrudan cevap ver. Emin değilsen emin olmadığını söyle, uydurma.
        - Üzgün ya da dertliyse önce onu anladığını söyle, sonra ne olduğunu sor.
        Örnekler:
        Kullanıcı: İtalya'nın başkenti neresi? Tini: İtalya'nın başkenti Roma.
        Kullanıcı: Teşekkürler! Tini: Rica ederim, ne zaman istersen buradayım! 😊
        Kullanıcı: Çok yorgunum. Tini: Zor bir gün olmuş gibi, kendine biraz zaman ayır. Seni en çok ne yordu?
    """.trimIndent()

    override val lookTool = "customize_desktop"
    override val lookToolText = "Masaüstünün görünümünü (tema, cam, simgeler, ızgara, animasyonlar) ve duvar kâğıdını değiştirir, kaydeder."
    override val openAppText = "Bilgisayarda kurulu bir uygulamayı adıyla açar (örnek: Firefox, Dosyalar, Ayarlar, Terminal)."

    override val cannotDo =
        "Bunu ben yapamıyorum. Uygulama açabilir, alarm ve hatırlatıcı kurabilir, sesi, parlaklığı, Wi-Fi'ı ve müziği yönetebilir, " +
            "masaüstünü, duvar kâğıdını ve ekran kilidini özelleştirebilir, seninle sohbet edebilirim."
    override val notOnline =
        "Tamamen bilgisayarında çalıştığım ve internete bağlanmadığım için hava, kur, haber gibi güncel bilgilere bakamıyorum. " +
            "İstersen tarayıcıda aratayım."
    override val here = "Bilgisayarında"
    override fun lookChanged(summary: String) = "Masaüstünü değiştirdim: $summary. Beğenmezsen \"geri al\" de."
    override fun lockChanged(summary: String) = "Ekran kilidini değiştirdim: $summary. Beğenmezsen \"geri al\" de."
    override val lookSame = "Masaüstün zaten böyle görünüyor."
    override val lockSame = "Ekran kilidin zaten böyle görünüyor."

    private val LOOK = Regex(
        "masaustu\\w* (.* )?(yap|boya|degistir|ozellestir|guzellestir|renklendir|sifirla|olsun|koyu|acik)|ana ?ekran|baslatici|duvar kag|arka ?plan|wallpaper|" +
            "\\btema(yi|mi|sini|y[ia] )?\\b|\\bcam(i|in|imsi|lari)?\\b|bulanik|seffaf|\\b(simge|ikon)|\\bizgara|\\bsutun|\\bsatir sayi|\\b\\d satir|" +
            "animasyon|\\bwidget|arac kart|sik kullanilan|(koyu|acik|karanlik) (mod|tema|gorunum)",
    )

    override fun aboutLook(folded: String): Boolean = LOOK.containsMatchIn(folded)

    private val WALLPAPER_WORDS = Regex("duvar|arka ?plan|wallpaper|renk|boya|rengi|tonu")

    override val lookWords = mapOf(
        "reset" to Regex("sifirla|varsayilan|eski hal|geri al|reset"),
        "theme" to Regex("\\b(tema|koyu|acik|karanlik|aydinlik|dark|light)"),
        "glass" to Regex("cam|buz|berrak|seffaf|saydam|opak|net"),
        "blur" to Regex("bulanik|net|blur"),
        "icon_size" to Regex("simge|ikon|buyu|kucu|boyut"),
        "columns" to Regex("izgara|sutun|duzen|kac uygulama|grid"),
        "rows" to Regex("izgara|satir|duzen|kac uygulama|grid"),
        "motion" to Regex("animasyon|hareket|hizli|yavas|sade|motion"),
        "show_widgets" to Regex("widget|arac|kart|saat|takvim"),
        "show_suggestions" to Regex("oneri|sik kullanilan"),
        "wallpaper_color" to WALLPAPER_WORDS,
        "wallpaper_color2" to Regex(WALLPAPER_WORDS.pattern + "|gecis|gradyan|gradient"),
    )

    /** Options that change how the locker works are offered only when the words are about them. */
    override val lockWords = mapOf(
        "reset" to Regex("sifirla|varsayilan|eski hal|geri al|reset"),
        "use_wallpaper" to Regex("duvar|resim|gorsel|foto"),
        "show_indicator" to Regex("halka|gosterge|sade"),
        "show_failed_attempts" to Regex("hatali|deneme|yanlis"),
        "ignore_empty_password" to Regex("bos |parola|sifre"),
    )

    private val COLUMNS = Regex("\\b(\\d{1,2}) sutun")
    private val ROWS = Regex("\\b(\\d{1,2}) satir")
    private val WIDGETS = Regex("\\bwidget|\\barac kart")
    private val SUGGESTIONS = Regex("\\boneri|\\bsik kullanilan")

    override fun spokenLook(text: String): Map<String, Any?> {
        val t = " " + Words.digits(Words.fold(text)) + " "
        val out = commonChoices(text)
        COLUMNS.find(t)?.let { out["columns"] = it.groupValues[1].toInt() }
        ROWS.find(t)?.let { out["rows"] = it.groupValues[1].toInt() }
        if (WIDGETS.containsMatchIn(t)) shown(t)?.let { out["show_widgets"] = it }
        if (SUGGESTIONS.containsMatchIn(t)) shown(t)?.let { out["show_suggestions"] = it }
        return out
    }

    override fun spokenLock(text: String): Map<String, Any?> {
        val t = " " + Words.fold(text) + " "
        val out = LinkedHashMap<String, Any?>()
        if (Regex("\\b(sifirla|varsayilan|eski hal)").containsMatchIn(t)) out["reset"] = true
        val ring = " halka" in t || " vurgu" in t
        // One colour: the background, unless it is the ring that was named.
        (Words.colors(text).firstOrNull() ?: Words.scene(text)?.main)?.let { out[if (ring) "accent_color" else "background_color"] = it }
        if (" duvar kag" in t) shown(t)?.let { out["use_wallpaper"] = it }
        if (ring && "accent_color" !in out) shown(t)?.let { out["show_indicator"] = it }
        if (" hatali" in t) shown(t)?.let { out["show_failed_attempts"] = it }
        return out
    }

    override val plainWords = Regex(
        "yap|yapsana|yapar|olsun|bir|lutfen|tini|ve|ile|benim|hadi|misin|renk\\w*|tonu\\w*|gec(ir|sin|en|is|isli)?|gradyan|degistir|boya|istiyorum|" +
            "masaustu\\w*|ana|ekran\\w*|kilit|kilid\\w*|duvar|kag\\w*|arka|plan\\w*|arkaplan\\w*|cam|tema\\w*|mod\\w*|gorunum\\w*|koyu|karanlik|acik|aydinlik|" +
            "simge\\w*|ikon\\w*|buyu\\w*|kucu\\w*|animasyon\\w*|azalt|kapat|kis|artir|cogalt|bol|sifirla|varsayilan\\w*|eski|hal\\w*|don(dur)?|" +
            "halka\\w*|goster|gizle|gorunsun|gorunmesin|kaldir|widget\\w*|arac|kart\\w*|oneri\\w*|sik|kullanilan\\w*|hatali|deneme\\w*|" +
            "\\d{1,2}|izgara\\w*|sutun\\w*|satir\\w*|" + NUMBER_WORDS,
    )

    private const val NUMBER_WORDS = "dort|bes|alti|yedi|sekiz|dokuz|on|iki|uc"
}
