package com.liquidglass.launcher.model

/** Some time to work in, kept as the moment it ends. */
object StudyTime {
    /** In minutes. */
    val LENGTHS = listOf(25, 45, 60)
    private const val MINUTE = 60_000L

    fun endOf(minutes: Int, now: Long): Long = now + minutes * MINUTE

    /** Begun minutes count. 0 when it is over, or when a clock that was set back would make it endless. */
    fun minutesLeft(until: Long, now: Long): Int {
        val left = (until - now + MINUTE - 1) / MINUTE
        return if (left in 1..LENGTHS.max().toLong()) left.toInt() else 0
    }
}
