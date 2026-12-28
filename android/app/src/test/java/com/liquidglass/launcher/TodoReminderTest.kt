package com.liquidglass.launcher

import android.app.AlarmManager
import android.app.NotificationManager
import com.liquidglass.launcher.model.BuiltInWidgetType
import com.liquidglass.launcher.model.HomeItem
import com.liquidglass.launcher.reminder.TodoReminder
import com.liquidglass.launcher.ui.screens.home.LayoutEngine
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class TodoReminderTest : LauncherFlows() {
    private val zone = ZoneId.of("Europe/Istanbul")
    private val today = LocalDate.of(2026, 12, 28)

    @Test fun rings_every_evening() {
        assertEquals("2026-12-28T19:00", TodoReminder.next(today.atTime(8, 0).atZone(zone)).toLocalDateTime().toString())
        assertEquals("2026-12-29T19:00", TodoReminder.next(today.atTime(19, 0).atZone(zone)).toLocalDateTime().toString())
        assertEquals("2026-12-29T19:00", TodoReminder.next(today.atTime(23, 59).atZone(zone)).toLocalDateTime().toString())
    }

    @Test fun tells_only_what_cannot_wait() {
        fun widget(type: BuiltInWidgetType, text: String) = HomeItem.BuiltInWidget("$type", type, text = text)
        val widgets = listOf(
            widget(BuiltInWidgetType.TODO, "Süt al\nTarih 29 aralık\n✓ Kimya 29 aralık\nFizik 30 aralık\nKitap 27 aralık"),
            widget(BuiltInWidgetType.NOTE, "Not 29 aralık"),
        )
        assertEquals(listOf("Kitap (1 gün geçti)", "Tarih (yarın)"), TodoReminder.due(widgets, today))
    }

    @Test fun itIsSetAndToldWhenTurnedOn() = launcher {
        val alarms = shadowOf(app.getSystemService(AlarmManager::class.java))
        val shown = shadowOf(app.getSystemService(NotificationManager::class.java))
        fun set() = alarms.scheduledAlarms.any { shadowOf(it.operation).savedIntent.component?.className?.endsWith("TodoReminderReceiver") == true }
        // What is changed is written after a quarter of a second, and time stands still here.
        fun pass() = org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(100))
        assertFalse(set())
        vm.onMayNotify(true)
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        waitFor("the alarm") { pass(); set() }

        vm.addBuiltInWidget(BuiltInWidgetType.TODO, 4, 2)
        settle()
        picture("todo-remind")
        vm.dismissOverlay()
        settle()
        val widget = LayoutEngine.widgets(vm.uiState.value.layout).filterIsInstance<HomeItem.BuiltInWidget>().first { it.type == BuiltInWidgetType.TODO }
        vm.setWidgetText(widget.id, "Fizik ödevi 29 aralık\nSüt al")
        settle()
        fun ring() {
            var done = false
            app.container.appScope.launch {
                TodoReminder.run(app, ZonedDateTime.of(today.atTime(19, 1), zone))
                done = true
            }
            waitFor("the evening") { done }
        }
        waitFor("it to be told") { pass(); ring(); shown.allNotifications.any { it.extras.getCharSequence("android.text").toString() == "Fizik ödevi (yarın)" } }

        vm.setRemindTodos(false)
        waitFor("no more alarm") { pass(); !set() }
    }
}
