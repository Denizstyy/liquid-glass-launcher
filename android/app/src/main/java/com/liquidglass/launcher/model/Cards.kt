package com.liquidglass.launcher.model

/**
 * A question with its answer, in line [line] of the widget's text. [level] is how often in a row it
 * was known, and [due] the day since 1970 on which it is asked again.
 */
data class Card(val line: Int, val question: String, val answer: String, val level: Int = 0, val due: Long = 0)

/** Cards to learn by heart as a widget's text: a line to each, "question = answer", and after a tab its level and day. */
object Cards {
    /** Letters of what may be typed. */
    const val MAX_TYPED = 6000
    private val SEPARATORS = listOf("=", " - ", " – ", ":")
    /** Days until a card is asked again, by how often in a row it was known. */
    private val PAUSES = listOf(0L, 1L, 3L, 7L, 14L, 30L)

    fun parse(text: String): List<Card> = text.lines().mapIndexedNotNull { i, line ->
        val typed = line.substringBefore('\t')
        val separator = SEPARATORS.firstOrNull { it in typed } ?: return@mapIndexedNotNull null
        val question = typed.substringBefore(separator).trim()
        val answer = typed.substringAfter(separator).trim()
        if (question.isEmpty() || answer.isEmpty()) return@mapIndexedNotNull null
        val state = line.substringAfter('\t', "").split(',')
        Card(i, question, answer, state[0].toIntOrNull()?.coerceIn(PAUSES.indices) ?: 0, state.getOrNull(1)?.toLongOrNull() ?: 0)
    }

    fun due(cards: List<Card>, today: Long): List<Card> = cards.filter { it.due <= today }

    fun typed(text: String): String = text.lines().joinToString("\n") { it.substringBefore('\t') }

    /** [typed] as it was written or pasted, also out of a table. Lines that stayed as they were in [before] keep what is known of them. */
    fun edited(before: String, typed: String): String {
        val known = before.lines().filter { '\t' in it }.associateBy { it.substringBefore('\t') }
        val used = HashSet<String>()
        return typed.lines().joinToString("\n") { line ->
            val clean = line.trim('\t').split('\t').map { it.trim() }.filter { it.isNotEmpty() }.let { cells ->
                if (cells.size < 2) line.replace('\t', ' ').trimEnd() else cells.first() + " = " + cells.drop(1).joinToString(", ")
            }
            known[clean]?.takeIf { used.add(clean) } ?: clean
        }
    }

    /** Not known, it is asked again today; known, later each time. Known before it was due says nothing new. */
    fun answered(text: String, card: Card, knew: Boolean, today: Long): String {
        if (knew && card.due > today) return text
        val level = if (knew) (card.level + 1).coerceAtMost(PAUSES.lastIndex) else 0
        return text.lines().mapIndexed { i, line ->
            if (i != card.line) line else line.substringBefore('\t') + "\t$level,${today + PAUSES[level]}"
        }.joinToString("\n")
    }
}
