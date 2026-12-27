package com.liquidglass.launcher

import android.appwidget.AppWidgetProviderInfo
import android.content.Intent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.liquidglass.launcher.model.BuiltInWidgetType
import com.liquidglass.launcher.model.GridConfig
import com.liquidglass.launcher.model.HomeItem
import com.liquidglass.launcher.model.HomePage
import com.liquidglass.launcher.model.LauncherLayout
import com.liquidglass.launcher.model.WorldCity
import com.liquidglass.launcher.ui.screens.home.LayoutEngine
import com.liquidglass.launcher.ui.screens.home.Overlay
import com.liquidglass.launcher.ui.screens.home.SpanLimits
import com.liquidglass.launcher.ui.screens.home.spanLimits
import com.liquidglass.launcher.ui.widgets.monthWeeks
import com.liquidglass.launcher.ui.widgets.zoneDifference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/** Resizing widgets, the calendar and the world clock. */
@RunWith(RobolectricTestRunner::class)
class WidgetFlowsTest : LauncherFlows() {

    private val state get() = vm.uiState.value
    private fun widget(type: BuiltInWidgetType) =
        state.layout.pages.flatMap { it.items }.filterIsInstance<HomeItem.BuiltInWidget>().first { it.type == type }

    @Test fun aWidgetIsResizedByItsCorner() = launcher {
        val clock = widget(BuiltInWidgetType.CLOCK_DATE)
        assertEquals(4 to 2, clock.spanX to clock.spanY)
        vm.enterJiggle()
        settle()
        picture("widget-grip")
        fun drag(x: Float, y: Float) {
            rule.onNode(hasContentDescription("Widget'ı boyutlandır")).performTouchInput {
                down(center)
                // The grip follows the corner, so its own coordinates move; steps are small and many.
                moveBy(Offset(x / 2, y / 2))
            }
            settle()
            rule.onNode(hasContentDescription("Widget'ı boyutlandır")).performTouchInput { up() }
            settle()
        }
        drag(-380.dpPx, 0f)
        widget(BuiltInWidgetType.CLOCK_DATE).let { assertEquals(2 to 2, it.spanX to it.spanY) }
        assertTrue("edit mode goes on", state.isJiggleMode)
        assertEquals("the widget stays where it was", clock.x to clock.y, widget(BuiltInWidgetType.CLOCK_DATE).let { it.x to it.y })
        drag(0f, 240.dpPx)
        widget(BuiltInWidgetType.CLOCK_DATE).let { assertEquals(2 to 3, it.spanX to it.spanY) }
    }

    @Test fun growingStopsAtItsNeighbours() {
        val grid = GridConfig(4, 6)
        val widget = HomeItem.BuiltInWidget("w", BuiltInWidgetType.CLOCK_DATE, 0, 0, 2, 2)
        val layout = LauncherLayout(pages = listOf(HomePage("p", listOf(widget, HomeItem.App("a", "k", 3, 0)))))
        fun size(x: Int, y: Int) = LayoutEngine.resizeWidget(layout, "w", x, y, grid).pages[0].items.first().let { it.spanX to it.spanY }
        assertEquals(3 to 2, size(3, 2))
        assertEquals("only downwards", 2 to 3, size(4, 3))
        assertEquals("not at all", 2 to 2, size(4, 2))
        assertEquals("not off the page", 2 to 2, size(2, 7))
    }

    @Test fun anAppsWidgetKeepsToWhatItAllows() {
        val grid = GridConfig(4, 6)
        val item = HomeItem.AndroidWidget("w", 1, "a/b", 0, 0, 2, 2)
        val info = AppWidgetProviderInfo().apply {
            resizeMode = AppWidgetProviderInfo.RESIZE_HORIZONTAL
            minWidth = 180
            minResizeWidth = 90
        }
        assertEquals(SpanLimits(1..4, 2..2), spanLimits(item, info, 100f, 100f, grid))
        info.resizeMode = AppWidgetProviderInfo.RESIZE_NONE
        assertTrue(spanLimits(item, info, 100f, 100f, grid).isFixed)
        assertTrue(spanLimits(item, null, 100f, 100f, grid).isFixed)
    }

    @Test fun theCalendarAndTheWorldClockOpenOnATap() = launcher {
        vm.addBuiltInWidget(BuiltInWidgetType.CALENDAR, 4, 2)
        vm.addBuiltInWidget(BuiltInWidgetType.WORLD_CLOCK, 4, 2)
        settle()
        picture("widgets-new")
        rule.onNode(hasContentDescription("Takvim, bugün", substring = true)).performTouchInput { down(center); up() }
        settle()
        assertTrue(generateSequence { shadowOf(app).nextStartedActivity }.any { it.categories?.contains(Intent.CATEGORY_APP_CALENDAR) == true })

        rule.onNodeWithText("Tokyo", useUnmergedTree = true).performTouchInput { down(center); up() }
        settle()
        assertEquals(Overlay.WorldCities, state.overlay)
        picture("world-cities")
        vm.toggleWorldCity(WorldCity.PARIS)
        assertEquals("four are enough", WorldCity.DEFAULT, state.settings.worldCities)
        rule.onNode(hasText("Londra") and isToggleable()).assertIsDisplayed().performClick()
        settle()
        vm.toggleWorldCity(WorldCity.PARIS)
        assertEquals(listOf("NEW_YORK", "TOKYO", "SYDNEY", "PARIS"), state.settings.worldCities)

        vm.dismissOverlay()
        vm.resizeWidget(widget(BuiltInWidgetType.CALENDAR).id, 2, 2)
        vm.resizeWidget(widget(BuiltInWidgetType.WORLD_CLOCK).id, 2, 2)
        settle()
        picture("widgets-small")
    }

    @Test fun monthsStartOnMonday() {
        val december = monthWeeks(LocalDate.of(2026, 12, 27))
        assertEquals(listOf(null, 1, 2, 3, 4, 5, 6), december.first())
        assertEquals(listOf(28, 29, 30, 31, null, null, null), december.last())
        assertEquals(4, monthWeeks(LocalDate.of(2027, 2, 1)).size)
        assertEquals(6, monthWeeks(LocalDate.of(2026, 8, 1)).size)
    }

    @Test fun differencesAreToldInHoursAndDays() {
        val here = ZonedDateTime.of(2026, 12, 27, 22, 0, 0, 0, ZoneId.of("Europe/Istanbul"))
        fun to(city: WorldCity) = zoneDifference(here, here.withZoneSameInstant(ZoneId.of(city.zone)))
        assertEquals("−3 sa", to(WorldCity.LONDON))
        assertEquals("+6 sa, yarın", to(WorldCity.TOKYO))
        assertEquals("+2,5 sa, yarın", to(WorldCity.DELHI))
        assertEquals("Aynı saat", to(WorldCity.MOSCOW))
        val early = here.withHour(3)
        assertEquals("−8 sa, dün", zoneDifference(early, early.withZoneSameInstant(ZoneId.of("America/New_York"))))
    }
}
