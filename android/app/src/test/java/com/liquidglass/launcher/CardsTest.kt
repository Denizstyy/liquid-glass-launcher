package com.liquidglass.launcher

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.liquidglass.launcher.data.search.HomeNote
import com.liquidglass.launcher.model.BuiltInWidgetType
import com.liquidglass.launcher.model.Card
import com.liquidglass.launcher.model.Cards
import com.liquidglass.launcher.model.HomeItem
import com.liquidglass.launcher.ui.screens.home.LayoutEngine
import com.liquidglass.launcher.ui.widgets.dayLines
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CardsTest : LauncherFlows() {
    @Test fun linesAreCards() {
        val cards = Cards.parse("apple = elma\n\nbook - kitap\nbaşlık\nwell-known: ünlü = bilinen\nx =\nsaat 12:30 = öğle\t2,40")
        assertEquals(listOf(Card(0, "apple", "elma"), Card(2, "book", "kitap"), Card(4, "well-known: ünlü", "bilinen"), Card(6, "saat 12:30", "öğle", 2, 40)), cards)
        assertEquals(3, Cards.due(cards, 39).size)
        assertEquals(4, Cards.due(cards, 40).size)
    }

    @Test fun whatIsKnownComesLaterEachTime() {
        var text = "a = 1\nb = 2"
        fun card(i: Int) = Cards.parse(text)[i]
        var today = 100L
        val days = (1..6).map {
            text = Cards.answered(text, card(0), knew = true, today)
            assertEquals(text, Cards.answered(text, card(0), knew = true, today))
            (card(0).due - today).also { today = card(0).due }
        }
        assertEquals(listOf(1L, 3L, 7L, 14L, 30L, 30L), days)
        assertEquals(Card(1, "b", "2"), card(1))
        text = Cards.answered(text, card(0), knew = false, today = 100)
        assertEquals(Card(0, "a", "1", 0, 100), card(0))
    }

    @Test fun writingKeepsWhatIsKnown() {
        val before = "a = 1\t2,50\nb = 2\t1,40"
        assertEquals("a = 1\nb = 2", Cards.typed(before))
        assertEquals("yeni = 3\nb = 2\t1,40\na = 1\t2,50", Cards.edited(before, "yeni = 3\nb = 2\na = 1"))
        // Another answer is another card; the same twice is known once.
        assertEquals("a = 9\nb = 2\t1,40\nb = 2", Cards.edited(before, "a = 9\nb = 2\nb = 2"))
        // Out of a table.
        assertEquals("cat = kedi\ndog = köpek, it", Cards.edited("", "cat\tkedi\ndog\tköpek\tit"))
        assertEquals("yalnız", Cards.edited("", "yalnız\t"))
    }

    @Test fun cardsAreWrittenAndAsked() = launcher {
        vm.addBuiltInWidget(BuiltInWidgetType.CARDS, 4, 2)
        settle()
        rule.onNodeWithContentDescription("Kartlar").performTextInput("apple = elma\nbook = kitap")
        settle()
        waitFor("kept") { text().isNotEmpty() }
        settle()
        rule.onNodeWithText("Çalış (2 kart)").performClick()
        settle()
        rule.onNodeWithText("2 kart kaldı").assertExists()
        rule.onNodeWithText("elma").assertDoesNotExist()
        rule.onNodeWithText("Cevabı göster").performClick()
        settle()
        rule.onNodeWithText("elma").assertExists()
        picture("cards-sheet")
        rule.onNodeWithText("Bilemedim").performClick()
        settle()
        // The one that was not known comes back after the other.
        rule.onNodeWithText("Cevabı göster").performClick()
        settle()
        rule.onNodeWithText("kitap").assertExists()
        rule.onNodeWithText("Bildim").performClick()
        settle()
        rule.onNodeWithText("1 kart kaldı").assertExists()
        rule.onNodeWithText("Cevabı göster").performClick()
        settle()
        rule.onNodeWithText("Bildim").performClick()
        settle()
        assertTrue(rule.onAllNodes(hasText("Bugünlük tamam")).fetchSemanticsNodes().isNotEmpty())
        val today = LocalDate.now().toEpochDay()
        assertEquals("apple = elma\t1,${today + 1}\nbook = kitap\t1,${today + 1}", text())
        vm.dismissOverlay()
        settle()
        assertEquals("apple = elma\t1,${today + 1}\nbook = kitap\t1,${today + 1}", text())
        assertEquals(listOf("apple = elma"), HomeNote.search("apple", LayoutEngine.widgets(vm.uiState.value.layout)).map { it.text })
        vm.addBuiltInWidget(BuiltInWidgetType.CARDS, 2, 2)
        settle()
        vm.dismissOverlay()
        settle()
        val small = LayoutEngine.widgets(vm.uiState.value.layout).filterIsInstance<HomeItem.BuiltInWidget>().last { it.type == BuiltInWidgetType.CARDS && it.text.isEmpty() }
        vm.setWidgetText(small.id, "photosynthesis = fotosentez\nbook = kitap")
        settle()
        picture("cards")
    }

    private fun text() = LayoutEngine.widgets(vm.uiState.value.layout).filterIsInstance<HomeItem.BuiltInWidget>().first { it.type == BuiltInWidgetType.CARDS }.text

    @Test fun theDayTellsWhatIsLeft() {
        val now = java.time.ZonedDateTime.parse("2026-12-28T15:00:00+03:00[Europe/Istanbul]")
        val day = now.toLocalDate().toEpochDay()
        val cards = HomeItem.BuiltInWidget("c", BuiltInWidgetType.CARDS, text = "a = 1\nb = 2\nc = 3\t1,${day + 1}")
        val habits = HomeItem.BuiltInWidget("h", BuiltInWidgetType.HABITS, text = "Su iç\t$day\nKitap oku")
        assertEquals(listOf("Kelime kartları" to "2 kart", "Alışkanlıklar" to "1 kaldı"), dayLines(listOf(cards, habits), now, null).map { it.text to it.about })
        assertTrue(dayLines(listOf(habits.copy(text = "Su iç\t$day"), cards.copy(text = "c = 3\t1,${day + 1}")), now, null).isEmpty())
    }
}
