package com.liquidglass.launcher.model

import java.math.BigDecimal
import java.math.RoundingMode

/** One mark, or a place for one still to come (null), and how much it counts. */
data class Mark(val value: Double?, val weight: Double)

/** A course with its marks; [credit] is how much it counts among the courses. */
data class Course(val name: String, val credit: Double, val marks: List<Mark>) {
    private val known = marks.filter { it.value != null }

    /** Of the marks there are so far. */
    val average: Double? = known.sumOf { it.weight }.takeIf { it > 0 }?.let { all -> known.sumOf { (it.value ?: 0.0) * it.weight } / all }

    /** What each mark still to come has to be at least for [target]; null when none is to come. */
    fun needed(target: Double): Double? {
        val open = marks.filter { it.value == null }.sumOf { it.weight }
        if (open <= 0) return null
        return (target * marks.sumOf { it.weight } - known.sumOf { (it.value ?: 0.0) * it.weight }) / open
    }
}

/**
 * Courses and marks kept as plain text, a line to each: "Matematik 85 90", "Fizik (4) 70x40 ?x60" for one that
 * counts four times with a mark still to come, and "hedef 60" for what is wanted.
 */
data class Marks(val courses: List<Course>, val target: Double) {
    /** Of all courses that have a mark. */
    val average: Double? = courses.mapNotNull { c -> c.average?.let { it to c.credit } }
        .takeIf { it.isNotEmpty() }?.let { all -> all.sumOf { it.first * it.second } / all.sumOf { it.second } }

    companion object {
        const val USUAL_TARGET = 50.0
        const val MAX = 14
        private const val NUM = "\\d{1,3}(?:[.,]\\d{1,2})?"
        private val MARK = Regex("($NUM|\\?)(?:[x×*]($NUM))?")
        private val CREDIT = Regex("\\(($NUM)\\)")
        private val TARGET = Regex("hedef\\s*[:=]?\\s*($NUM)", RegexOption.IGNORE_CASE)

        fun parse(text: String): Marks {
            var target = USUAL_TARGET
            val courses = text.lines().map { it.trim() }.filter { it.isNotEmpty() }.mapNotNull { line ->
                val wanted = TARGET.matchEntire(line)
                if (wanted == null) return@mapNotNull course(line)
                target = number(wanted.groupValues[1])
                null
            }
            return Marks(courses.take(MAX), target)
        }

        /** The marks are at the end of the line; a colon keeps a number that is part of the name. */
        private fun course(line: String): Course {
            val credit = CREDIT.find(line)
            val plain = if (credit == null) line else line.removeRange(credit.range)
            val colon = plain.lastIndexOf(':')
            val words = plain.substring(colon + 1).replace(Regex("\\s*([x×*])\\s*"), "$1").split(' ', ',', ';').filter { it.isNotEmpty() }
            // "85,5" was taken apart at its comma; put it together again only where no space followed.
            val spaced = plain.substring(colon + 1).replace(Regex("\\s*([x×*])\\s*"), "$1").split(' ').map { it.trim(',', ';') }.filter { it.isNotEmpty() }
            val parts = if (spaced.all { MARK.matches(it) || it.none(Char::isDigit) }) spaced else words
            val from = parts.indexOfLast { !MARK.matches(it) } + 1
            val marks = parts.drop(from).map { part ->
                val (value, weight) = MARK.matchEntire(part)!!.destructured
                Mark(if (value == "?") null else number(value), if (weight.isEmpty()) 1.0 else number(weight))
            }
            val name = (plain.substring(0, maxOf(colon, 0)) + " " + parts.take(from).joinToString(" ")).trim().ifEmpty { "Ders" }
            return Course(name, credit?.let { number(it.groupValues[1]) }?.takeIf { it > 0 } ?: 1.0, marks)
        }

        private fun number(text: String) = text.replace(',', '.').toDouble()

        /** "78,4" */
        fun written(number: Double): String =
            BigDecimal(number).setScale(1, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString().replace('.', ',')

        /** "en az 57", rounded up: 56,2 is not reached with 56. */
        fun wanted(needed: Double): String = when {
            needed <= 0 -> "hedef tamam"
            needed > 100 -> "100 yetmiyor"
            else -> "en az ${kotlin.math.ceil(needed - 1e-9).toInt()}"
        }
    }
}
