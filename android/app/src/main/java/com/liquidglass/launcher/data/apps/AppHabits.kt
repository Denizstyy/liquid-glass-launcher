package com.liquidglass.launcher.data.apps

import kotlinx.serialization.Serializable
import java.time.LocalDateTime
import kotlin.math.pow
import kotlin.math.roundToInt

private const val FADE = 0.92f
private const val MAX_APPS = 80

/**
 * Which apps are opened at which hour of the day. Every opening counts one; what is older counts
 * less from day to day, so that habits may change. Stays on this phone.
 */
@Serializable
data class AppHabits(
    /** The last day something was opened on, as an epoch day. */
    val day: Long = 0,
    /** By app key: how much, by hour. */
    val opened: Map<String, Map<Int, Float>> = emptyMap(),
) {
    fun withOpened(key: String, at: LocalDateTime): AppHabits {
        val today = at.toLocalDate().toEpochDay()
        val passed = if (opened.isEmpty()) 0 else (today - day).coerceIn(0, 365)
        val faded = if (passed == 0L) opened else faded(FADE.pow(passed.toInt()))
        val hours = faded[key].orEmpty()
        val now = faded + (key to hours + (at.hour to (hours[at.hour] ?: 0f) + 1f))
        val kept = if (now.size <= MAX_APPS) now else now.entries.sortedByDescending { if (it.key == key) Float.MAX_VALUE else it.value.values.sum() }.take(MAX_APPS).associate { it.key to it.value }
        return AppHabits(maxOf(today, day), kept)
    }

    private fun faded(by: Float) = opened.mapValues { (_, hours) -> hours.mapValues { (it.value * by * 100).roundToInt() / 100f }.filterValues { it >= 0.05f } }.filterValues { it.isNotEmpty() }

    fun without(key: String): AppHabits = if (key in opened) copy(opened = opened - key) else this

    /** How much each app is used, whatever the hour. */
    fun use(): Map<String, Float> = opened.mapValues { it.value.values.sum() }

    /** The apps most likely wanted at [hour], best first. */
    fun likelyAt(hour: Int): List<String> = opened.entries
        .map { (key, hours) -> key to hours.entries.fold(0f) { sum, (h, times) -> sum + times * nearness(h, hour) } }
        .sortedWith(compareByDescending<Pair<String, Float>> { it.second }.thenBy { it.first })
        .map { it.first }

    private fun nearness(a: Int, b: Int): Float = when (minOf((a - b).mod(24), (b - a).mod(24))) {
        0 -> 1f
        1 -> 0.6f
        2 -> 0.25f
        // What is opened all day long still comes before what was opened once.
        else -> 0.08f
    }
}
