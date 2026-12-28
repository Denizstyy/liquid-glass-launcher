package com.liquidglass.launcher.data.search

import com.liquidglass.launcher.data.apps.AppSearchEngine
import java.time.DateTimeException
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** "1 haziran": how long until then; "100 gün sonra": which day that is. */
object DateAnswers {
    private val turkish = Locale.forLanguageTag("tr-TR")
    private val DAY = DateTimeFormatter.ofPattern("d MMMM yyyy EEEE", turkish)
    private val MONTHS = listOf("ocak", "subat", "mart", "nisan", "mayis", "haziran", "temmuz", "agustos", "eylul", "ekim", "kasim", "aralik")

    // "1 haziran'a kaç gün var", "19 mayıs ne zaman", "31.12.2027"
    private val TAIL = "(?:['’]?[a-z]{1,3})?(?:\\s+(?:kac gun(?: (?:var|kaldi|oldu))?|ne zaman|hangi gun))?\\s*\\??"
    private val NAMED = Regex("(\\d{1,2})\\s+(${MONTHS.joinToString("|")})(?:\\s+(\\d{4}))?$TAIL")
    private val WRITTEN = Regex("(\\d{1,2})[./](\\d{1,2})[./](\\d{4})(?:\\s+(?:kac gun(?: (?:var|kaldi|oldu))?|hangi gun))?\\s*\\??")
    private val SHIFTED = Regex("(\\d{1,5})\\s+(gun|hafta|ay|yil)\\s+(sonra|once)(?:si)?(?:\\s+(?:hangi gun|ne zaman))?\\s*\\??")

    fun answer(query: String, today: LocalDate = LocalDate.now()): SearchAnswer? {
        val q = AppSearchEngine.normalize(query)
        if (q.firstOrNull()?.isDigit() != true) return null
        return try {
            NAMED.matchEntire(q)?.let { found ->
                val (day, month, year) = found.destructured
                val number = MONTHS.indexOf(month) + 1
                // Without a year, the next one: 29 February may take a few years.
                val date = if (year.isNotEmpty()) LocalDate.of(year.toInt(), number, day.toInt()) else next(day.toInt(), number, today)
                date?.let { distance(it, today) }
            } ?: WRITTEN.matchEntire(q)?.let { found ->
                val (day, month, year) = found.destructured
                distance(LocalDate.of(year.toInt(), month.toInt(), day.toInt()), today)
            } ?: SHIFTED.matchEntire(q)?.let { found ->
                val (count, unit, way) = found.destructured
                val by = count.toLong() * if (way == "once") -1 else 1
                val date = when (unit) {
                    "gun" -> today.plusDays(by)
                    "hafta" -> today.plusWeeks(by)
                    "ay" -> today.plusMonths(by)
                    else -> today.plusYears(by)
                }
                if (date.year in 1..9999) SearchAnswer(query.trim(), DAY.format(date)) else null
            }
        } catch (e: DateTimeException) { // 31 February
            null
        }
    }

    private fun next(day: Int, month: Int, today: LocalDate): LocalDate? = (0..8).firstNotNullOfOrNull { years ->
        try {
            LocalDate.of(today.year + years, month, day).takeIf { it >= today }
        } catch (e: DateTimeException) {
            null
        }
    }

    private fun distance(date: LocalDate, today: LocalDate): SearchAnswer {
        val days = ChronoUnit.DAYS.between(today, date)
        val text = when {
            days == 0L -> "Bugün"
            days == 1L -> "Yarın"
            days == -1L -> "Dün"
            days > 0 -> "$days gün kaldı"
            else -> "${-days} gün oldu"
        }
        return SearchAnswer(DAY.format(date), text)
    }
}
