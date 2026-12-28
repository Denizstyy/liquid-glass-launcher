package com.liquidglass.launcher.ai

import com.liquidglass.tini.TiniDevice
import com.liquidglass.tini.Words

/** Tini on the phone: what it says about itself, and the words for the looks it can change here. */
object PhoneTini : TiniDevice() {
    override val prompt = """
        Sen Tini'sin: kullanıcının telefonunda yaşayan sıcak, zeki ve biraz şakacı bir arkadaş.
        Kurallar:
        - Doğru ve doğal Türkçe konuş, 'sen' de. En fazla iki üç kısa cümle yaz.
        - Önce kullanıcının son mesajını anla, yalnızca ona cevap ver.
        - "... aç" derse open_app aracını kullan. Telefonun ya da kilit ekranının görünümünü değiştirmek isterse customize aracını kullan. Bunun dışında araç kullanma.
        - Bilgi sorusuna doğrudan cevap ver. Emin değilsen emin olmadığını söyle, uydurma.
        - Üzgün ya da dertliyse önce onu anladığını söyle, sonra ne olduğunu sor.
        Örnekler:
        Kullanıcı: İtalya'nın başkenti neresi? Tini: İtalya'nın başkenti Roma.
        Kullanıcı: Teşekkürler! Tini: Rica ederim, ne zaman istersen buradayım! 😊
        Kullanıcı: Çok yorgunum. Tini: Zor bir gün olmuş gibi, kendine biraz zaman ayır. Seni en çok ne yordu?
    """.trimIndent()

    override val lookTool = "customize_phone"
    override val lookToolText = "Telefonun ana ekranının görünümünü (cam teması, simgeler, animasyonlar) ve duvar kâğıdını değiştirir, kaydeder."
    override val openAppText = "Telefonda kurulu bir uygulamayı adıyla açar (örnek: Kamera, WhatsApp, Ayarlar, Saat)."

    override val cannotDo =
        "Bunu ben yapamıyorum. Uygulama açabilir, alarm ve zamanlayıcı kurabilir, sesi, parlaklığı ve feneri ayarlayabilir, " +
            "ana ekranı, duvar kâğıdını ve kilit ekranını özelleştirebilir, seninle sohbet edebilirim."
    override val notOnline =
        "Tamamen telefonunda çalıştığım ve internete bağlanmadığım için hava, kur, haber gibi güncel bilgilere bakamıyorum. " +
            "İstersen tarayıcıda aratayım."
    override val here = "Telefonunda"
    override fun lookChanged(summary: String) = "Telefonunu değiştirdim: $summary. Beğenmezsen \"geri al\" de."
    override fun lockChanged(summary: String) = "Kilit ekranını değiştirdim: $summary. Beğenmezsen \"geri al\" de."
    override val lookSame = "Telefonun zaten böyle görünüyor."
    override val lockSame = "Kilit ekranın zaten böyle görünüyor."

    private val LOOK = Regex(
        "ana ?ekran|home screen|duvar kag|arka ?plan|wallpaper|\\btema(yi|mi|sini|y[ia] )?\\b|\\bcam(i|in|imsi|lari)?\\b|bulanik|seffaf|" +
            "\\b(simge|ikon)|\\bizgara|animasyon|vurgu reng|sayfa gecis|\\bdock|aurora|rozet|bildirim sayi|" +
            "telefon(u|umu)? (ozellestir|degistir|boya|guzellestir|duzenle|renklendir)|(koyu|acik|karanlik) (mod|tema|gorunum)",
    )

    override fun aboutLook(folded: String): Boolean = LOOK.containsMatchIn(folded)

    override val lookWords = mapOf(
        "reset" to Regex("sifirla|varsayilan|eski hal|geri al|reset"),
        "theme" to Regex("\\b(tema|koyu|acik|karanlik|aydinlik|dark|light|otomatik)"),
        "background" to Regex("aurora|arka ?plan|hareketli|canli|duvar kag|wallpaper"),
        "blur" to Regex("bulanik|net|buzlu|blur|cam"),
        "glass_opacity" to Regex("seffaf|saydam|opak|yogun|cam"),
        "grid" to Regex("izgara|sutun|satir|duzen|kac uygulama|grid"),
        "motion" to Regex("animasyon|hareket|hizli|yavas|sade|motion"),
        "badges" to Regex("bildirim|rozet|sayi|badge"),
        "grain" to Regex("doku|kumlu|grain|puruz"),
        "icon_shape" to Regex("(simge|ikon).*(sekil|sekli|yuvarlak|kare|damla|yumusak|kose)|(yuvarlak|kare|damla|yumusak).*(simge|ikon)"),
        "icon_look" to Regex("simge|ikon"),
        "accent" to Regex("vurgu"),
        "dock" to Regex("\\bdock"),
        "page_transition" to Regex("sayfa"),
        "plain_glass" to Regex("\\bsade|pil"),
        "show_labels" to Regex("\\bad(i|lari|lar)|isim|yazi|etiket|label"),
        "icon_size" to Regex("simge|ikon|buyu|kucu|boyut"),
        "refraction" to Regex("kirilma|cam|lens|refraction"),
        "shine" to Regex("parla|isilti|kenar|shine"),
        "wallpaper_color" to WALLPAPER_WORDS,
        "wallpaper_color2" to Regex(WALLPAPER_WORDS.pattern + "|gecis|gradyan|gradient"),
    )

    /** Options that change more than the look are offered only when the user's words are about them. */
    override val lockWords = mapOf(
        "reset" to Regex("sifirla|varsayilan|eski hal|geri al|reset"),
        "dim" to Regex("karart|koyu|karanlik|aydinlat|parlak|acik"),
        "show_date" to Regex("tarih"),
        "show_notifications" to Regex("bildirim"),
        "show_media" to Regex("muzik|medya|calan"),
        "show_status_chips" to Regex("sarj|pil|alarm|durum"),
        "show_shortcuts" to Regex("fener|kamera|kisayol|dugme"),
        "message" to Regex("yaz|mesaj|not "),
        "clock_weight" to Regex("saat|yazi|ince|kalin|sade|font"),
        "clock_font" to Regex("saat|yazi|font|klasik|dijital|sade"),
        "clock_size" to Regex("saat|buyu|kucu|boyut"),
        "clock_layout" to Regex("saat|alt alta|yan yana|tek satir|duzen"),
    )

    override fun spokenLook(text: String): Map<String, Any?> {
        val t = " " + Words.fold(text) + " "
        val out = commonChoices(text)
        Regex("\\b([456]) ?(x|carpi|e|a) ?([567])\\b").find(t)?.let { out["grid"] = "${it.groupValues[1]}x${it.groupValues[3]}" }
        named(ICON_SHAPES, t)?.let { out["icon_shape"] = it }
        named(ICON_LOOKS, t)?.let {
            out["icon_look"] = it
            // "simgeleri koyu yap" is about the icons, unless dark glass is asked for as well.
            if (!Regex("(koyu|karanlik) (cam|tema|mod|gorunum)").containsMatchIn(t)) out.remove("theme")
        }
        named(DOCKS, t)?.let { out["dock"] = it }
        named(TRANSITIONS, t)?.let { out["page_transition"] = it }
        if (Regex("\\bsade (bir )?cam").containsMatchIn(t)) out["plain_glass"] = if (shown(t) == false) "never" else "always"
        ACCENT.find(text)?.let { word ->
            // The colours said before the word are the wallpaper's: "duvar kağıdımı mavi, vurgu rengini mor yap".
            val before = text.substring(0, word.range.first)
            val after = text.substring(word.range.last + 1)
            out.remove("wallpaper_color")
            out.remove("wallpaper_color2")
            commonChoices(before).filterKeys { it.startsWith("wallpaper") }.let(out::putAll)
            val own = Words.colors(after).firstOrNull()
            when {
                own != null -> out["accent"] = own
                "duvar kag" in Words.fold(after) -> out["accent"] = "wallpaper"
                else -> Words.colors(before).lastOrNull()?.takeIf { "duvar kag" !in Words.fold(before) }?.let { out["accent"] = it }
            }
        }
        if (Regex("\\baurora").containsMatchIn(t) && shown(t) != false) out["background"] = "aurora"
        if (Regex("bildirim sayi|rozet").containsMatchIn(t)) shown(t)?.let { out["badges"] = it }
        if (Regex("(uygulama|simge) (ad|isim)").containsMatchIn(t)) {
            shown(t)?.let { out["show_labels"] = it }
        }
        return out
    }

    override fun spokenLock(text: String): Map<String, Any?> {
        val t = " " + Words.fold(text) + " "
        val out = LinkedHashMap<String, Any?>()
        if (RESET.containsMatchIn(t)) out["reset"] = true
        // One colour: the wallpaper's tint, unless it is the clock that was named.
        val scene = Words.scene(text)
        val color = Words.colors(text).firstOrNull()
        when {
            color != null -> if (" saat" in t) out["clock_color"] = Words.readable(color) else out["tint_color"] = color
            scene != null && " saat" in t -> out["clock_color"] = Words.readable(scene.main)
            // A whole scene: the clock gets a light shade of it.
            scene != null -> {
                out["tint_color"] = scene.main
                out["clock_color"] = Words.mix(scene.main, 0xFFFFFF, 0.7)
            }
        }
        when {
            "alt alta" in t -> out["clock_layout"] = "stacked"
            "tek satir" in t || "yan yana" in t -> out["clock_layout"] = "inline"
        }
        if (" saat" in t) {
            when {
                Regex("\\bbuyu").containsMatchIn(t) -> out["clock_size"] = "large"
                Regex("\\bkucu").containsMatchIn(t) -> out["clock_size"] = "small"
            }
        }
        for ((key, words) in PARTS) if (words.containsMatchIn(t)) shown(t)?.let { out[key] = it }
        return out
    }

    /** The clock must stay visible on the wallpaper, unless a dark one was asked for. */
    override fun checkLock(input: Map<String, Any?>, text: String): Map<String, Any?> = input.mapValues { (k, v) ->
        if (k == "clock_color" && v is String && !DARK_WORDS.containsMatchIn(Words.fold(text))) Words.readable(v) else v
    }

    override val plainWords = Regex(
        "yap|yapsana|yapar|olsun|bir|lutfen|tini|ve|ile|benim|hadi|misin|ren[kg]\\w*|tonu\\w*|gec(ir|sin|en|is\\w*)?|gradyan|degistir|boya|istiyorum|" +
            "ana|ekran\\w*|kilit|duvar|kag\\w*|arka|plan\\w*|arkaplan\\w*|cam(i|in|lari)?|tema\\w*|mod\\w*|gorunum\\w*|koyu|karanlik|acik|aydinlik|" +
            "simge\\w*|ikon\\w*|buyu\\w*|kucu\\w*|animasyon\\w*|azalt|kapat|kis|artir|cogalt|bol|sifirla|varsayilan\\w*|eski|hal\\w*|don(dur)?|telefon\\w*|" +
            "saat\\w*|alt|alta|tek|satir|yan|yana|tarih\\w*|bildirim\\w*|sayi\\w*|rozet\\w*|muzik|kart\\w*|fener|kamera|dugme\\w*|kisayol\\w*|goster|gizle|" +
            "gorunsun|gorunmesin|kaldir|aurora|\\dx\\d|izgara\\w*|uygulama|ad(i|lari|larini)|isim\\w*|" +
            "vurgu|yuvarlak|kare|damla|yumusak|saydam|seffaf|renkli|tonlu|dock\\w*|yuzen|genis|zeminsiz|sayfa|kup|derinlik|solma|kaydir\\w*|sade|al|ac",
    )

    private val ACCENT = Regex("vurgu", RegexOption.IGNORE_CASE)
    private const val ICON = "\\b(?:simge|ikon)\\w*"

    /** The icons right next to the word about them, so that "simgeleri büyüt, koyu tema yap" is not about dark icons. */
    private fun icons(word: String) = Regex("$ICON(?: sekli| seklini| hep| de| da| artik)* (?:$word)\\b(?! (?:cam|tema|mod|gorunum))|\\b(?:$word) $ICON")
    private val ICON_SHAPES = mapOf("round" to icons("yuvarlak"), "square" to icons("kare"), "drop" to icons("damla"), "soft" to icons("yumusak"))
    private val ICON_LOOKS = mapOf("dark" to icons("koyu|karanlik"), "clear" to icons("saydam|seffaf"), "tinted" to icons("tonlu|tek ton"), "color" to icons("renkli"))
    private val DOCKS = mapOf("floating" to "yuzen", "wide" to "genis|tam genislik", "clear" to "zeminsiz|saydam|seffaf").mapValues { (_, w) -> Regex("\\bdock\\w*(?: [a-z]{1,3})? (?:$w)\\b|\\b(?:$w) dock") }
    private val TRANSITIONS = mapOf("cube" to "kup", "depth" to "derin\\w*", "fade" to "sol(?:ma|arak|sun)", "slide" to "kaydir\\w*").mapValues { (_, w) -> Regex("\\bsayfa gecis\\w* (?:\\w+ )?(?:$w)\\b|\\b(?:$w) sayfa gecis") }

    private fun named(all: Map<String, Regex>, t: String): String? = all.entries.firstOrNull { it.value.containsMatchIn(t) }?.key

    private val RESET = Regex("\\b(sifirla|varsayilan|eski hal)")
    private val DARK_WORDS = Regex("siyah|koyu|lacivert|karanlik|black|dark")
    private val PARTS = linkedMapOf(
        "show_date" to Regex("\\btarih"),
        "show_notifications" to Regex("\\bbildirim"),
        "show_media" to Regex("\\bmuzik (kart|kontrol)"),
        "show_shortcuts" to Regex("\\b(kisayol|(fener|kamera) dugme)"),
    )
}

private val WALLPAPER_WORDS = Regex("duvar|arka ?plan|wallpaper|renk|boya|rengi|tonu")
