package com.liquidglass.launcher

import android.content.ClipboardManager
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.liquidglass.launcher.model.HomeItem
import com.liquidglass.launcher.ui.screens.home.Overlay
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What search offers besides apps, in the running launcher. */
@RunWith(RobolectricTestRunner::class)
class SearchFlowsTest : LauncherFlows() {

    @Test fun answersSettingsAndRecentApps() = launcher {
        vm.onAppTap(appOf("Notlar"), null)
        // From the home screen too.
        vm.onItemTap(HomeItem.App("x", appOf("Oyun 1").key), null)
        vm.openSearch()
        settle()
        assertEquals(listOf("Oyun 1", "Notlar"), vm.uiState.value.recentApps.map { it.label })
        rule.onNodeWithText("SON KULLANILANLAR").assertIsDisplayed()
        picture("search-recent")

        vm.onQueryChange("5 mil")
        waitFor("the conversion") { vm.uiState.value.searchResults.answer != null }
        settle()
        rule.onNodeWithText("8,04672 km").assertIsDisplayed().performClick()
        settle()
        picture("search-answer")
        assertEquals("8,04672 km", app.getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text)
        assertEquals("the answer stays to be read", Overlay.Search, vm.uiState.value.overlay)

        vm.onQueryChange("ayarlar")
        waitFor("the settings pages") { vm.uiState.value.searchResults.phoneSettings.isNotEmpty() }
        settle()
        picture("search-settings")
        rule.onNodeWithText("Liquid Glass ayarları").performClick()
        settle()
        assertEquals(Overlay.Settings, vm.uiState.value.overlay)
    }

    @Test fun everyPartCanBeTurnedOff() = launcher {
        vm.onAppTap(appOf("Notlar"), null)
        vm.updateSettings { it.copy(searchRecents = false, searchAnswers = false, searchPhoneSettings = false, searchWeb = false) }
        vm.openSearch()
        settle()
        rule.onAllNodesWithText("SON KULLANILANLAR").assertCountEquals(0)
        for (query in listOf("5 mil", "bluetooth")) {
            vm.onQueryChange(query)
            waitFor("the results") { vm.uiState.value.searchResults.query == query }
            settle()
            assertEquals(null, vm.uiState.value.searchResults.answer)
            rule.onAllNodesWithText("DAHA FAZLA").assertCountEquals(0)
            rule.onNodeWithText("“$query” için uygulama bulunamadı").assertIsDisplayed()
        }
        // Turning it off forgot them.
        vm.closeSearch()
        vm.updateSettings { it.copy(searchRecents = true, searchAnswers = true, searchPhoneSettings = true, searchWeb = true) }
        vm.openSearch()
        assertEquals(emptyList<String>(), vm.uiState.value.recentApps.map { it.label })
    }
}
