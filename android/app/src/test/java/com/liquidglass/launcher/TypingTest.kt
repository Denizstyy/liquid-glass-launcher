package com.liquidglass.launcher

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.liquidglass.launcher.data.apps.SearchResults
import com.liquidglass.launcher.ui.screens.search.SpotlightSearchOverlay
import com.liquidglass.launcher.ui.screens.settings.MessageField
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** On a busy phone the app's state answers after the next letters are typed; none of them may be lost. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TypingTest {

    @get:Rule val rule = createComposeRule()

    private val field get() = rule.onNode(hasSetTextAction())

    @Test fun searchKeepsLettersTypedBeforeTheAnswer() {
        var query by mutableStateOf("")
        val sent = ArrayList<String>()
        rule.setContent {
            SpotlightSearchOverlay(
                progress = { 1f }, isOpen = true, query = query, results = SearchResults(), iconSize = 60.dp,
                onQueryChange = { sent += it }, onSubmit = {}, onAppTap = { _, _ -> }, onAppLongPress = {},
                onWebSearch = {}, onStoreSearch = {}, onDismiss = {},
            )
        }
        for (letter in listOf("u", "y", "g")) {
            field.performTextInput(letter)
            rule.waitForIdle()
        }
        query = "u"
        rule.waitForIdle()
        field.assertTextEquals("uyg")
        query = "uyg"
        rule.waitForIdle()
        field.assertTextEquals("uyg")
        assertEquals("uyg", sent.last())
        // Closing the search still empties the field.
        query = ""
        rule.waitForIdle()
        field.assertTextEquals("Ara", "")
    }

    @Test fun theLockScreenTextKeepsLettersTypedBeforeTheAnswer() {
        var saved by mutableStateOf("")
        val sent = ArrayList<String>()
        rule.setContent { MessageField(saved) { sent += it } }
        for (letter in listOf("a", " ", "b")) {
            field.performTextInput(letter)
            rule.waitForIdle()
        }
        saved = "a"
        rule.waitForIdle()
        field.assertTextEquals("a b")
        saved = "a b"
        rule.waitForIdle()
        field.assertTextEquals("a b")
        assertEquals("a b", sent.last())
        saved = ""
        rule.waitForIdle()
        field.assertTextEquals("")
    }
}
