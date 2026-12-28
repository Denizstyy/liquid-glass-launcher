package com.liquidglass.launcher.model

import java.time.DateTimeException
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs

/** One line of a list of things to do. [index] is its line in the text. */
data class Todo(val index: Int, val text: String, val done: Boolean)

/** A list kept as plain text, a line to each, so that it is written like a note; done ones start with a tick. */
object TodoList {
    const val DONE = "✓ "

    private val turkish = Locale.forLanguageTag("tr-TR")
    private val MONTHS = listOf("Ocak", "Şubat", "Mart", "Nisan", "Mayıs", "Haziran", "Temmuz", "Ağustos", "Eylül", "Ekim", "Kasım", "Aralık")

    // "3 ocak", "3 Ocak 2027", "3 ocak'a kadar". Only with the month's name: "Dişçi 15.10" is a time.
    private val DATE = Regex("(?<![\\p{L}\\d.,:])(\\d{1,2})\\s+(${MONTHS.joinToString("|") { it.lowercase(turkish) }})(?:\\s+(\\d{4}))?(?:['’]\\p{L}{1,3})?(?:\\s+kadar)?(?![\\p{L}\\d])")

    /** What is to be done and until when, if [text] says so. Without a year the day nearest to [today] is meant. */
    fun due(text: String, today: LocalDate): Pair<String, LocalDate?> {
        val low = text.lowercase(turkish)
        if (low.length != text.length) return text to null
        val found = DATE.find(low) ?: return text to null
        val (day, month, year) = found.destructured
        val years = if (year.isEmpty()) (today.year - 1..today.year + 1).toList() else listOf(year.toInt())
        val date = years.mapNotNull {
            try {
                LocalDate.of(it, MONTHS.indexOfFirst { name -> name.lowercase(turkish) == month } + 1, day.toInt())
            } catch (e: DateTimeException) {
                null
            }
        }.minByOrNull { abs(ChronoUnit.DAYS.between(today, it)) } ?: return text to null
        val rest = listOf(text.substring(0, found.range.first), text.substring(found.range.last + 1))
            .map { it.trim(' ', ':', ',', '-', '–', '(', ')') }.filter { it.isNotEmpty() }.joinToString(" ")
        return rest.ifEmpty { text } to date
    }

    /** What is left first, the soonest on top; then what has no day, in the order it was written. */
    fun ordered(todos: List<Todo>, today: LocalDate): List<Todo> =
        todos.sortedWith(compareBy({ it.done }, { if (it.done) null else due(it.text, today).second ?: LocalDate.MAX }))

    /** How far [day] is, in as few words as fit beside its name. */
    fun until(day: LocalDate, today: LocalDate): String = when (val days = ChronoUnit.DAYS.between(today, day)) {
        0L -> "bugün"
        1L -> "yarın"
        in Long.MIN_VALUE..-1L -> "${-days} gün geçti"
        else -> "$days gün"
    }

    /** The line [cursor] is on, due on [day] instead of whatever it said. The number is where that line then ends. */
    fun withDue(text: String, cursor: Int, day: LocalDate, today: LocalDate): Pair<String, Int> {
        val at = cursor.coerceIn(0, text.length)
        val start = text.lastIndexOf('\n', at - 1) + 1
        val end = text.indexOf('\n', at).let { if (it < 0) text.length else it }
        val line = text.substring(start, end)
        val (name, old) = due(line, today)
        val named = if (old != null && name == line) "" else name.trimEnd()
        val year = if (abs(ChronoUnit.DAYS.between(today, day)) > 180) " ${day.year}" else ""
        val new = "$named ${day.dayOfMonth} ${MONTHS[day.monthValue - 1]}$year".trimStart()
        return text.substring(0, start) + new + text.substring(end) to start + new.length
    }

    fun parse(text: String): List<Todo> = text.lines().mapIndexedNotNull { index, line ->
        val done = line.trimStart().startsWith(DONE.trim())
        val words = (if (done) line.trimStart().removePrefix(DONE.trim()) else line).trim()
        if (words.isEmpty()) null else Todo(index, words, done)
    }

    fun toggled(text: String, index: Int): String {
        val todo = parse(text).firstOrNull { it.index == index } ?: return text
        return text.lines().mapIndexed { i, line -> if (i != index) line else if (todo.done) todo.text else DONE + todo.text }.joinToString("\n")
    }

    fun with(text: String, new: String): String = (text.lines().dropLastWhile { it.isBlank() } + new).joinToString("\n")

    fun withoutDone(text: String): String {
        val done = parse(text).filter { it.done }.map { it.index }.toSet()
        return text.lines().filterIndexed { i, _ -> i !in done }.joinToString("\n")
    }
}
