package com.liquidglass.tini

import java.text.Normalizer
import java.util.Locale

/** Reading Turkish the way people type it: any case, with or without its special letters. */
object Words {
    val TR: Locale = Locale.forLanguageTag("tr")

    private val MARKS = Regex("\\p{M}+")
    private val OTHER = Regex("[^a-z0-9 ]")
    private val SPACES = Regex("\\s+")

    /** Lower case, Turkish letters folded, punctuation dropped: "Kameram!" -> "kameram". */
    fun fold(s: String): String {
        val lower = s.lowercase(TR).replace('ı', 'i')
        val noMarks = MARKS.replace(Normalizer.normalize(lower, Normalizer.Form.NFD), "")
        return SPACES.replace(OTHER.replace(noMarks, " "), " ").trim()
    }

    // --------------------------------------------------------------- numbers

    private val UNITS = mapOf(
        "sifir" to 0, "bir" to 1, "iki" to 2, "uc" to 3, "dort" to 4, "bes" to 5, "alti" to 6, "yedi" to 7, "sekiz" to 8, "dokuz" to 9,
    )
    private val TENS = mapOf(
        "on" to 10, "yirmi" to 20, "otuz" to 30, "kirk" to 40, "elli" to 50, "altmis" to 60, "yetmis" to 70, "seksen" to 80, "doksan" to 90,
    )
    /** Case endings a number word may carry: "yediye", "sekizde", "yirmiyi". */
    private val ENDINGS = listOf("den", "dan", "ten", "tan", "ye", "ya", "de", "da", "te", "ta", "yi", "yu", "e", "a", "i", "u")

    private val ONE_BEFORE = setOf("dakika", "dakikalik", "dk", "saat", "saatlik", "saniye", "saniyelik", "sn", "bucuk", "bucuga", "bucukta", "de", "e", "i")
    private val ONE_AFTER = setOf("saat", "saati", "ogleden", "gece", "yuzde")

    private fun numberWord(w: String): Pair<Int, Boolean>? {
        (UNITS[w]?.let { it to false } ?: TENS[w]?.let { it to true })?.let { return it }
        for (end in ENDINGS) {
            if (!w.endsWith(end)) continue
            val stem = w.dropLast(end.length)
            // "dorde" and "dordu" soften the last letter of "dort".
            val plain = if (stem == "dord") "dort" else stem
            (UNITS[plain]?.let { it to false } ?: TENS[plain]?.let { it to true })?.let { return it }
        }
        return null
    }

    /** Folded [text] with number words below a hundred written as digits: "yirmi bes dakika" -> "25 dakika". */
    fun digits(text: String): String {
        val out = ArrayList<String>()
        var tens: Int? = null
        fun flush() {
            tens?.let { out += it.toString() }
            tens = null
        }
        val words = text.split(' ')
        for ((i, w) in words.withIndex()) {
            // "bir alarm kur" is "an alarm", not one o'clock.
            val article = w == "bir" && tens == null && words.getOrNull(i + 1) !in ONE_BEFORE && words.getOrNull(i - 1) !in ONE_AFTER
            val n = if (article) null else numberWord(w)
            when {
                n == null -> {
                    flush()
                    out += w
                }
                n.second -> {
                    flush()
                    tens = n.first
                }
                tens != null && n.first > 0 -> {
                    out += (tens!! + n.first).toString()
                    tens = null
                }
                else -> {
                    flush()
                    out += n.first.toString()
                }
            }
        }
        flush()
        return out.joinToString(" ")
    }

    // --------------------------------------------------------------- colours

    /** Colour words a person uses, as colours that look good behind glass. */
    private val COLORS = linkedMapOf(
        "kirmizi" to "#E5243B", "bordo" to "#7A1730", "turuncu" to "#FF8A1F", "sari" to "#FFC93C", "yesil" to "#2FB36A",
        "turkuaz" to "#2EC4C9", "mavi" to "#1E7BFF", "lacivert" to "#1B2A6B", "mor" to "#7B3FD1", "lila" to "#B89AE6",
        "pembe" to "#FF5FA2", "siyah" to "#0A0A0F", "beyaz" to "#F4F4F7", "gri" to "#8A8F98", "kahverengi" to "#7A4E2D",
        "altin" to "#D4A93C", "gumus" to "#C0C6CF",
    )
    private const val COLOR_ENDING = "(?:dan|den|tan|ten|a|e|ya|ye|i|u|yi|yu|li|lu)?"
    private val COLOR = Regex("\\b(?:(koyu|acik) )?(" + COLORS.keys.joinToString("|") + ")$COLOR_ENDING\\b")
    private val COLOR_WORD = Regex("(?:" + COLORS.keys.joinToString("|") + ")$COLOR_ENDING")

    /** The colours named in [text], in the order they were said; "koyu" and "açık" change the shade. */
    fun colors(text: String): List<String> = COLOR.findAll(fold(text)).map { m ->
        val base = COLORS.getValue(m.groupValues[2])
        when (m.groupValues[1]) {
            "koyu" -> mix(base, 0x000000, 0.45)
            "acik" -> mix(base, 0xFFFFFF, 0.45)
            else -> base
        }
    }.distinct().toList()

    fun isColor(foldedWord: String): Boolean = COLOR_WORD.matches(foldedWord)

    /** A scene as wallpaper colours, [top] to [bottom]; [main] stands for it where one colour fits. */
    data class Scene(val top: String, val bottom: String, val main: String)

    /** Longer names first: "gün doğumu" is not a "gün". Only endings that cannot make another word are allowed. */
    private val SCENES = linkedMapOf(
        "gun bati(mi|minin|mina|mindan)" to Scene("#3B1C6B", "#FF7A3D", "#FF7A3D"),
        "gun dogu(mu|munun|muna)|safak|safagi" to Scene("#4E6FD0", "#FFC38A", "#FFC38A"),
        "kuzey isik\\w*" to Scene("#0A1B3D", "#2FD19A", "#2FD19A"),
        "kiraz cice\\w*|sakura" to Scene("#FFC2D9", "#FF7FAA", "#FF8FB3"),
        "okyanus\\w*|deniz(i|in|e|den|ler|lere)?" to Scene("#3FB8E0", "#0B3C6F", "#1C86BF"),
        "orman(i|in|a|dan|lar)?" to Scene("#4FA36B", "#12392A", "#2C7A4B"),
        "gokyuzu\\w*" to Scene("#2F7DF0", "#BFE3FF", "#3D8BFF"),
        "gece(si|nin)?" to Scene("#050A1F", "#1F2A5A", "#1B2450"),
        "uzay(i|in)?|galaksi\\w*" to Scene("#070818", "#4B2A7B", "#4B2A7B"),
        "lavanta\\w*" to Scene("#8E79D6", "#E7DCFF", "#A791E8"),
        "sonbahar\\w*" to Scene("#E8A33D", "#7A2E1D", "#C9652B"),
        "(ilk)?bahar(i|in)?" to Scene("#A8E6B0", "#FFD1E1", "#A8E6B0"),
        "col(u|un)?" to Scene("#F6C177", "#B5651D", "#D9923B"),
        "ates(i|in|ten)?" to Scene("#FFB03A", "#B3122E", "#E5432B"),
        "neon\\w*" to Scene("#FF2E93", "#2B1BFF", "#FF2E93"),
        "pastel\\w*" to Scene("#CDE7FF", "#FFD9EC", "#D8CCFF"),
    ).mapKeys { (names, _) -> Regex("\\b(?:$names)\\b") }

    /** The first scene [text] names, e.g. "gün batımı renklerine boya". */
    fun scene(text: String): Scene? {
        val t = fold(text)
        return SCENES.entries.firstOrNull { it.key.containsMatchIn(t) }?.value
    }

    /** Folded [t] without the names of scenes. */
    fun withoutScenes(t: String): String = SPACES.replace(SCENES.keys.fold(t) { s, r -> r.replace(s, " ") }, " ").trim()

    /** [hex] moved towards [target] (0xRRGGBB) by [amount], 0 to 1. */
    fun mix(hex: String, target: Int, amount: Double): String {
        val c = hex.removePrefix("#").toInt(16)
        fun part(shift: Int): Int {
            val a = c shr shift and 0xFF
            val b = target shr shift and 0xFF
            return (a + (b - a) * amount).toInt().coerceIn(0, 255)
        }
        return "#%02X%02X%02X".format(part(16), part(8), part(0))
    }

    /** A text colour that shows on a wallpaper: dark ones are mixed with white. */
    fun readable(color: String): String {
        val hex = AiInput.color(color) ?: return color
        val c = hex.removePrefix("#").toInt(16)
        val luma = (0.299 * (c shr 16 and 0xFF) + 0.587 * (c shr 8 and 0xFF) + 0.114 * (c and 0xFF)) / 255
        return if (luma >= MIN_LUMA) hex else mix(hex, 0xFFFFFF, (MIN_LUMA - luma) / (1 - luma))
    }

    private const val MIN_LUMA = 0.6
}
