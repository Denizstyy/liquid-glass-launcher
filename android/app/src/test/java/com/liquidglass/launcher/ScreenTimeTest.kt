package com.liquidglass.launcher

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.os.Process
import android.provider.Settings
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import com.liquidglass.launcher.data.apps.ScreenTime
import com.liquidglass.launcher.data.apps.ScreenTime.Event
import com.liquidglass.launcher.model.BuiltInWidgetType
import com.liquidglass.launcher.model.HomeItem
import com.liquidglass.launcher.ui.screens.home.LayoutEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class ScreenTimeTest : LauncherFlows() {
    private fun opens(at: Long, app: String, activity: String = "A") = Event(at, app, activity, opens = true)
    private fun leaves(at: Long, app: String, activity: String = "A") = Event(at, app, activity, opens = false)
    private fun off(at: Long) = Event(at, null, null, opens = false)
    private fun sum(vararg events: Event) = ScreenTime.sum(events.toList(), 0, 100)

    @Test fun addsUpWhatWasInFront() {
        assertEquals(mapOf("a" to 20L), sum(opens(10, "a"), leaves(30, "a")))
        // Still open now.
        assertEquals(mapOf("a" to 90L), sum(opens(10, "a")))
        // Open since yesterday.
        assertEquals(mapOf("a" to 30L), sum(leaves(30, "a")))
        // From one of its pages to the next: the first leaves after the second came.
        assertEquals(mapOf("a" to 40L), sum(opens(10, "a", "A"), opens(20, "a", "B"), leaves(21, "a", "A"), leaves(50, "a", "B")))
        // The next app comes before the last one says goodbye.
        assertEquals(mapOf("a" to 10L, "b" to 30L), sum(opens(10, "a"), opens(20, "b"), leaves(22, "a"), leaves(50, "b")))
        // The screen went off, and nobody left.
        assertEquals(mapOf("a" to 10L), sum(opens(10, "a"), off(20)))
        assertEquals(emptyMap<String, Long>(), sum())
    }

    @Test fun theWidgetAsksAndThenShows() = launcher {
        val ops = shadowOf(app.getSystemService(AppOpsManager::class.java))
        ops.setMode(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), app.packageName, AppOpsManager.MODE_IGNORED)
        vm.addBuiltInWidget(BuiltInWidgetType.SCREEN_TIME, 4, 2)
        settle()
        rule.onNode(hasText("Kullanım erişimi için dokun")).assertExists()
        val widget = LayoutEngine.widgets(vm.uiState.value.layout).filterIsInstance<HomeItem.BuiltInWidget>().first { it.type == BuiltInWidgetType.SCREEN_TIME }
        vm.onItemTap(widget, null)
        settle()
        assertEquals(Settings.ACTION_USAGE_ACCESS_SETTINGS, shadowOf(app).nextStartedActivity.action)

        val now = System.currentTimeMillis()
        val usage = shadowOf(app.getSystemService(UsageStatsManager::class.java))
        // Since midnight, whenever this runs.
        val day = java.time.LocalDate.now().atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        val part = (now - day) / 10
        usage.addEvent("com.example.game1", day + part, UsageEvents.Event.ACTIVITY_RESUMED)
        usage.addEvent("com.example.game2", day + 6 * part, UsageEvents.Event.ACTIVITY_RESUMED)
        usage.addEvent("com.example.gone", day + 8 * part, UsageEvents.Event.ACTIVITY_RESUMED)
        usage.addEvent("com.example.gone", day + 9 * part, UsageEvents.Event.ACTIVITY_PAUSED)
        ops.setMode(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), app.packageName, AppOpsManager.MODE_ALLOWED)
        vm.refreshScreenTime()
        waitFor("the times") { vm.screenTime.value.top.size == 2 }
        settle()
        val shown = vm.screenTime.value
        assertEquals(listOf("Oyun 1", "Oyun 2"), shown.top.map { it.first.label })
        // What is not in the list of apps is left out.
        assertTrue("${shown.today}", shown.today in 7 * part - 1000..7 * part + 1000)
        rule.onNode(hasText(ScreenTime.written(shown.today))).assertExists()
        vm.addBuiltInWidget(BuiltInWidgetType.SCREEN_TIME, 2, 2)
        settle()
        assertTrue(rule.onAllNodes(hasContentDescription("Oyun 1")).fetchSemanticsNodes().isNotEmpty())
        picture("screen-time")
        // A hidden app is not told on.
        vm.hideApp(appOf("Oyun 1"))
        vm.refreshScreenTime()
        waitFor("one less") { vm.screenTime.value.top.map { it.first.label } == listOf("Oyun 2") }
    }
}
