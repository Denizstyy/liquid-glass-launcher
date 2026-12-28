package com.liquidglass.launcher

import android.content.ClipboardManager
import android.content.Intent
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import com.liquidglass.launcher.data.search.DirectAction
import com.liquidglass.launcher.data.search.LauncherSetting
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.liquidglass.launcher.model.HomeItem
import com.liquidglass.launcher.ui.screens.home.Overlay
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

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

    private fun top(heading: String) = rule.onNodeWithText(heading).getUnclippedBoundsInRoot().top.value

    @Test fun theLaunchersOwnSettingsAreFoundAndOpenedAtTheirPlace() = launcher {
        vm.openSearch()
        vm.onQueryChange("yedek")
        waitFor("the settings") { vm.uiState.value.searchResults.launcherSettings.isNotEmpty() }
        settle()
        picture("search-own-settings")
        rule.onNodeWithText("Yedekle ve geri yükle").performClick()
        settle()
        assertEquals(Overlay.Settings, vm.uiState.value.overlay)
        rule.onNodeWithText("Yedek al").assertIsDisplayed()
        picture("settings-jumped")
        // A question asked in between keeps the place.
        vm.openLocalBackups()
        waitFor("the list") { vm.uiState.value.overlay is Overlay.LocalBackups }
        settle()
        vm.dismissOverlay()
        settle()
        rule.onNodeWithText("Yedek al").assertIsDisplayed()
        // The names at the top lead to the other parts.
        rule.onNodeWithText("Güncellemeler").performClick()
        settle()
        assertEquals(true, top("GÜNCELLEMELER") > 0)
        vm.dismissOverlay()
        settle()
        vm.openSettings()
        settle()
        rule.onNodeWithText("CAM EFEKTİ").assertIsDisplayed()
        picture("settings-top")
        vm.openTips()
        settle()
        rule.onNodeWithText("Simgeye uzun bas").assertIsDisplayed()
        picture("tips")
        vm.dismissOverlay()
        settle()
        assertEquals(Overlay.Settings, vm.uiState.value.overlay)
        rule.onNodeWithText("Dock").performClick()
        settle()
        val dock = top("DOCK")
        assertEquals("$dock", true, dock in 100f..260f)
    }

    @Test fun aNumberAnAddressAndASiteAreUsedRightAway() = launcher {
        generateSequence { shadowOf(app).nextStartedActivity }.count()
        vm.openSearch()
        vm.onQueryChange("0532 000 00 00")
        waitFor("the number") { vm.uiState.value.searchResults.direct.isNotEmpty() }
        settle()
        picture("search-direct")
        rule.onNodeWithText("Mesaj yaz: 05320000000").assertIsDisplayed()
        rule.onNodeWithText("Ara: 05320000000").performClick()
        settle()
        shadowOf(app).nextStartedActivity.let { assertEquals(Intent.ACTION_DIAL to "tel:05320000000", it.action to it.dataString) }
    }

    @Test fun whatIsUsedRightAway() {
        fun of(query: String) = DirectAction.of(query)
        assertEquals(listOf(DirectAction.Dial("+902120000000"), DirectAction.Text("+902120000000")), of("+90 (212) 000 00 00"))
        assertEquals(listOf(DirectAction.Dial("112")), of("112"))
        assertEquals("smsto:5550000", DirectAction.Text("5550000").intent().dataString)
        assertEquals(listOf(DirectAction.Mail("ad@example.com")), of(" ad@example.com "))
        assertEquals("https://example.com/a?b=1", of("example.com/a?b=1").single().intent().dataString)
        assertEquals("http://example.museum", of("http://example.museum").single().intent().dataString)
        for (query in listOf("2026", "12345", "not", "rapor.pdf", "com.whatsapp", "3.5", "a@b", "")) assertEquals(query, emptyList<DirectAction>(), of(query))
    }

    /** The icons behind the search are drawn again only when this changes. */
    @Test fun typingLeavesTheHomeScreenAlone() = launcher {
        val home = vm.uiState.value.forHome()
        val cells = vm.uiState.value.forCells()
        vm.openSearch()
        val covered = vm.uiState.value.forHome()
        vm.onQueryChange("not")
        waitFor("the results") { vm.uiState.value.searchResults.query == "not" }
        assertEquals(covered, vm.uiState.value.forHome())
        assertEquals(cells, vm.uiState.value.forCells())
        vm.showAppActions(appOf("Notlar"))
        assertEquals("which sheet it is makes no difference", covered, vm.uiState.value.forHome())
        vm.dismissOverlay()
        vm.closeSearch()
        assertEquals(home, vm.uiState.value.forHome())
        vm.addToHome(appOf("Notlar").key)
        assertEquals(false, cells == vm.uiState.value.forCells())
    }

    @Test fun ownSettingsByOtherNames() {
        fun first(query: String) = LauncherSetting.search(query).firstOrNull()
        assertEquals(LauncherSetting.GRID, first("ızgara"))
        assertEquals(LauncherSetting.THEME, first("karanlık mod"))
        assertEquals(LauncherSetting.ICON_LOOK, first("saydam ikon"))
        assertEquals(LauncherSetting.HIDDEN, first("gizli"))
        assertEquals(null, first("trendyol"))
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
