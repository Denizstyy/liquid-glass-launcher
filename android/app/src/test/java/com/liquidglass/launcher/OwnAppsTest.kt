package com.liquidglass.launcher

import com.liquidglass.launcher.model.AppInfo
import com.liquidglass.launcher.data.apps.PackageEvent
import org.robolectric.Shadows.shadowOf
import android.content.IntentFilter
import android.content.Intent
import android.content.ComponentName
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import com.liquidglass.launcher.data.apps.AppLibraryBuilder
import com.liquidglass.launcher.data.apps.AppSearchEngine
import com.liquidglass.launcher.model.AppCategory
import com.liquidglass.launcher.data.backup.PhoneBackup
import com.liquidglass.launcher.model.GridConfig
import com.liquidglass.launcher.model.HomeItem
import com.liquidglass.launcher.ui.screens.home.LayoutEngine
import com.liquidglass.launcher.ui.screens.home.Overlay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Apps the user hid or renamed, and a home screen that is locked. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w393dp-h851dp-440dpi")
class OwnAppsTest : LauncherFlows() {

    private val state get() = vm.uiState.value
    private fun inLibrary(key: String) = state.library.categories.any { c -> c.apps.any { it.key == key } }

    @Test
    fun aHiddenAppIsGoneEverywhereUntilItIsShownAgain() = launcher {
        val game = appOf("Oyun 1")
        vm.addToHome(game.key)
        settle()
        vm.showAppActions(game)
        settle()
        picture("own-menu")
        rule.onNodeWithText("Kişiselleştir").performClick()
        settle()
        rule.onNodeWithText("Gizle").performClick()
        waitFor("the library lets go of it") { !inLibrary(game.key) }
        assertFalse(game.key in LayoutEngine.keysOnHome(state.layout))
        assertTrue(state.allApps.none { it.key == game.key })
        assertEquals(Overlay.None, state.overlay)

        vm.openSearch()
        vm.onQueryChange("oyun 1")
        waitFor("results") { state.searchResults.query == "oyun 1" }
        assertTrue(state.searchResults.others.plus(listOfNotNull(state.searchResults.bestMatch)).none { it.key == game.key })
        vm.closeSearch()

        // Neither the hidden app nor the name it was given leaves the phone with a backup.
        vm.updateSettings { it.copy(appNames = mapOf(game.key to "Sır"), appCategories = mapOf(game.key to "MEDIA")) }
        val backup = PhoneBackup.create(state.settings, state.layout, state.apps, "1")
        assertFalse(backup.toString().let { game.key in it || "Sır" in it })

        // Starting over does not bring it out either.
        vm.resetSettings()
        assertEquals(listOf(game.key), state.settings.hiddenApps)

        vm.openHiddenApps()
        settle()
        picture("own-hidden")
        rule.onNode(hasContentDescription("uygulamasını göster", substring = true)).performClick()
        waitFor("it is back") { inLibrary(game.key) }
        back()
        assertEquals(Overlay.Settings, state.overlay)
    }

    @Test
    fun aNewNameIsUsedEverywhereAndCanBeUndone() = launcher {
        val key = appOf("Oyun 2").key
        vm.askNewName(appOf("Oyun 2"))
        settle()
        picture("own-rename")
        rule.onNode(hasContentDescription("Uygulamanın adı")).performTextReplacement("  Ders arası ")
        rule.onNodeWithText("Kaydet").performClick()
        waitFor("the new name") { state.apps[key]?.label == "Ders arası" }
        assertEquals(Overlay.None, state.overlay)
        val apps = state.allApps
        assertEquals(key, AppSearchEngine.search("ders", apps).bestMatch?.key)
        assertEquals("still found by its own name", key, AppSearchEngine.search("oyun 2", apps).bestMatch?.key)

        vm.askNewName(checkNotNull(state.apps[key]))
        settle()
        rule.onNodeWithText("Kendi adına dön: Oyun 2").performClick()
        waitFor("its own name") { state.apps[key]?.label == "Oyun 2" }
        assertTrue(state.settings.appNames.isEmpty())
    }

    @Test
    fun anAppIsPutInAnotherCategoryAndBack() = launcher {
        val key = appOf("Oyun 2").key
        fun shownIn() = state.library.categories.filter { c -> c.apps.any { it.key == key } }.map { it.category }
        assertEquals(listOf(AppCategory.GAMES), shownIn())
        vm.showAppActions(appOf("Oyun 2"))
        settle()
        vm.askNewCategory(appOf("Oyun 2"))
        settle()
        picture("own-category")
        onScreen("Üretkenlik").performClick()
        waitFor("its new category") { shownIn() == listOf(AppCategory.PRODUCTIVITY) }
        assertEquals(Overlay.None, state.overlay)
        vm.askNewCategory(checkNotNull(state.apps[key]))
        settle()
        rule.onNodeWithText("Kendi kategorisine dön").performClick()
        waitFor("its own category") { shownIn() == listOf(AppCategory.GAMES) }
        assertTrue(state.settings.appCategories.isEmpty())
    }

    @Test
    fun whatWasInstalledLastComesFirstInTheLibrary() = launcher {
        val day = 24 * 60 * 60 * 1000L
        val apps = state.allApps.mapIndexed { i, app -> app.copy(firstInstallTime = 100 * day - i * 5 * day, isPreinstalled = false) }
        val library = AppLibraryBuilder.build(apps, now = 100 * day)
        assertEquals("Son Yüklenenler", library.categories.first().name)
        assertEquals(apps.take(3).map { it.key }, library.categories.first().apps.map { it.key })
        assertTrue("what came with the phone is not new", AppLibraryBuilder.build(apps.map { it.copy(isPreinstalled = true) }, now = 100 * day).categories.none { it.category == null })
        assertTrue(AppLibraryBuilder.build(apps, now = 200 * day).categories.none { it.category == null })
    }

    @Test
    fun anAppThatRenamesItsEntryStaysHiddenAndKeepsItsNameAndPlace() = launcher {
        val hidden = appOf("Oyun 3")
        val named = appOf("Oyun 4")
        vm.hideApp(hidden)
        vm.renameApp(named, "Ders arası")
        vm.addToHome(named.key)
        settle()
        val spm = shadowOf(app.packageManager)
        for (pkg in listOf(hidden.packageName, named.packageName)) {
            spm.removeActivity(ComponentName(pkg, "$pkg.Main"))
            val component = ComponentName(pkg, "$pkg.New")
            spm.addActivityIfNotPresent(component)
            spm.addIntentFilterForActivity(component, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
            app.container.appRepository.onPackageEvent(PackageEvent.Changed(pkg))
        }
        val namedNow = AppInfo.keyOf(named.packageName, "${named.packageName}.New")
        waitFor("the new entry under the given name") { state.apps[namedNow]?.label == "Ders arası" }
        waitFor("the hidden one") { state.settings.hiddenApps == listOf(AppInfo.keyOf(hidden.packageName, "${hidden.packageName}.New")) }
        settle()
        assertFalse(state.allApps.any { it.packageName == hidden.packageName })
        assertTrue(namedNow in LayoutEngine.keysOnHome(state.layout))
    }

    @Test
    fun aLockedHomeScreenStaysAsItIs() = launcher {
        vm.addToHome(appOf("Oyun 1").key)
        settle()
        vm.updateSettings { it.copy(lockLayout = true) }
        settle()
        val before = state.layout
        onScreen("Oyun 1").performTouchInput { longClick() }
        settle()
        assertTrue("${state.overlay}", state.overlay is Overlay.AppActions)
        rule.onNode(hasText("Uygulama Bilgisi")).assertExists()
        for (gone in listOf("Ana Ekranı Düzenle", "Ana Ekrandan Kaldır", "Dock'a Ekle")) rule.onNode(hasText(gone)).assertDoesNotExist()
        vm.dismissOverlay()
        vm.enterJiggle()
        settle()
        assertFalse(state.isJiggleMode)
        assertEquals(before, state.layout)

        vm.updateSettings { it.copy(lockLayout = false) }
        vm.enterJiggle()
        assertTrue(state.isJiggleMode)
        vm.updateSettings { it.copy(lockLayout = true) }
        assertFalse("locking ends arranging", state.isJiggleMode)
    }

    @Test
    fun newAppsArePlacedOnlyWhenAsked() {
        val grid = GridConfig(4, 6)
        val start = LayoutEngine.addApp(LayoutEngine.sync(com.liquidglass.launcher.model.LauncherLayout(), listOf("a", "b"), grid), "a", grid)
        fun placed(on: Boolean) = LayoutEngine.keysOnHome(LayoutEngine.sync(start, listOf("a", "b", "c"), grid, placeNew = on))
        assertEquals(setOf("a"), placed(false))
        assertEquals("b was there before and stays in the library", setOf("a", "c"), placed(true))
        val again = LayoutEngine.sync(LayoutEngine.sync(start, listOf("a", "b", "c"), grid, true), listOf("a", "b", "c"), grid, true)
        assertEquals(1, again.pages.flatMap { it.items }.count { it is HomeItem.App && it.appKey == "c" })
    }

    @Test
    fun namesFollowThePhonesLanguage() = launcher {
        val game = appOf("Oyun 1")
        shadowOf(app.packageManager).getInternalMutablePackageInfo(game.packageName).run {
            applicationInfo!!.nonLocalizedLabel = "Game 1"
            activities!!.forEach { it.nonLocalizedLabel = "Game 1" }
        }
        val config = android.content.res.Configuration(app.resources.configuration)
        app.onConfigurationChanged(config)
        settle()
        assertEquals("nothing to do yet", "Oyun 1", state.apps[game.key]?.label)
        config.setLocale(java.util.Locale.ENGLISH.takeIf { config.locales[0].language != "en" } ?: java.util.Locale.GERMAN)
        app.onConfigurationChanged(config)
        waitFor("the new names") { state.apps[game.key]?.label == "Game 1" }
    }

    @Test
    fun theLibraryFindsRenamedAppsByTheirOwnNameToo() = launcher {
        val game = appOf("Oyun 1").copy(label = "Kart")
        val sections = listOf(com.liquidglass.launcher.data.apps.AlphaSection("K", listOf(game)))
        val filtered = { q: String -> com.liquidglass.launcher.ui.screens.library.filterSections(sections, q).flatMap { it.apps } }
        assertEquals(listOf(game), filtered("kart"))
        assertEquals(listOf(game), filtered("oyun"))
        assertEquals(emptyList<Any>(), filtered("harita"))
    }
}
