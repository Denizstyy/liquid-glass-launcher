package com.liquidglass.launcher

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.text.TextLayoutResult
import com.liquidglass.launcher.model.BuiltInWidgetType
import com.liquidglass.launcher.model.HomeItem
import com.liquidglass.launcher.ui.screens.home.LayoutEngine
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Letters half as large again, on an ordinary phone. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h740dp-320dpi", fontScale = 1.5f)
class BigTextTest : LauncherFlows() {
    private fun assertWhole(text: String) {
        val results = mutableListOf<TextLayoutResult>()
        val node = rule.onAllNodesWithText(text, useUnmergedTree = true)[0].fetchSemanticsNode()
        node.config.getOrNull(SemanticsActions.GetTextLayoutResult)!!.action!!(results)
        val laidOut = results.single()
        assertFalse("\"$text\" ends in dots", laidOut.isLineEllipsized(0))
        // Rounded to whole pixels, so one may be missing.
        assertTrue("\"$text\" is cut off: ${node.size}, needs ${laidOut.multiParagraph.maxIntrinsicWidth} x ${laidOut.multiParagraph.height}", node.size.width + 1 >= laidOut.multiParagraph.maxIntrinsicWidth && node.size.height + 1 >= laidOut.multiParagraph.height)
    }

    private fun add(type: BuiltInWidgetType, x: Int, text: String = ""): HomeItem.BuiltInWidget {
        vm.addBuiltInWidget(type, x, 2)
        val widget = LayoutEngine.widgets(vm.uiState.value.layout).filterIsInstance<HomeItem.BuiltInWidget>().last { it.type == type }
        // A new list opens its page.
        vm.dismissOverlay()
        if (text.isNotEmpty()) vm.setWidgetText(widget.id, text)
        settle()
        return widget
    }

    @Test fun headingsAreNotCut() = launcher {
        add(BuiltInWidgetType.TODO, 2, "Süt al\nÇöpü at")
        assertWhole("2 iş kaldı")
        add(BuiltInWidgetType.TIMERS, 2)
        assertWhole("Dakika")
    }

    @Test fun aHabitKeepsItsNameInASmallWidget() = launcher {
        val today = java.time.LocalDate.now().toEpochDay()
        add(BuiltInWidgetType.HABITS, 2, "Su iç\t$today,${today - 1}")
        assertWhole("Su iç")
    }

    @Test fun theDaysOfATodoCanBeRead() = launcher {
        vm.onItemTap(add(BuiltInWidgetType.TODO, 4, "Süt al"), null)
        settle()
        listOf("Bugün", "Yarın", "Haftaya").forEach(::assertWhole)
    }

    @Test fun choicesInTheSettingsCanBeRead() = launcher {
        vm.openSettings()
        settle()
        listOf("Pil tasarrufunda", "Telefonunki", "DuckDuckGo").forEach(::assertWhole)
    }

    @Test fun bothSizesOfAWidgetCanBeRead() = launcher {
        vm.openWidgetPicker()
        settle()
        listOf("Küçük 2×2", "Orta 4×2").forEach(::assertWhole)
    }

    @Test fun aTodoKeepsItsNameBesideItsDay() = launcher {
        val today = java.time.LocalDate.now()
        val (due, _) = com.liquidglass.launcher.model.TodoList.withDue("Fizik", 5, today.plusDays(1), today)
        add(BuiltInWidgetType.TODO, 2, "$due\nSüt al\nÇöpü at")
        assertWhole("Fizik")
        assertWhole("3 iş kaldı")
    }

    @Test fun theAverageStaysInASmallWidget() = launcher {
        add(BuiltInWidgetType.MARKS, 2, "Matematik 85 90\nTarih 40")
        assertWhole("Ort. 63,8")
        add(BuiltInWidgetType.CARDS, 2, "photosynthesis = fotosentez\nbook = kitap")
        assertWhole("2 kart")
        assertWhole("photosynthesis")
    }

    @Test fun buttonsSayAllOfTheirName() = launcher {
        vm.onItemTap(add(BuiltInWidgetType.CARDS, 2, "a = b"), null)
        settle()
        assertWhole("Cevabı göster")
        rule.onNodeWithText("Cevabı göster").performClick()
        settle()
        listOf("Bilemedim", "Bildim", "Düzenle").forEach(::assertWhole)
    }
}
