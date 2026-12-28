package com.liquidglass.launcher.model

/** Something to do every day, and the days (since 1970) it was done on. */
data class Habit(val name: String, val days: Set<Long>) {
    /** Days in a row up to [today]; today itself may still be to come. */
    fun streak(today: Long): Int {
        var day = if (today in days) today else today - 1
        var count = 0
        while (day in days) {
            count++
            day--
        }
        return count
    }
}

/** The habits of a widget as its text: a line to each, the name and after a tab its days. */
object Habits {
    const val MAX = 6
    const val MAX_NAME = 40
    private const val KEPT_DAYS = 400

    fun parse(text: String): List<Habit> = text.lines().mapNotNull { line ->
        val name = line.substringBefore('\t').trim()
        if (name.isEmpty()) null else Habit(name, line.substringAfter('\t', "").split(',').mapNotNull { it.toLongOrNull() }.toSet())
    }.take(MAX)

    private fun write(habits: List<Habit>): String = habits.joinToString("\n") { habit ->
        val days = habit.days.sortedDescending().take(KEPT_DAYS)
        if (days.isEmpty()) habit.name else habit.name + "\t" + days.joinToString(",")
    }

    fun toggled(text: String, index: Int, day: Long): String = write(
        parse(text).mapIndexed { i, habit -> if (i != index) habit else habit.copy(days = if (day in habit.days) habit.days - day else habit.days + day) },
    )

    fun done(text: String, index: Int, day: Long): String = if (parse(text).getOrNull(index)?.days?.contains(day) == false) toggled(text, index, day) else text

    fun names(text: String): String = parse(text).joinToString("\n") { it.name }

    /** [names] as they were typed, a line to each. Habits of [before] keep their days, also under another name in the same line. */
    fun named(before: String, names: String): String {
        val old = parse(before)
        val lines = names.lines().map { it.replace('\t', ' ').trim().take(MAX_NAME) }
        val left = old.filter { habit -> habit.name !in lines }.toMutableList()
        val used = HashSet<String>()
        return write(
            lines.mapIndexedNotNull { i, name ->
                if (name.isEmpty() || !used.add(name)) return@mapIndexedNotNull null
                val known = old.firstOrNull { it.name == name } ?: old.getOrNull(i)?.takeIf(left::remove)
                Habit(name, known?.days.orEmpty())
            }.take(MAX),
        )
    }
}
