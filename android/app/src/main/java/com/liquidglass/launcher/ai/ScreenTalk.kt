package com.liquidglass.launcher.ai

import com.liquidglass.tini.Words

/** What people ask Tini about their time on the screen. */
object ScreenTalk {
    sealed interface Asked {
        data object Today : Asked
        data object Most : Asked
        data class Of(val app: String) : Asked
        /** 0 [minutes] takes the limit away. */
        data class Limit(val app: String, val minutes: Int) : Asked
    }

    private const val USED = "(?:bak|kullan|gir|dur|kal|takil|(?:vakit|zaman) (?:gecir|harca))\\p{L}*"
    private const val HOW_LONG = "(?:ne kadar|kac (?:saat|dakika|dk))"
    private val PLEASE = Regex("^(?:(?:tini|lutfen) )+")
    private val TODAY = listOf(
        Regex("^(?:bugun(?:ku)? )?ekran sure(?:m|mi|miz|si|sini)?(?: (?:$HOW_LONG|ne|nedir))?$"),
        Regex("^(?:bugun )?(?:telefon|ekran)\\p{L}* (?:bugun )?$HOW_LONG $USED$"),
    )
    private val MOST = Regex("^(?:bugun )?en (?:cok|fazla) (?:hangi uygulama\\p{L}*|ne\\p{L}*) $USED$")
    private val OF = Regex("^(?:bugun )?(.+?) (?:bugun )?$HOW_LONG $USED$")
    private const val TIME = "(?:(\\d+) saat(?: (\\d+) (?:dakika|dk))?|(\\d+) (?:dakika|dk)|(yarim) saat|(\\d+) bucuk saat)(?:lik|le|la|yla)?"
    private val LIMIT = listOf(
        Regex("^(.+?) (?:gun(?:de|luk|une)? )?(?:en (?:cok|fazla) )?$TIME (?:sinir\\p{L}*|sure\\p{L}*) (?:koy|ekle|ver|ayarla|olsun|yap)\\p{L}*(?: misin)?$"),
        Regex("^(.+?) (?:gunluk )?sinir(?:i|ini)? $TIME (?:olsun|yap|koy|ayarla)\\p{L}*(?: misin)?$"),
        Regex("^(.+?) (?:gun(?:de|luk) )?$TIME(?: ile)? sinirla\\p{L}*(?: misin)?$"),
    )
    private val NO_LIMIT = Regex("^(.+?) (?:gunluk )?(?:sure )?sinir(?:i|ini)? (?:kaldir|kapat|sil|iptal et)\\p{L}*(?: misin)?$")

    fun asked(said: String): Asked? {
        val folded = Words.digits(Words.fold(said).replace(PLEASE, ""))
        if (TODAY.any { it.matches(folded) }) return Asked.Today
        if (MOST.matches(folded)) return Asked.Most
        LIMIT.firstNotNullOfOrNull { it.matchEntire(folded) }?.groupValues?.let { (_, app, hours, more, minutes, half, andHalf) ->
            val total = when {
                half.isNotEmpty() -> 30
                andHalf.isNotEmpty() -> (andHalf.toIntOrNull() ?: 0) * 60 + 30
                minutes.isNotEmpty() -> minutes.toIntOrNull() ?: 0
                else -> (hours.toIntOrNull() ?: 0) * 60 + (more.toIntOrNull() ?: 0)
            }
            return if (total in 1..24 * 60) Asked.Limit(app, total) else null
        }
        NO_LIMIT.matchEntire(folded)?.let { return Asked.Limit(it.groupValues[1], 0) }
        return OF.matchEntire(folded)?.let { Asked.Of(it.groupValues[1]) }
    }

    /** The one of [names] meant by [said], which may carry an ending: "instagram a", "youtubeda". Its index, or null. */
    fun meant(said: String, names: List<String>): Int? {
        val folded = names.map { Words.fold(it) }
        val fits = folded.indices.filter { i ->
            val name = folded[i]
            name.isNotEmpty() && said.startsWith(name) && ENDING.matches(said.removePrefix(name))
        }
        return fits.maxByOrNull { folded[it].length }
    }

    private val ENDING = Regex(" ?(?:n|y)?(?:a|e|i|u|da|de|ta|te|in|un|nin|nun|icin| icin)?(?: uygulamasi\\p{L}*)?(?: icin)?")

    private operator fun <T> List<T>.component6(): T = get(5)
    private operator fun <T> List<T>.component7(): T = get(6)
}
