package com.liquidglass.launcher.model

import java.time.DayOfWeek

/** One line of a day, such as "08.30 Matematik" or "08.30-09.10 Matematik". Times are minutes of the day. */
data class Lesson(val name: String, val start: Int?, val end: Int?)

/** A week kept as plain text: a line "#1" to "#7" for each day from Monday, then what is on that day, a line to each. */
object Timetable {
    /** How long something without an end and without anything after it is taken to last. */
    private const val USUAL_MINUTES = 60
    private const val MAX_LINES = 14
    private const val MAX_LINE = 60
    const val MAX_DAY = 600

    private val DAY = Regex("#([1-7])")
    private val LINE = Regex("(\\d{1,2})[.:](\\d{2})(?:\\s*[-–—]\\s*(\\d{1,2})[.:](\\d{2}))?\\s*(.*)")

    /** What is written for [day]. */
    fun textOf(text: String, day: DayOfWeek): String {
        val lines = text.lines()
        val from = lines.indexOf("#${day.value}")
        return if (from < 0) "" else lines.drop(from + 1).takeWhile { !DAY.matches(it) }.joinToString("\n")
    }

    fun withDay(text: String, day: DayOfWeek, written: String): String = DayOfWeek.entries.mapNotNull { d ->
        val lines = (if (d == day) written else textOf(text, d)).lines()
            // A line that looks like the start of a day would end this one.
            .filterNot { DAY.matches(it.trim()) }.joinToString("\n").trimEnd()
        if (lines.isBlank()) null else "#${d.value}\n$lines"
    }.joinToString("\n")

    /** The whole week as anyone can read it. */
    fun written(text: String): String = DayOfWeek.entries.mapNotNull { day ->
        val lessons = textOf(text, day).trim()
        if (lessons.isEmpty()) null else day.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.forLanguageTag("tr-TR")) + "\n" + lessons
    }.joinToString("\n\n")

    /** The lessons of [day] in the order of their times; those without a time come last. */
    fun lessons(text: String, day: DayOfWeek): List<Lesson> {
        val read = textOf(text, day).lines().map { it.trim() }.filter { it.isNotEmpty() }.take(MAX_LINES).map { line ->
            val match = LINE.matchEntire(line)
            val start = match?.let { minutes(it.groupValues[1], it.groupValues[2]) }
            if (match == null || start == null) return@map Lesson(line.take(MAX_LINE), null, null)
            Lesson(match.groupValues[5].trim().ifEmpty { "Ders" }.take(MAX_LINE), start, minutes(match.groupValues[3], match.groupValues[4])?.takeIf { it > start })
        }
        return read.sortedBy { it.start ?: Int.MAX_VALUE }
    }

    private fun minutes(hour: String, minute: String): Int? {
        val h = hour.toIntOrNull() ?: return null
        val m = minute.toIntOrNull() ?: return null
        return if (h in 0..23 && m in 0..59) h * 60 + m else null
    }

    /** When the lesson at [index] ends: as written, else when the next one starts. */
    fun endOf(lessons: List<Lesson>, index: Int): Int? {
        val lesson = lessons[index]
        val start = lesson.start ?: return null
        return lesson.end ?: lessons.drop(index + 1).firstOrNull { it.start != null && it.start > start }?.start ?: minOf(start + USUAL_MINUTES, 24 * 60)
    }

    /** The lesson that is on at [minute] of [day]. */
    fun current(text: String, day: DayOfWeek, minute: Int): Lesson? {
        val lessons = lessons(text, day)
        return lessons.withIndex().lastOrNull { (i, lesson) -> lesson.start != null && lesson.start <= minute && (endOf(lessons, i) ?: 0) > minute }?.value
    }

    /** What to show at [minute] of [today]: that day until its last lesson is over, then the next day that has any. */
    fun shownDay(text: String, today: DayOfWeek, minute: Int): DayOfWeek? {
        val now = lessons(text, today)
        val over = now.indices.all { i -> endOf(now, i)?.let { it <= minute } ?: false }
        if (now.isNotEmpty() && !over) return today
        // Seven days on is this day again, next week.
        return (1L..7L).map { today.plus(it) }.firstOrNull { lessons(text, it).isNotEmpty() }
    }

    fun clock(minutes: Int): String = "%02d.%02d".format(java.util.Locale.ROOT, minutes / 60, minutes % 60)
}
