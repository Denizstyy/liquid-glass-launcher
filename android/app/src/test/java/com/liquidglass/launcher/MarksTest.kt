package com.liquidglass.launcher

import com.liquidglass.launcher.ai.HomeLists
import com.liquidglass.launcher.model.BuiltInWidgetType
import com.liquidglass.launcher.model.HomeItem
import com.liquidglass.launcher.model.Marks
import com.liquidglass.launcher.ui.screens.home.LayoutEngine
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MarksTest : LauncherFlows() {

    private fun said(line: String, target: Double = 50.0) = Marks.parse(line).courses.single().let { c ->
        listOfNotNull(c.name, c.average?.let(Marks::written), c.needed(target)?.let(Marks::wanted)).joinToString(" | ")
    }

    @Test fun readsALine() {
        assertEquals("Matematik | 87,5", said("Matematik 85 90"))
        assertEquals("Türk Dili | 87,5", said("Türk Dili 85, 90"))
        assertEquals("Fizik | 85,5", said("Fizik 85,5"))
        assertEquals("Fizik | 79", said("Fizik (4) 70x40 85 x 60"))
        assertEquals("Matematik 2 | 75", said("Matematik 2: 70 80"))
        assertEquals("Kimya", said("Kimya"))
        assertEquals("Ders | 70", said("70"))
    }

    @Test fun saysWhatIsStillNeeded() {
        assertEquals("Tarih | 45 | en az 54", said("Tarih 45x40 ?x60"))
        assertEquals("Tarih | 10 | 100 yetmiyor", said("Tarih 10x60 ?x40", 60.0))
        assertEquals("Tarih | 100 | hedef tamam", said("Tarih 100x60 ?x40"))
        assertEquals("Tarih | en az 50", said("Tarih ?"))
    }

    @Test fun coursesCountByTheirCredits() {
        val marks = Marks.parse("Matematik (3) 80\nFizik (1) 60\nKimya\nhedef 65,5")
        assertEquals("75", Marks.written(marks.average!!))
        assertEquals(65.5, marks.target, 0.0)
        assertEquals(3, marks.courses.size)
        assertNull(Marks.parse("").average)
    }

    @Test fun tiniTells() {
        val widget = HomeItem.BuiltInWidget("m", BuiltInWidgetType.MARKS, text = "Matematik 80 90\nTarih 45x40 ?x60")
        fun ask(text: String, vararg widgets: HomeItem) = HomeLists.answer(text, widgets.toList(), ZonedDateTime.now())?.text
        assertEquals("Ortalaman 65. Matematik 85, Tarih 45 (sıradaki en az 54).", ask("ortalamam kaç", widget))
        assertEquals("Matematik ortalaman 85.", ask("Matematik ortalamam ne?", widget))
        assertEquals("Tarih ortalaman 45, hedef 50 için sıradaki notun en az 54 olmalı.", ask("tarih ortalamam kaç", widget))
        assertEquals("Notlarını bilmiyorum. Ana ekrana Not Ortalaması widget'ını ekleyip notlarını yazarsan hesaplarım.", ask("ortalamam kaç"))
        assertNull(ask("ortalama 70 80", widget))
    }

    @Test fun theWidgetShowsThem() = launcher {
        vm.addBuiltInWidget(BuiltInWidgetType.MARKS, 4, 2)
        settle()
        picture("marks-sheet")
        vm.dismissOverlay()
        // An open sheet writes once more as it goes.
        settle()
        vm.addBuiltInWidget(BuiltInWidgetType.MARKS, 2, 2)
        vm.dismissOverlay()
        settle()
        LayoutEngine.widgets(vm.uiState.value.layout).filterIsInstance<HomeItem.BuiltInWidget>().filter { it.type == BuiltInWidgetType.MARKS }
            .forEach { vm.setWidgetText(it.id, "Matematik (4) 85 90\nFizik 45x40 ?x60\nKimya 30x60 ?x40\nTarih 40") }
        settle()
        picture("marks")
        rule.onAllNodes(androidx.compose.ui.test.hasText("en az 54")).fetchSemanticsNodes().let { assertEquals(2, it.size) }
        rule.onAllNodes(androidx.compose.ui.test.hasText("87,5")).fetchSemanticsNodes().let { assertEquals(2, it.size) }
    }
}
