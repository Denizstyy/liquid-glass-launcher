package com.liquidglass.launcher.model

/** Some time to work in, kept as the moment it ends. */
object StudyTime {
    /** In minutes. */
    val LENGTHS = listOf(25, 45, 60)
    private const val MINUTE = 60_000L

    fun endOf(minutes: Int, now: Long): Long = now + minutes * MINUTE

    private const val WEEK = 7

    /** The minutes of each day (since 1970) with [minutes] more on [today]; only the last week is kept. */
    fun started(studied: Map<Long, Int>, minutes: Int, today: Long): Map<Long, Int> =
        studied.filterKeys { it in today - WEEK + 1..today } + (today to (studied[today] ?: 0) + minutes)

    /** Ended [left] minutes early: they were counted at the start. */
    fun stopped(studied: Map<Long, Int>, left: Int): Map<Long, Int> {
        val day = studied.keys.maxOrNull() ?: return studied
        val minutes = studied.getValue(day) - left
        return if (minutes > 0) studied + (day to minutes) else studied - day
    }

    fun week(studied: Map<Long, Int>, today: Long): Int = studied.filterKeys { it in today - WEEK + 1..today }.values.sum()

    /** 130 -> "2 sa 10 dk". */
    fun written(minutes: Int): String = listOfNotNull(
        (minutes / 60).takeIf { it > 0 }?.let { "$it sa" },
        (minutes % 60).takeIf { it > 0 || minutes < 60 }?.let { "$it dk" },
    ).joinToString(" ")

    /** What was done, [left] minutes of it still to come; null when that is nothing. */
    fun summary(studied: Map<Long, Int>, left: Int, today: Long): String? {
        val done = if (left > 0) stopped(studied, left) else studied
        val week = week(done, today)
        if (week <= 0) return null
        val now = done[today] ?: 0
        return if (now == week) "Bugün ${written(now)}" else "Bugün ${written(now)}, 7 günde ${written(week)}"
    }

    private val ASKED = Regex("^(?:tini )?(?:(?:bugun|bu hafta) )?(?:ne kadar|kac (?:saat|dakika|dk)) (?:ders )?calistim$")

    /** Whether [folded] (small letters without Turkish signs) asks for [summary]. */
    fun isAsked(folded: String): Boolean = ASKED.matches(folded)

    /** Begun minutes count. 0 when it is over, or when a clock that was set back would make it endless. */
    fun minutesLeft(until: Long, now: Long): Int {
        val left = (until - now + MINUTE - 1) / MINUTE
        return if (left in 1..LENGTHS.max().toLong()) left.toInt() else 0
    }
}
