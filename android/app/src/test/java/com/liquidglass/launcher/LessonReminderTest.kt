package com.liquidglass.launcher

import android.app.AlarmManager
import android.app.NotificationManager
import com.liquidglass.launcher.model.BuiltInWidgetType
import com.liquidglass.launcher.model.HomeItem
import com.liquidglass.launcher.model.LessonReminders
import com.liquidglass.launcher.reminder.LessonReminder
import com.liquidglass.launcher.reminder.TodoReminder
import com.liquidglass.launcher.ui.screens.home.LayoutEngine
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class LessonReminderTest : LauncherFlows() {
    private val zone = ZoneId.of("Europe/Istanbul")
    /** A Monday. */
    private val monday = LocalDate.of(2026, 12, 28)
    private val week = "#1\n08.30 Matematik\n09.20 Fizik\nKulüp\n#3\n10.00 Tarih"
    private fun at(day: LocalDate, hour: Int, minute: Int) = ZonedDateTime.of(day.atTime(hour, minute), zone)

    @Test fun findsTheNextLesson() {
        fun next(which: LessonReminders, now: ZonedDateTime) = LessonReminder.next(listOf(week), which, now)?.let { "${it.at.dayOfWeek} ${it.lesson.name}" }
        assertEquals("MONDAY Matematik", next(LessonReminders.ALL, at(monday, 7, 0)))
        assertEquals("MONDAY Fizik", next(LessonReminders.ALL, at(monday, 8, 30)))
        assertEquals("WEDNESDAY Tarih", next(LessonReminders.FIRST, at(monday, 8, 30)))
        // The same lesson, a week later.
        assertEquals("MONDAY Matematik", next(LessonReminders.ALL, at(monday.plusDays(2), 11, 0)))
        assertNull(next(LessonReminders.OFF, at(monday, 7, 0)))
        assertNull(LessonReminder.next(listOf("#1\nKulüp"), LessonReminders.ALL, at(monday, 7, 0)))
    }

    @Test fun saysWhatComes() {
        fun said(which: LessonReminders, now: ZonedDateTime) = LessonReminder.next(listOf(week), which, now)!!.let { LessonReminder.title(it) + " / " + LessonReminder.text(it, which) }
        assertEquals("08.30 · Matematik / Sonra 09.20 Fizik", said(LessonReminders.ALL, at(monday, 7, 0)))
        assertEquals("09.20 · Fizik / Bugünün son dersi", said(LessonReminders.ALL, at(monday, 9, 0)))
        assertEquals("08.30 · Matematik / Sonra Fizik", said(LessonReminders.FIRST, at(monday, 7, 0)))
    }

    @Test fun itIsSetAndToldOnce() = launcher {
        val alarms = shadowOf(app.getSystemService(AlarmManager::class.java))
        val shown = shadowOf(app.getSystemService(NotificationManager::class.java))
        fun alarm() = alarms.scheduledAlarms.firstOrNull { shadowOf(it.operation).savedIntent.component?.className?.endsWith("LessonReminderReceiver") == true }
        fun pass() = org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(100))
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        vm.addBuiltInWidget(BuiltInWidgetType.TIMETABLE, 4, 2)
        settle()
        picture("lesson-remind")
        vm.setLessonReminders(LessonReminders.ALL)
        vm.dismissOverlay()
        settle()
        assertNull("nothing to tell yet", alarm())
        val widget = LayoutEngine.widgets(vm.uiState.value.layout).filterIsInstance<HomeItem.BuiltInWidget>().first { it.type == BuiltInWidgetType.TIMETABLE }
        vm.setWidgetText(widget.id, week)
        waitFor("the alarm") { pass(); alarm() != null }

        fun ring(now: ZonedDateTime) {
            var done = false
            app.container.appScope.launch {
                LessonReminder.run(app, now)
                done = true
            }
            waitFor("the alarm to be dealt with") { done }
        }
        fun titles() = shown.allNotifications.map { it.extras.getCharSequence("android.title").toString() }
        ring(at(monday, 8, 16))
        assertEquals(listOf("08.30 · Matematik"), titles())
        assertEquals("the next one", at(monday, 9, 5).toInstant().toEpochMilli(), alarm()!!.triggerAtMs)
        app.getSystemService(NotificationManager::class.java).cancelAll()
        ring(at(monday, 8, 18))
        assertEquals("only once", emptyList<String>(), titles())
        ring(at(monday, 9, 10))
        assertEquals(listOf("09.20 · Fizik"), titles())

        vm.setLessonReminders(LessonReminders.OFF)
        waitFor("no more alarm") { pass(); alarm() == null }
    }

    @Test fun thePermissionIsForWhatAskedForIt() = launcher {
        shadowOf(app).denyPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        vm.setLessonReminders(LessonReminders.FIRST)
        settle()
        assertEquals(LessonReminders.OFF, vm.uiState.value.settings.lessonReminders)
        vm.onMayNotify(true)
        settle()
        assertEquals(LessonReminders.FIRST, vm.uiState.value.settings.lessonReminders)
        assertEquals(false, vm.uiState.value.settings.remindTodos)
        assertEquals(false, TodoReminder.mayNotify(app))
    }
}
