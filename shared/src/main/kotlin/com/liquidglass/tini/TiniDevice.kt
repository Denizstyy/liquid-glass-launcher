package com.liquidglass.tini

/**
 * How Tini talks about the device it runs on, and what the words for its looks are there. The
 * engine is the same everywhere; each platform supplies one of these.
 */
abstract class TiniDevice {
    /** The system prompt. Never changes at run time, so the server keeps it read. */
    abstract val prompt: String

    /** The tool that restyles the home screen or desktop, as the model sees it. */
    abstract val lookTool: String
    abstract val lookToolText: String
    abstract val openAppText: String

    /** Said for things Tini cannot do here, and for questions that need the internet. */
    abstract val cannotDo: String
    abstract val notOnline: String

    /** "Telefonunda" or "Bilgisayarında": where an app was looked for. */
    abstract val here: String

    /** "Telefonunu değiştirdim" and how to undo it. [summary] is what the customizer changed. */
    abstract fun lookChanged(summary: String): String
    abstract fun lockChanged(summary: String): String
    abstract val lookSame: String
    abstract val lockSame: String

    /** Folded text about the lock screen; checked before [aboutLook]. */
    open fun aboutLock(folded: String): Boolean = "kilit ekran" in folded || "ekran kilid" in folded || "lock screen" in folded

    /** Folded text about the look of the home screen, or the wallpaper. */
    abstract fun aboutLook(folded: String): Boolean

    /** Options offered to the model only when the folded text matches; the others always are. */
    abstract val lockWords: Map<String, Regex>
    abstract val lookWords: Map<String, Regex>

    /** Choices said in plain words, read without the model. Only the clear cases. */
    abstract fun spokenLook(text: String): Map<String, Any?>
    abstract fun spokenLock(text: String): Map<String, Any?>

    /**
     * Folded words that carry no choice of their own ("yap", "olsun", "ekranımı"). When a request
     * holds only these, colours and words the spoken choices explain, the model is not needed.
     */
    abstract val plainWords: Regex

    /** Last word on what the model sent for the lock screen, e.g. a clock colour that shows. */
    open fun checkLock(input: Map<String, Any?>, text: String): Map<String, Any?> = input

    fun offered(kind: Look, text: String, options: Map<String, Map<String, Any>>): Map<String, Map<String, Any>> {
        val t = Words.fold(text) + " "
        val words = if (kind == Look.LOCK) lockWords else lookWords
        return options.filterKeys { k -> words[k]?.containsMatchIn(t) ?: true }
    }

    /** Everything [text] says in plain words. Each part of a sentence is read on its own first. */
    fun choices(kind: Look, text: String): Map<String, Any?> {
        val parts = clauses(text).fold(emptyMap<String, Any?>()) { all, c -> all + spoken(kind, c) }
        // "duvar kâğıdımı değiştir, mavi olsun": the look is named once for the whole sentence.
        return if (kind == Look.LOOK) spoken(kind, text) + parts else parts
    }

    /** True when [choices] covers all of [text], so nothing said would be lost without the model. */
    fun saidPlainly(kind: Look, text: String): Boolean {
        val all = clauses(text)
        return all.isNotEmpty() && all.all { c ->
            val said = spoken(kind, c)
            val colors = said.values.count { it is String && it.startsWith("#") }
            said.isNotEmpty() && Words.colors(c).size <= colors && Words.withoutScenes(Words.fold(c.replace(ENDING, ""))).split(' ').all { it.isEmpty() || Words.isColor(it) || LIKE.matches(it) || plainWords.matches(it) }
        }
    }

    private fun spoken(kind: Look, text: String) = if (kind == Look.LOCK) spokenLock(text) else spokenLook(text)

    private fun clauses(text: String): List<String> = text.split(CLAUSE).filter { Words.fold(it).isNotEmpty() }

    enum class Look { LOCK, LOOK }

    companion object {
        private val CLAUSE = Regex("[,;.!]\\s+|\\s+ve\\s+(?=\\S+\\s+\\S+)|\\s+(?:sonra|ayrıca)\\s+")
        /** What follows the apostrophe in "widget'ları". */
        private val ENDING = Regex("['’]\\p{L}+")
        /** "deniz gibi", "orman havasında". */
        private val LIKE = Regex("gibi|hava(si|sinda)|temali|esintisi|manzarasi")
        private val ICONS = Regex("\\b(simge|ikon)")
        private val DARK = Regex("\\b(koyu|karanlik)( bir)? (cam|tema|mod|yap|olsun|gorunum)")
        private val LIGHT = Regex("\\b(acik|aydinlik)( bir)? (cam|tema|mod|gorunum)")
        private val RESET = Regex("\\b(sifirla|varsayilan|eski hal)")
        private val WALLPAPER = Regex("\\bduvar kag|\\barka ?plan|\\bwallpaper")

        private val HIDE = Regex("\\b(gizle|kaldir|kapat|gorunmesin|olmasin)")
        private val SHOW = Regex("\\b(goster|gorunsun|ac|olsun)\\b")

        /** Whether folded [t] asks to show or hide something; null when it says neither. */
        fun shown(t: String): Boolean? = when {
            HIDE.containsMatchIn(t) -> false
            SHOW.containsMatchIn(t) -> true
            else -> null
        }

        /** Icon size, animations, theme, reset and wallpaper colours: the same words on every device. */
        fun commonChoices(text: String): MutableMap<String, Any?> {
            val t = " " + Words.fold(text) + " "
            val out = LinkedHashMap<String, Any?>()
            if (RESET.containsMatchIn(t)) out["reset"] = true
            if (ICONS.containsMatchIn(t)) {
                when {
                    Regex("\\bbuyu").containsMatchIn(t) -> out["icon_size"] = "large"
                    Regex("\\bkucu").containsMatchIn(t) -> out["icon_size"] = "small"
                }
            }
            if ("animasyon" in t) {
                when {
                    Regex("\\b(azalt|az |kapat|kis|sadele|sade )").containsMatchIn(t) -> out["motion"] = "reduced"
                    Regex("\\b(artir|cogalt|bol |fazla)").containsMatchIn(t) -> out["motion"] = "rich"
                }
            }
            when {
                DARK.containsMatchIn(t) -> out["theme"] = "dark"
                LIGHT.containsMatchIn(t) -> out["theme"] = "light"
            }
            if (WALLPAPER.containsMatchIn(t)) {
                val named = Words.colors(text)
                named.getOrNull(0)?.let { out["wallpaper_color"] = it }
                named.getOrNull(1)?.let { out["wallpaper_color2"] = it }
                if (named.isEmpty()) Words.scene(text)?.let {
                    out["wallpaper_color"] = it.top
                    out["wallpaper_color2"] = it.bottom
                }
            }
            return out
        }
    }
}
