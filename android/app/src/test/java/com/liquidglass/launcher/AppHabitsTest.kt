package com.liquidglass.launcher

import com.liquidglass.launcher.data.apps.AppHabits
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class AppHabitsTest {
    private fun at(day: Int, hour: Int) = LocalDateTime.of(2026, 12, 1, hour, 10).plusDays(day.toLong())

    @Test fun eachHourHasItsApps() {
        var habits = AppHabits()
        repeat(5) { day ->
            habits = habits.withOpened("news", at(day, 8)).withOpened("chat", at(day, 13)).withOpened("film", at(day, 23))
        }
        assertEquals("news", habits.likelyAt(8).first())
        assertEquals("news", habits.likelyAt(7).first())
        assertEquals("chat", habits.likelyAt(13).first())
        assertEquals("midnight is close to 23", "film", habits.likelyAt(0).first())
        assertEquals(3, habits.likelyAt(18).size)
    }

    @Test fun oldHabitsFade() {
        var habits = AppHabits()
        repeat(6) { habits = habits.withOpened("old", at(0, 9)) }
        repeat(3) { habits = habits.withOpened("new", at(30, 9)) }
        assertEquals(listOf("new", "old"), habits.likelyAt(9))
        assertEquals("a clock set back forgets nothing", habits.day, habits.withOpened("x", at(2, 9)).day)
        assertEquals(setOf("last"), habits.withOpened("last", at(300, 9)).opened.keys)
    }

    @Test fun theNewestIsKeptWhenThereAreMany() {
        var habits = AppHabits()
        repeat(200) { app -> repeat(2) { habits = habits.withOpened("app$app", at(0, 9)) } }
        assertEquals(80, habits.opened.size)
        assertTrue("app199" in habits.opened)
    }
}
