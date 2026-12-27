package com.liquidglass.desktop.search

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import com.liquidglass.desktop.fakeApp
import com.liquidglass.desktop.model.AppCategory
import com.liquidglass.desktop.model.DesktopApp
import com.liquidglass.desktop.model.LauncherSettings
import com.liquidglass.desktop.model.MotionLevel
import com.liquidglass.desktop.model.ViewMode
import com.liquidglass.desktop.state.LauncherUiState
import com.liquidglass.desktop.state.RunState
import com.liquidglass.desktop.state.search.ExternalProvider
import com.liquidglass.desktop.state.search.Providers
import com.liquidglass.desktop.state.search.SearchGroup
import com.liquidglass.desktop.state.search.SearchHit
import com.liquidglass.desktop.ui.LauncherActions
import com.liquidglass.desktop.ui.LauncherScreen
import com.liquidglass.desktop.ui.SettingsActions
import com.liquidglass.desktop.ui.SettingsPanel
import com.liquidglass.code.CodeSuggestion
import kotlinx.coroutines.flow.MutableStateFlow
import org.jetbrains.skia.Image
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** What the search and the command box show, and what clicking and typing in them does. */
@OptIn(ExperimentalTestApi::class)
class SearchScreenTest {
    private val calls = ArrayList<String>()

    private val actions = object : LauncherActions {
        override fun launch(app: DesktopApp) { calls += "launch ${app.name}" }
        override fun onQueryChange(query: String) = Unit
        override fun launchSelected() = Unit
        override fun setPage(page: Int) = Unit
        override fun setViewMode(mode: ViewMode) = Unit
        override fun openCategory(category: AppCategory?) = Unit
        override fun onBackgroundClick() = Unit
        override fun toggleFavorite(app: DesktopApp) = Unit
        override fun moveFavorite(app: DesktopApp, delta: Int) = Unit
        override fun toggleHome(app: DesktopApp) = Unit
        override fun openSettings(open: Boolean) = Unit
        override fun mediaPlayPause() = Unit
        override fun mediaNext() = Unit
        override fun mediaPrevious() = Unit
        override fun askAssistant(question: String?) = Unit
        override fun enterCodeMode() = Unit
        override fun exitCodeMode() = Unit
        override fun openSuggestion(tool: CodeSuggestion) = Unit
        override fun open(hit: SearchHit, newWindow: Boolean) { calls += "open ${hit.key} $newWindow" }
        override fun continueSearchIn(group: SearchGroup) { calls += "continue ${group.id}" }
        override fun showInFolder(hit: SearchHit.FileHit) { calls += "folder ${hit.file}" }
        override fun copy(text: String) { calls += "copy $text" }
        override fun setResultRows(rows: Int) { calls += "rows $rows" }
        override fun runCommand(line: String, terminal: Boolean) { calls += "run $line $terminal" }
    }

    private fun screen(start: LauncherUiState, body: suspend ComposeUiTest.(MutableStateFlow<LauncherUiState>) -> Unit) = runDesktopComposeUiTest(1000, 800) {
        val flow = MutableStateFlow(start)
        setContent {
            val state by flow.collectAsState()
            Box(Modifier.size(1000.dp, 800.dp)) { LauncherScreen(state, actions, FocusRequester(), {}, null, settingsContent = {}) }
        }
        waitForIdle()
        body(flow)
    }

    private val calm = LauncherUiState(visible = true, loading = false, settings = LauncherSettings(motion = MotionLevel.REDUCED, showWidgets = false))
    private val app = fakeApp("Saatler", id = "saat.desktop")
    private val file = SearchHit.FileHit(File("/x/rapor.odt"), folder = false)
    private val provider = ExternalProvider("saat.desktop", "a.b", "/a", startsOn = true)
    private val searching = calm.copy(
        query = "a",
        groups = listOf(
            SearchGroup("apps", "Uygulamalar", listOf(SearchHit.App(app))),
            SearchGroup("files", "Dosya ve klasörler", listOf(file)),
            SearchGroup("saat.desktop", "Dünya saatleri", listOf(SearchHit.External(provider, "1", "İstanbul", "12:30", null, null)), app, provider),
        ),
    )

    @Test fun resultsAreGroupedAndOpenWithAClick() = screen(searching) {
        onNodeWithText("/x").assertExists()
        onNodeWithText("İstanbul").performClick()
        onNodeWithText("Dünya saatleri").performClick()
        assertEquals(listOf("open ext:saat.desktop:1 false", "continue saat.desktop"), calls.filterNot { it.startsWith("rows") })
        assertTrue("as many rows as the screen has room for", calls.first { it.startsWith("rows") }.substringAfter(' ').toInt() in 8..14)
    }

    @Test fun filesHaveAMenu() = screen(searching) {
        onNodeWithText("rapor.odt").performMouseInput { rightClick() }
        waitForIdle()
        onNodeWithText("Yolu kopyala").performClick()
        assertTrue("copy /x/rapor.odt" in calls)
    }

    @Test fun nothingFoundIsSaidOnlyWhenTheSearchEnded() = screen(calm.copy(query = "zzz", searching = true)) { flow ->
        onNodeWithText("Aranıyor…").assertExists()
        flow.value = flow.value.copy(searching = false)
        waitForIdle()
        onNodeWithText("\"zzz\" için sonuç yok", substring = true).assertExists()
    }

    @Test fun theSearchFieldHasAnEditMenu() = screen(calm) {
        val field = onNode(hasSetTextAction())
        field.performTextInput("abc")
        field.performMouseInput { rightClick() }
        waitForIdle()
        assertTrue(listOf("Select all", "Select All", "Tümünü seç").any { onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty() })
    }

    @Test fun settingsSwitchAndMoveTheProviders() = runDesktopComposeUiTest(700, 1000) {
        var settings by mutableStateOf(LauncherSettings())
        val change = object : SettingsActions {
            override fun close() = Unit
            override fun update(transform: (LauncherSettings) -> LauncherSettings) { settings = transform(settings) }
            override fun pickWallpaper() = Unit
            override fun resetWallpaper() = Unit
            override fun setAutostart(enabled: Boolean) = Unit
            override fun rescan() = Unit
            override fun quit() = Unit
        }
        setContent { SettingsPanel(settings, autostart = false, hasBattery = false, actions = change, toggleCommand = "", searchProviders = Providers.builtIn) }
        onNodeWithText("Kur çevirme").performScrollTo()
        onNodeWithText("İnternet kullanır", substring = true).assertExists()
        waitForIdle()
        System.getenv("SEARCH_SHOTS")?.let { dir ->
            File(dir, "ayarlar.png").writeBytes(Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).encodeToData()!!.bytes)
        }
        onNodeWithText("Kur çevirme").performClick()
        onNodeWithContentDescription("Kur çevirme: yukarı taşı").performClick()
        onNodeWithText("Gizli arama").performScrollTo().performClick()
        assertEquals(listOf(Providers.CURRENCY), settings.searchOn)
        assertEquals(Providers.CURRENCY, settings.searchOrder.first())
        assertTrue(settings.searchPrivate)
    }

    @Test fun theCommandBoxTakesTheKeysAndWalksItsHistory() = screen(calm.copy(run = RunState(listOf("eski", "yeni"), error = "Komut bulunamadı: x"))) {
        onNodeWithText("Komut bulunamadı: x").assertExists()
        // The search field asked for the focus too.
        mainClock.advanceTimeBy(500)
        waitForIdle()
        val field = onNode(isFocused())
        field.performTextInput("yarım")
        fun press(key: Key) = field.performKeyInput { pressKey(key) }
        press(Key.DirectionUp)
        field.assertTextEquals("yeni")
        press(Key.DirectionUp)
        press(Key.DirectionUp)
        field.assertTextEquals("eski")
        press(Key.DirectionDown)
        press(Key.DirectionDown)
        field.assertTextEquals("yarım")
        press(Key.Enter)
        assertTrue("run yarım false" in calls)
        field.assertIsFocused()
    }
}
