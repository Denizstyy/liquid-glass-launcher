package com.liquidglass.launcher

import com.liquidglass.launcher.model.StudyTime
import com.liquidglass.tini.Words
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The minutes worked, kept by day. */
class StudyTimeTest {
    @Test fun daysAddUpAndOldOnesGo() {
        var done = StudyTime.started(mapOf(80L to 45, 94L to 60, 99L to 25), 45, today = 100)
        assertEquals(mapOf(94L to 60, 99L to 25, 100L to 45), done)
        done = StudyTime.started(done, 60, today = 100)
        assertEquals("Bugün 1 sa 45 dk, 7 günde 3 sa 10 dk", StudyTime.summary(done, 0, 100))
        assertEquals("what is to come does not count yet", "Bugün 1 sa, 7 günde 2 sa 25 dk", StudyTime.summary(done, 45, 100))
        assertEquals(85, StudyTime.stopped(done, 20)[100L])
        assertEquals("Bugün 0 dk, 7 günde 1 sa 45 dk", StudyTime.summary(mapOf(100L to 105), 0, 101))
        assertNull(StudyTime.summary(done, 0, 200))
        assertEquals("stopped at once", emptyMap<Long, Int>(), StudyTime.stopped(StudyTime.started(emptyMap(), 25, 100), 25))
        assertNull(StudyTime.summary(emptyMap(), 0, 100))
    }

    @Test fun tiniIsAsked() {
        listOf("bugün ne kadar çalıştım", "Bu hafta kaç saat ders çalıştım", "ne kadar çalıştım").forEach { assertTrue(it, StudyTime.isAsked(Words.fold(it))) }
        listOf("ne kadar çalışmalıyım", "bugün çalıştım").forEach { assertFalse(it, StudyTime.isAsked(Words.fold(it))) }
    }
}
