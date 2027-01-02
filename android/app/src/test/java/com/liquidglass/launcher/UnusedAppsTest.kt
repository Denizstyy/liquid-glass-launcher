package com.liquidglass.launcher

import android.app.AppOpsManager
import android.content.Intent
import android.os.Process
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.liquidglass.launcher.model.AppCategory
import com.liquidglass.launcher.model.AppInfo
import com.liquidglass.launcher.model.BuiltInWidgetType
import com.liquidglass.launcher.model.HomeItem
import com.liquidglass.launcher.model.UnusedApps
import com.liquidglass.launcher.ui.screens.home.LayoutEngine
import com.liquidglass.launcher.ui.screens.home.Overlay
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class UnusedAppsTest : LauncherFlows() {
    private val day = 86_400_000L
    private val now = 1000 * day

    private fun one(name: String, installed: Long, preinstalled: Boolean = false, user: Long = 0) =
        AppInfo("$user$name/A", name, "A", name, AppCategory.entries.first(), preinstalled, installed, installed, user = user)

    @Test fun onlyWhatTheUserPutThereAndLeftAlone() {
        val apps = listOf(
            one("daily", 100 * day), one("old", 100 * day), one("never", 100 * day), one("new", now - 5 * day),
            one("system", 0, preinstalled = true), one("copy", 100 * day, user = 10), one("unseen", 100 * day),
        )
        val last = mapOf("daily" to now - day, "old" to now - 45 * day, "system" to now - 400 * day, "unseen" to 0L)
        assertEquals(listOf("never" to null, "unseen" to null, "old" to now - 45 * day), UnusedApps.of(apps, last, now).map { it.first.label to it.second })
    }

    @Test fun itIsWrittenForPeople() {
        assertEquals("Son bir yılda açılmadı", UnusedApps.written(null, now))
        assertEquals("45 gündür açılmadı", UnusedApps.written(now - 45 * day, now))
        assertEquals("3 aydır açılmadı", UnusedApps.written(now - 95 * day, now))
        assertEquals("1 MB", UnusedApps.size(20))
        assertEquals("312 MB", UnusedApps.size(312_900_000))
        assertEquals("1,3 GB", UnusedApps.size(1_260_000_000))
    }

    @Test fun theListOpensFromTheScreenTime() = launcher {
        shadowOf(app.getSystemService(AppOpsManager::class.java))
            .setMode(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), app.packageName, AppOpsManager.MODE_ALLOWED)
        vm.addBuiltInWidget(BuiltInWidgetType.SCREEN_TIME, 4, 2)
        settle()
        waitFor("may look") { vm.screenTime.value.allowed == true }
        vm.onItemTap(LayoutEngine.widgets(vm.uiState.value.layout).filterIsInstance<HomeItem.BuiltInWidget>().first { it.type == BuiltInWidgetType.SCREEN_TIME }, null)
        waitFor("the week") { vm.screenWeek.value != null }
        settle()
        rule.onNodeWithText("Açmadığın uygulamalar").performClick()
        waitFor("the list") { vm.unusedApps.value != null }
        settle()
        assertEquals(Overlay.UnusedApps, vm.uiState.value.overlay)
        rule.onNode(hasText("Klavye", substring = true)).assertExists()
        rule.onNode(hasContentDescription("Oyun 1: kaldır")).performClick()
        settle()
        // Android's own question lies over it.
        assertEquals("package:com.example.game1", generateSequence { shadowOf(app).nextStartedActivity }.first { it.action == Intent.ACTION_DELETE }.dataString)
        assertEquals(Overlay.UnusedApps, vm.uiState.value.overlay)
        picture("unused-apps")
    }
}
