package com.liquidglass.launcher

import org.junit.Assert.assertEquals
import androidx.compose.ui.test.performClick
import com.liquidglass.launcher.ui.screens.assistant.ModelDownload
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import com.liquidglass.launcher.ui.screens.assistant.AssistantSheet
import com.liquidglass.tini.AssistantActions
import com.liquidglass.tini.AssistantUiState
import com.liquidglass.tini.ChatMessage
import com.liquidglass.tini.ModelState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w393dp-h700dp-440dpi")
class AssistantSheetTest {

    @get:Rule val rule = createComposeRule()

    private object Nothing : AssistantActions {
        override fun ask(text: String) = Unit
        override fun stop() = Unit
        override fun newChat() = Unit
        override fun close() = Unit
        override fun downloadModel() = Unit
        override fun cancelDownload() = Unit
        override fun startWithoutModel() = Unit
        override fun accept(messageId: Long) = Unit
    }

    private var metered = false
    private val started = mutableListOf<Boolean>()
    private val wifi = object : ModelDownload {
        override val isMetered get() = metered
        override fun start(overMobileData: Boolean) {
            started += overMobileData
        }
    }

    private var messages by mutableStateOf(listOf(ChatMessage(0, true, "İlk soru"), ChatMessage(1, false, "uzun ".repeat(700) + "SON")))
    private val conversation get() = rule.onNode(hasScrollAction() and !hasSetTextAction())

    @Test fun readingFurtherUpIsNotDisturbedByWhatIsBeingWritten() {
        rule.setContent { AssistantSheet(AssistantUiState(open = true, messages = messages, model = ModelState.Ready), Nothing, wifi) }
        rule.waitForIdle()
        rule.onNodeWithText("İlk soru").assertDoesNotExistOrShow()
        repeat(12) { conversation.performTouchInput { swipeDown() } }
        rule.onNodeWithText("İlk soru").assertIsDisplayed()
        messages = messages.dropLast(1) + messages.last().let { it.copy(text = it.text + " ve biraz daha") }
        rule.waitForIdle()
        rule.onNodeWithText("İlk soru").assertIsDisplayed()

        // A new question goes back to the end.
        messages = messages + ChatMessage(2, true, "İkinci soru")
        rule.waitForIdle()
        rule.onNodeWithText("İkinci soru").assertIsDisplayed()

        // So does scrolling there: what is written next stays in sight.
        conversation.performTouchInput { swipeDown() }
        repeat(3) { conversation.performTouchInput { swipeUp() } }
        messages = messages.dropLast(1) + messages.last().copy(text = "İkinci soru" + "\n…".repeat(40) + "\nBİTTİ")
        rule.waitForIdle()
        rule.onNodeWithText("İlk soru").assertDoesNotExistOrShow()
    }

    /** Out of sight, or not even there: a lazy list makes only what it shows. */
    private fun androidx.compose.ui.test.SemanticsNodeInteraction.assertDoesNotExistOrShow() {
        try {
            assertDoesNotExist()
        } catch (e: AssertionError) {
            assertIsNotDisplayed()
        }
    }

    @Test fun mobileDataIsNotSpentWithoutAsking() {
        var model by mutableStateOf<ModelState>(ModelState.Missing)
        rule.setContent { AssistantSheet(AssistantUiState(open = true, model = model), Nothing, wifi) }
        metered = true
        rule.onNodeWithText("Modeli indir (1,3 GB)").performClick()
        assertEquals(emptyList<Boolean>(), started)
        rule.onNodeWithText("Wi-Fi'yi bekle").performClick()
        assertEquals(listOf(false), started)
        rule.onNodeWithText("Yine de indir").performClick()
        assertEquals(listOf(false, true), started)
        // Asked anew for each try.
        model = ModelState.Failed("Bağlantı koptu.")
        rule.waitForIdle()
        rule.onNodeWithText("Yeniden dene").performClick()
        rule.onNodeWithText("Yine de indir").assertIsDisplayed()
        metered = false
        model = ModelState.Failed("Bağlantı yine koptu.")
        rule.waitForIdle()
        rule.onNodeWithText("Yeniden dene").performClick()
        assertEquals(listOf(false, true, false), started)
    }
}
