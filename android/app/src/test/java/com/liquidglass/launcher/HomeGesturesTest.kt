package com.liquidglass.launcher

import android.content.Intent
import android.provider.AlarmClock
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import com.liquidglass.launcher.model.BuiltInWidgetType
import com.liquidglass.launcher.model.HomeItem
import com.liquidglass.launcher.model.SwipeDownAction
import com.liquidglass.launcher.ui.screens.home.Overlay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

/** What pulling, tapping a widget and the letters of the App Library do. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w393dp-h851dp-440dpi")
class HomeGesturesTest : LauncherFlows() {

    private fun pull() {
        rule.onRoot().performTouchInput { swipeDown(startY = height * 0.45f, endY = height * 0.7f) }
        settle()
    }

    @Test
    fun pullingDownDoesWhatWasChosen() = launcher {
        ShadowToast.reset() // the fresh home screen was announced
        pull()
        assertEquals(Overlay.Search, vm.uiState.value.overlay)
        vm.closeSearch()
        settle()
        for (choice in listOf(SwipeDownAction.NOTIFICATIONS, SwipeDownAction.NONE)) {
            vm.updateSettings { it.copy(swipeDown = choice) }
            settle()
            pull()
            assertEquals("$choice", Overlay.None, vm.uiState.value.overlay)
            assertNull("$choice complained", ShadowToast.getTextOfLatestToast())
        }
    }

    @Test
    fun tappingAWidgetOpensWhatItShows() = launcher {
        val clock = vm.uiState.value.layout.pages[0].items.first { it is HomeItem.BuiltInWidget }
        vm.onItemTap(clock, null)
        settle()
        assertEquals(AlarmClock.ACTION_SHOW_ALARMS, shadowOf(app).nextStartedActivity?.action)
        vm.onItemTap(HomeItem.BuiltInWidget("b", BuiltInWidgetType.BATTERY_SEARCH), null)
        settle()
        assertEquals(Intent.ACTION_POWER_USAGE_SUMMARY, shadowOf(app).nextStartedActivity?.action)
    }

    @Test
    fun slidingOverTheLettersJumpsThroughTheLibrary() {
        "ABCÇDEFGHIİKLMNOPRSŞTUVYZ".forEach { c -> repeat(3) { installed += "com.letters.app${c.code}n$it" to "$c uygulama $it" } }
        launcher {
            vm.onSwipeUp()
            settle()
            onScreen("A–Z").performTouchInput { down(center); up() }
            settle()
            picture("library-letters")
            onScreen("A uygulama 0").assertExists()
            rule.onRoot().performTouchInput {
                down(Offset(width - 29.dpPx, height * 0.3f))
                moveTo(Offset(width - 29.dpPx, height * 0.75f))
            }
            settle()
            picture("library-letters-end")
            rule.onRoot().performTouchInput { up() }
            assertTrue(rule.onAllNodes(androidx.compose.ui.test.hasText("A uygulama 0")).fetchSemanticsNodes().isEmpty())
        }
    }
}
