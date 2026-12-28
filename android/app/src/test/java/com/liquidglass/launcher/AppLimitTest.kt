package com.liquidglass.launcher

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.os.Process
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.liquidglass.launcher.data.backup.PhoneBackup
import com.liquidglass.launcher.model.BuiltInWidgetType
import com.liquidglass.launcher.model.HomeItem
import com.liquidglass.launcher.model.LauncherSettings
import com.liquidglass.launcher.ui.screens.home.LayoutEngine
import com.liquidglass.launcher.ui.screens.home.Overlay
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class AppLimitTest : LauncherFlows() {
    private fun allow() = shadowOf(app.getSystemService(AppOpsManager::class.java))
        .setMode(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), app.packageName, AppOpsManager.MODE_ALLOWED)

    @Test fun anAppOverItsLimitAsksFirst() = launcher {
        allow()
        val now = System.currentTimeMillis()
        val midnight = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        assumeTrue("too soon after midnight", now - midnight > 40 * 60_000)
        val usage = shadowOf(app.getSystemService(UsageStatsManager::class.java))
        usage.addEvent("com.example.game1", now - 30 * 60_000, UsageEvents.Event.ACTIVITY_RESUMED)
        usage.addEvent("com.example.game1", now - 10 * 60_000, UsageEvents.Event.ACTIVITY_PAUSED)
        usage.addEvent("com.example.game2", midnight - 26 * 3_600_000, UsageEvents.Event.ACTIVITY_RESUMED)
        usage.addEvent("com.example.game2", midnight - 25 * 3_600_000, UsageEvents.Event.ACTIVITY_PAUSED)

        vm.addBuiltInWidget(BuiltInWidgetType.SCREEN_TIME, 4, 2)
        settle()
        waitFor("may look") { vm.screenTime.value.allowed == true }
        val widget = LayoutEngine.widgets(vm.uiState.value.layout).filterIsInstance<HomeItem.BuiltInWidget>().first { it.type == BuiltInWidgetType.SCREEN_TIME }
        vm.onItemTap(widget, null)
        waitFor("the week") { vm.screenWeek.value != null }
        settle()
        val week = vm.screenWeek.value!!
        assertEquals(7, week.days.size)
        assertEquals(LocalDate.now(), week.days.last().first)
        assertEquals(listOf("Oyun 2" to 0L, "Oyun 1" to 20 * 60_000L), week.apps.map { it.first.label to it.second })
        rule.onNodeWithText("Oyun 1").performClick()
        settle()
        picture("screen-week")
        rule.onNodeWithText("15 dk").performClick()
        settle()
        rule.onNode(hasText("Sınır 15 dk", substring = true)).assertExists()
        val game = appOf("Oyun 1")
        assertEquals(mapOf(game.key to 15), vm.uiState.value.settings.appLimits)
        vm.dismissOverlay()
        settle()

        vm.onAppTap(game, null)
        settle()
        assertEquals("Bugünkü süren doldu", (vm.uiState.value.overlay as Overlay.FocusAsk).why)
        vm.dismissOverlay()
        // Another one has no limit, and a higher one is not reached.
        vm.onAppTap(appOf("Oyun 2"), null)
        settle()
        assertFalse(vm.uiState.value.overlay is Overlay.FocusAsk)
        vm.limitApp(game, 30)
        vm.onAppTap(game, null)
        settle()
        assertFalse(vm.uiState.value.overlay is Overlay.FocusAsk)
        vm.limitApp(game, 0)
        assertTrue(vm.uiState.value.settings.appLimits.isEmpty())
    }

    @Test fun theLimitsAreKeptButNotThoseOfHiddenApps() {
        assertTrue("appLimits" in PhoneBackup.KEYS)
        assertEquals(mapOf("a/b" to 15), LauncherSettings(appLimits = mapOf("a/b" to 15, "c/d" to 0, "e/f" to 5000)).sanitized().appLimits)
    }
}
