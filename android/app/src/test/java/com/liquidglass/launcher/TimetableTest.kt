package com.liquidglass.launcher

import com.liquidglass.launcher.model.Lesson
import com.liquidglass.launcher.model.Timetable
import com.liquidglass.launcher.ui.widgets.lessonStatus
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.DayOfWeek
import java.time.ZoneId
import java.time.ZonedDateTime

class TimetableTest {

    private val monday = "09:20-10.00 Fizik\n8.30 Matematik\nKitapları getir\n13.00 Tarih\n25.10 Olmaz"
    private val week = Timetable.withDay(Timetable.withDay("", DayOfWeek.WEDNESDAY, "10.00"), DayOfWeek.MONDAY, monday)

    /** 28 December 2026 is a Monday. */
    private fun at(day: Int, hour: Int, minute: Int) = ZonedDateTime.of(2026, 12, 28 + day, hour, minute, 0, 0, ZoneId.of("Europe/Istanbul"))

    @Test fun linesAreRead() {
        assertEquals(
            listOf(
                Lesson("Matematik", 510, null), Lesson("Fizik", 560, 600), Lesson("Tarih", 780, null),
                Lesson("Kitapları getir", null, null), Lesson("25.10 Olmaz", null, null),
            ),
            Timetable.lessons(week, DayOfWeek.MONDAY),
        )
        assertEquals(listOf(Lesson("Ders", 600, null)), Timetable.lessons(week, DayOfWeek.WEDNESDAY))
        assertEquals(monday, Timetable.textOf(week, DayOfWeek.MONDAY))
        assertEquals("", Timetable.textOf(week, DayOfWeek.SUNDAY))
        assertEquals("a day is emptied", "#3\n10.00", Timetable.withDay(week, DayOfWeek.MONDAY, " \n"))
        assertEquals("no line can start another day", "#1\na\nb\n#3\n10.00", Timetable.withDay(week, DayOfWeek.MONDAY, "a\n#2\nb"))
    }

    @Test fun whatIsOnIsTold() {
        val text = Timetable.withDay(week, DayOfWeek.MONDAY, "08.30 Matematik\n09.20-10.00 Fizik\n13.00 Tarih")
        fun status(hour: Int, minute: Int) = lessonStatus(text, DayOfWeek.MONDAY, at(0, hour, minute))
        assertEquals("başlamasına 1 sa 30 dk", status(7, 0))
        assertEquals("bitmesine 50 dk", status(8, 30))
        assertEquals("bitmesine 1 dk", status(9, 59))
        assertEquals("başlamasına 3 sa", status(10, 0))
        assertEquals("bitmesine 30 dk", status(13, 30))
    }

    @Test fun afterTheLastLessonTheNextDayIsShown() {
        val text = "#1\n08.30 Matematik\n#2\nKitap"
        fun shown(day: Int, hour: Int) = Timetable.shownDay(text, at(day, hour, 0).dayOfWeek, hour * 60)
        assertEquals(DayOfWeek.MONDAY, shown(0, 9))
        assertEquals(DayOfWeek.TUESDAY, shown(0, 10))
        assertEquals("what has no time lasts all day", DayOfWeek.TUESDAY, shown(1, 23))
        assertEquals(DayOfWeek.MONDAY, shown(2, 9))
        assertEquals("only one day in the week", DayOfWeek.MONDAY, Timetable.shownDay("#1\n08.30 Matematik", DayOfWeek.MONDAY, 1200))
        assertEquals(null, Timetable.shownDay("", DayOfWeek.MONDAY, 0))
    }
}
