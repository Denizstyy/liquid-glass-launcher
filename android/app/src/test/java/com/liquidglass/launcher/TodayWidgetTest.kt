package com.liquidglass.launcher

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import com.liquidglass.launcher.model.BuiltInWidgetType
import com.liquidglass.launcher.model.HomeItem
import com.liquidglass.launcher.ui.widgets.dayLines
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TodayWidgetTest : LauncherFlows() {
    private val monday = LocalDate.of(2026, 12, 28)
    private fun widget(type: BuiltInWidgetType, text: String, day: LocalDate? = null) = HomeItem.BuiltInWidget("$type$text", type, text = text, day = day?.toEpochDay())

    @Test fun theDayIsPutTogetherFromTheOtherWidgets() {
        val widgets = listOf(
            widget(BuiltInWidgetType.COUNTDOWN, "Tatil", monday.plusDays(25)),
            widget(BuiltInWidgetType.COUNTDOWN, "Sınav", monday.plusDays(3)),
            widget(BuiltInWidgetType.COUNTDOWN, "Geçti", monday.minusDays(1)),
            widget(BuiltInWidgetType.COUNTDOWN, "Çok uzak", monday.plusDays(200)),
            widget(BuiltInWidgetType.TODO, "Süt al\nTarih 29 aralık\n✓ Kimya 28 aralık\nKitap 27 aralık\nMüzik 9 ocak"),
            widget(BuiltInWidgetType.TIMETABLE, "#1\n08.30-09.10 Matematik\n09.20-10.00 Fizik"),
        )
        fun at(hour: Int, minute: Int) = dayLines(widgets, monday.atTime(hour, minute).atZone(ZoneId.of("Europe/Istanbul")), "Yarın 07:00").map { "${it.text} | ${it.about}" + if (it.presses) " !" else "" }
        val rest = listOf("Kitap | 1 gün geçti !", "Tarih | yarın", "Alarm | Yarın 07:00", "Sınav | 3 gün", "Tatil | 25 gün")
        assertEquals(listOf("Matematik | bitmesine 10 dk") + rest, at(9, 0))
        assertEquals(listOf("Fizik | başlamasına 5 dk") + rest, at(9, 15))
        assertEquals(rest, at(17, 0))
        assertEquals(emptyList<Any>(), dayLines(emptyList(), monday.atTime(9, 0).atZone(ZoneId.of("Europe/Istanbul")), null))
    }

    @Test fun itFollowsTheListsOnTheHomeScreen() = launcher {
        fun add(type: BuiltInWidgetType, text: String?) {
            vm.addBuiltInWidget(type, 4, 2)
            settle()
            vm.dismissOverlay()
            settle()
            if (text != null) {
                val id = com.liquidglass.launcher.ui.screens.home.LayoutEngine.widgets(vm.uiState.value.layout).filterIsInstance<HomeItem.BuiltInWidget>().last { it.type == type }.id
                vm.setWidgetText(id, text)
                settle()
            }
        }
        add(BuiltInWidgetType.TODAY, null)
        rule.onNodeWithText("Bugün için bir şey yok", substring = true).assertIsDisplayed()
        picture("today-empty")
        val now = LocalDate.now()
        val months = listOf("Ocak", "Şubat", "Mart", "Nisan", "Mayıs", "Haziran", "Temmuz", "Ağustos", "Eylül", "Ekim", "Kasım", "Aralık")
        add(BuiltInWidgetType.TODO, "Fizik ödevi ${now.dayOfMonth} ${months[now.monthValue - 1]}\nSüt al")
        assertEquals(2, rule.onAllNodes(androidx.compose.ui.test.hasText("Fizik ödevi"), useUnmergedTree = true).fetchSemanticsNodes().size)
        picture("today")
        val today = com.liquidglass.launcher.ui.screens.home.LayoutEngine.widgets(vm.uiState.value.layout).filterIsInstance<HomeItem.BuiltInWidget>().first { it.type == BuiltInWidgetType.TODAY }
        vm.resizeWidget(today.id, 2, 1)
        settle()
        picture("today-small")
    }
}
