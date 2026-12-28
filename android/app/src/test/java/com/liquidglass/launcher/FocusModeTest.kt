package com.liquidglass.launcher

import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import com.liquidglass.launcher.model.BuiltInWidgetType
import com.liquidglass.launcher.model.FocusMode
import com.liquidglass.launcher.model.HomeItem
import com.liquidglass.launcher.ui.screens.home.LayoutEngine
import com.liquidglass.launcher.ui.screens.home.Overlay
import org.junit.Assert.assertEquals


import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.time.LocalDate

/** Apps that distract open only after a question. */
@RunWith(RobolectricTestRunner::class)
class FocusModeTest : LauncherFlows() {

    private fun started() = generateSequence { shadowOf(app).nextStartedActivity }.mapNotNull { it.component?.packageName }.filter { "example" in it }.toList()

    private fun tap(label: String) {
        rule.onNode(hasText(label)).performTouchInput { click() }
        settle()
    }

    @Test fun aChosenAppWaitsForAnAnswer() = launcher {
        vm.updateSettings { it.copy(focusMode = FocusMode.ON) }
        vm.openFocusApps()
        settle()
        picture("focus-apps")
        tap("Oyun 1")
        assertEquals(listOf(appOf("Oyun 1").key), vm.uiState.value.settings.focusApps)
        vm.dismissOverlay()
        assertEquals(Overlay.Settings, vm.uiState.value.overlay)
        vm.openLockPrivateApps()
        settle()
        tap("Oyun 2")
        assertEquals(listOf(appOf("Oyun 2").key), vm.uiState.value.settings.lockPrivateApps)
        vm.dismissOverlay()
        assertEquals(Overlay.Settings, vm.uiState.value.overlay)
        vm.dismissOverlay()
        settle()
        started()

        vm.onAppTap(appOf("Notlar"), null)
        settle()
        assertEquals(listOf("com.example.notes"), started())

        vm.onAppTap(appOf("Oyun 1"), null)
        assertEquals(Overlay.FocusAsk("Oyun 1", "Odak modu açık"), vm.uiState.value.overlay)
        rule.mainClock.advanceTimeBy(600)
        picture("focus-ask")
        assertEquals(emptyList<String>(), started())
        tap("Vazgeç")
        assertEquals(Overlay.None, vm.uiState.value.overlay)
        assertEquals(emptyList<String>(), started())

        vm.onAppTap(appOf("Oyun 1"), null)
        repeat(4) { settle() }
        tap("Yine de aç")
        assertEquals(listOf("com.example.game1"), started())
        // Not asked again right after.
        vm.onAppTap(appOf("Oyun 1"), null)
        settle()
        assertEquals(listOf("com.example.game1"), started())
    }

    @Test fun onlyInLessons() = launcher {
        vm.updateSettings { it.copy(focusMode = FocusMode.LESSONS, focusApps = listOf(appOf("Oyun 1").key)) }
        vm.onAppTap(appOf("Oyun 1"), null)
        settle()
        assertEquals(listOf("com.example.game1"), started())

        vm.addBuiltInWidget(BuiltInWidgetType.TIMETABLE, 4, 2)
        settle()
        val widget = LayoutEngine.widgets(vm.uiState.value.layout).filterIsInstance<HomeItem.BuiltInWidget>().single { it.type == BuiltInWidgetType.TIMETABLE }
        vm.setLessons(widget.id, LocalDate.now().dayOfWeek, "00.00-23.59 Matematik")
        vm.onAppTap(appOf("Oyun 1"), null)
        settle()
        assertEquals(Overlay.FocusAsk("Oyun 1", "Şu an Matematik dersindesin"), vm.uiState.value.overlay)
        assertEquals(emptyList<String>(), started())
    }

    @Test fun whileThereIsWorkToDo() = launcher {
        assertEquals(25, com.liquidglass.launcher.model.StudyTime.minutesLeft(com.liquidglass.launcher.model.StudyTime.endOf(25, 1_000), 1_000))
        assertEquals(1, com.liquidglass.launcher.model.StudyTime.minutesLeft(1_001, 1_000))
        assertEquals(0, com.liquidglass.launcher.model.StudyTime.minutesLeft(1_000, 1_000))
        assertEquals("the clock was set back", 0, com.liquidglass.launcher.model.StudyTime.minutesLeft(1_000L * 60 * 60 * 24, 1_000))

        vm.updateSettings { it.copy(focusApps = listOf(appOf("Oyun 1").key)) }
        vm.addBuiltInWidget(BuiltInWidgetType.STUDY, 4, 2)
        settle()
        picture("study")
        rule.onNode(androidx.compose.ui.test.hasContentDescription("25 dakika çalış")).performTouchInput { click() }
        settle()
        val ring = generateSequence { shadowOf(app).nextStartedActivity }.single { it.action == android.provider.AlarmClock.ACTION_SET_TIMER }
        assertEquals(1500, ring.getIntExtra(android.provider.AlarmClock.EXTRA_LENGTH, 0))
        picture("study-on")
        vm.onAppTap(appOf("Oyun 1"), null)
        settle()
        assertEquals(Overlay.FocusAsk("Oyun 1", "Çalışmanın bitmesine 25 dk var"), vm.uiState.value.overlay)
        vm.dismissOverlay()
        settle()
        tap("Bitir")
        settle()
        assertEquals("nothing was done yet", emptyMap<Long, Int>(), vm.uiState.value.settings.studied)
        val today = java.time.LocalDate.now().toEpochDay()
        vm.updateSettings { it.copy(studied = mapOf(today - 1 to 60, today to 70)) }
        settle()
        rule.onNodeWithText("Bugün 1 sa 10 dk, 7 günde 2 sa 10 dk").assertIsDisplayed()
        picture("study-done")
        vm.onAppTap(appOf("Oyun 1"), null)
        settle()
        assertEquals(listOf("com.example.game1"), started())
    }
}
