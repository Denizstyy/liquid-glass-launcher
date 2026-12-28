package com.liquidglass.launcher

import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.hasContentDescription
import android.content.ComponentName
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import com.liquidglass.launcher.model.PageTransition
import com.liquidglass.launcher.model.MotionLevel
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.liquidglass.launcher.model.BuiltInWidgetType
import com.liquidglass.launcher.model.HomeItem
import com.liquidglass.launcher.ui.screens.home.DragPayload
import com.liquidglass.launcher.ui.screens.home.DragSource
import com.liquidglass.launcher.ui.screens.home.DropTarget
import com.liquidglass.launcher.ui.screens.home.HomeViewModel
import com.liquidglass.launcher.ui.screens.home.LayoutEngine
import com.liquidglass.launcher.ui.screens.home.Overlay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** Goes through the home screen the way a finger does, in the running launcher. */
@RunWith(RobolectricTestRunner::class)
class HomeFlowsTest : LauncherFlows() {

    @Test fun finishingOnTheEmptyLastPageStaysOnTheHomeScreen() = launcher {
        vm.enterJiggle()
        vm.addBuiltInWidget(BuiltInWidgetType.MEDIA, 2, 2)
        val payload = vm.uiState.value.layout.pages[0].items.first()
        vm.onDragStarted(DragPayload(payload, DragSource.Page(0)))
        settle()
        swipeToNextPage()
        page(2, of = 3).assertExists()

        rule.onNodeWithText("Bitti").performClick()
        settle()
        page(1, of = 2).assertExists()
    }

    @Test fun aWidgetThatNeedsANewPageIsShownThere() = launcher {
        // Fills the first page; the last one goes to a second page.
        repeat(3) { vm.addBuiltInWidget(BuiltInWidgetType.BATTERY_SEARCH, 4, 2) }
        assertEquals(2, vm.uiState.value.layout.pages.size)
        settle()
        page(2, of = 3).assertExists()
    }

    @Test fun backClosesTheTopLayerBeforeTheCategory() = launcher {
        swipeToNextPage()
        page(2, of = 2).assertExists()
        val category = vm.uiState.value.library.categories.first { it.apps.size == 6 }.name
        // The small icons in the corner of the card open the whole category.
        onScreen(category).performTouchInput { click(Offset(centerX + 60.dpPx, -40.dpPx)) }
        settle()
        rule.onNodeWithText("Oyun 6").performTouchInput { longClick() }
        settle()
        assertTrue("${vm.uiState.value.overlay}", vm.uiState.value.overlay is Overlay.AppActions)

        back()
        assertEquals(Overlay.None, vm.uiState.value.overlay)
        rule.onNodeWithText("Oyun 6").assertIsDisplayed()
        back()
        rule.onAllNodesWithText("Oyun 6").assertCountEquals(0)
        page(2, of = 2).assertExists()
        back()
        page(1, of = 2).assertExists()
    }

    @Test fun leavingTheLibraryFoldsTheCategory() = launcher {
        swipeToNextPage()
        val category = vm.uiState.value.library.categories.first { it.apps.size == 6 }.name
        onScreen(category).performTouchInput { click(Offset(centerX + 60.dpPx, -40.dpPx)) }
        settle()
        rule.onNodeWithText("Oyun 6").assertIsDisplayed()
        vm.onHomePressed(alreadyOnHome = true)
        settle()
        page(1, of = 2).assertExists()
        swipeToNextPage()
        rule.onAllNodesWithText("Oyun 6").assertCountEquals(0)
    }

    @Test fun enterOpensTheAppEvenBeforeTheResultsArrive() = launcher {
        vm.openSearch()
        vm.onQueryChange("Notlar")
        vm.launchBestMatch()
        settle()
        assertEquals("com.example.notes", shadowOf(app).nextStartedActivity?.component?.packageName)
    }

    @Test fun openingSearchEndsEditMode() = launcher {
        vm.enterJiggle()
        settle()
        rule.onNodeWithText("Bitti").assertIsDisplayed()
        vm.openSearch()
        settle()
        rule.onAllNodesWithText("Bitti").assertCountEquals(0)
        assertFalse(vm.uiState.value.isJiggleMode)
    }

    @Test fun aWidgetWithButtonsCanBeMovedInEditMode() = launcher {
        vm.addBuiltInWidget(BuiltInWidgetType.BATTERY_SEARCH, 4, 2)
        vm.enterJiggle()
        settle()
        fun widget() = vm.uiState.value.layout.pages.flatMap { it.items }.first { it is HomeItem.BuiltInWidget && it.type == BuiltInWidgetType.BATTERY_SEARCH }
        val before = widget().y

        rule.onNodeWithText("Ara", useUnmergedTree = true).performClick()
        settle()
        assertEquals("a button inside worked in edit mode", Overlay.None, vm.uiState.value.overlay)

        rule.onNodeWithText("Ara", useUnmergedTree = true).performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(0f, 20.dpPx)) }
            up()
        }
        settle()
        assertTrue("still in row $before", widget().y > before)
    }

    @Test fun aLongPressInAFolderKeepsTheAppThere() = launcher {
        val keys = listOf("Oyun 1", "Oyun 2").map { appOf(it).key }
        keys.forEach(vm::addToHome)
        val (first, second) = keys.map { key -> vm.uiState.value.layout.pages[0].items.first { (it as? HomeItem.App)?.appKey == key } }
        vm.onDrop(
            DragPayload(first, DragSource.Page(0)),
            DropTarget.Cell(0, second.x, second.y, mergeWithId = second.id),
        )
        val folder = vm.uiState.value.layout.pages[0].items.filterIsInstance<HomeItem.Folder>().single()
        vm.openFolder(folder.id)
        settle()
        rule.onNodeWithText("Oyun 1").performTouchInput { longClick() }
        settle()
        assertNotNull("the folder fell apart", LayoutEngine.findFolder(vm.uiState.value.layout, folder.id))
        val menu = vm.uiState.value.overlay as? Overlay.AppActions
        assertEquals("the menu of the held app", keys[0], menu?.appKey)
        assertEquals("the folder closed", folder.id, vm.uiState.value.openFolderId)
    }

    @Test fun aWidgetSetUpWhileTheLauncherWasGoneIsKept() {
        installFakeApps()
        val fresh = HomeViewModel(app.container)
        // Android delivers the answer of the setup screen before the stored layout is read.
        fresh.onAndroidWidgetReady(4242, ComponentName("com.example.notes", "com.example.notes.Widget"), 2, 2, page = 0)
        waitFor("ready") { fresh.uiState.value.isReady }
        waitFor("the widget") { 4242 in LayoutEngine.widgetIds(fresh.uiState.value.layout) }
    }

    /** One even layer: nothing behind the glass is blurred or bent. */
    @Test fun plainGlassComesWithTheBatterySaver() = launcher {
        val power = shadowOf(app.getSystemService(android.os.PowerManager::class.java))
        fun saver(on: Boolean) {
            power.setIsPowerSaveMode(on)
            app.sendBroadcast(android.content.Intent(android.os.PowerManager.ACTION_POWER_SAVE_MODE_CHANGED))
            settle()
        }
        vm.updateSettings { it.copy(backdropSource = com.liquidglass.launcher.model.BackdropSource.LIQUID_AURORA) }
        settle()
        saver(true)
        picture("glass-plain")
        vm.openSettings(com.liquidglass.launcher.data.search.SettingsSection.GLASS)
        settle()
        picture("settings-plain")
        back()
        saver(false)
        picture("glass-full-again")
        // Of the dock alone: the clock may move on meanwhile.
        fun dock(name: String): List<Int> {
            val bytes = java.io.File("build/screenshots/$name.png").readBytes()
            val all = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            val row = all.height - 60.dpPx.toInt()
            return (0 until all.width).map { all.getPixel(it, row) }
        }
        org.junit.Assert.assertNotEquals("the saver changes the glass", dock("glass-full-again"), dock("glass-plain"))
        vm.updateSettings { it.copy(plainGlass = com.liquidglass.launcher.model.PlainGlass.NEVER) }
        saver(true)
        picture("glass-never")
        assertEquals("off means off", dock("glass-full-again"), dock("glass-never"))
        saver(false)
    }

    @Test fun namesFollowTheirSettings() = launcher {
        listOf("Oyun 1", "Oyun 2", "Notlar").forEach { vm.addToHome(appOf(it).key) }
        settle()
        fun name() = rule.onAllNodesWithText("Notlar", useUnmergedTree = true).fetchSemanticsNodes().first().size.height
        val usual = name()
        vm.updateSettings { it.copy(labelScale = 1.4f, labelColor = com.liquidglass.launcher.model.LabelColor.DARK) }
        settle()
        picture("labels-large-dark")
        org.junit.Assert.assertTrue("$usual to ${name()}", name() > usual * 1.25f)
    }

    @Test fun everyPageTransitionLeavesTheRightPageUnderTheFinger() = launcher {
        vm.updateSettings { it.copy(motionLevel = MotionLevel.STANDARD) }
        listOf("Oyun 1", "Notlar").forEach { vm.addToHome(appOf(it).key) }
        settle()
        vm.enterJiggle()
        settle()
        onScreen("Notlar").performTouchInput { down(center); up() }
        settle()
        swipeToNextPage()
        vm.gatherSelected()
        vm.exitJiggle()
        vm.onHomePressed(alreadyOnHome = true)
        settle()
        assertEquals(2, vm.uiState.value.layout.pages.size)
        for (turn in PageTransition.entries) {
            vm.updateSettings { it.copy(pageTransition = turn) }
            settle()
            generateSequence { shadowOf(app).nextStartedActivity }.count()
            onScreen("Oyun 1").performTouchInput { down(center); up() }
            settle()
            assertEquals("$turn", appOf("Oyun 1").packageName, shadowOf(app).nextStartedActivity?.component?.packageName)
            // Halfway, with the finger still down.
            rule.onRoot().performTouchInput { down(Offset(width * 0.9f, height * 0.6f)); repeat(9) { moveBy(Offset(-width * 0.05f, 0f)) } }
            rule.mainClock.advanceTimeBy(50)
            picture("turn-${turn.name.lowercase()}")
            rule.onRoot().performTouchInput { repeat(6) { moveBy(Offset(-width * 0.05f, 0f)) }; up() }
            settle()
            onScreen("Notlar").performTouchInput { down(center); up() }
            settle()
            assertEquals("$turn", appOf("Notlar").packageName, shadowOf(app).nextStartedActivity?.component?.packageName)
            rule.onRoot().performTouchInput { swipeRight(startX = right * 0.1f, endX = right * 0.9f) }
            settle()
        }
    }

    @Test fun theAccentColourIsChosenInTheSettings() = launcher {
        vm.openSettings(com.liquidglass.launcher.data.search.SettingsSection.LOOK)
        settle()
        picture("accent-blue")
        rule.onNodeWithContentDescription("Kırmızı").performTouchInput { down(center); up() }
        settle()
        assertEquals(com.liquidglass.launcher.model.AccentColor.RED, vm.uiState.value.settings.accentColor)
        picture("accent-red")
        rule.onNodeWithText("Duvar kağıdından").performTouchInput { down(center); up() }
        settle()
        assertEquals(com.liquidglass.launcher.model.AccentColor.WALLPAPER, vm.uiState.value.settings.accentColor)
        picture("accent-wallpaper")
    }

    @Test fun newsIsReadFromTheBannerAndTheSettings() {
        val prefs = app.getSharedPreferences("updates", android.content.Context.MODE_PRIVATE)
        prefs.edit().putLong("news_seen", 1).commit()
        app.container.updateManager.recheckNews()
        launcher {
            picture("news-banner")
            rule.onNodeWithText("Yenilikler").performTouchInput { down(center); up() }
            settle()
            assertEquals(Overlay.WhatsNew(fromSettings = false), vm.uiState.value.overlay)
            rule.onNodeWithText(BuildConfig.VERSION_NAME).assertIsDisplayed()
            picture("news")
            vm.dismissOverlay()
            settle()
            assertEquals(Overlay.None, vm.uiState.value.overlay)
            rule.onNodeWithText("Yenilikler").assertDoesNotExist()
            vm.openNews(fromSettings = true)
            vm.dismissOverlay()
            assertEquals(Overlay.Settings, vm.uiState.value.overlay)
        }
    }

    @Test fun aScreenReaderStaysInWhatIsOpen() = launcher {
        rule.onNode(hasContentDescription("Sayfa 1 / 2", substring = true)).assertExists()
        vm.openPages()
        settle()
        rule.onNode(hasContentDescription("Sayfa 1 / 2", substring = true)).assertDoesNotExist()
        rule.onNode(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsActions.Dismiss))
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.Dismiss)
        settle()
        assertEquals(Overlay.None, vm.uiState.value.overlay)
        rule.onNode(hasContentDescription("Sayfa 1 / 2", substring = true)).assertExists()
    }

    @Test
    fun aWallpaperOfTheLauncherIsSetOnlyWhenAgreedTo() = launcher {
        val manager = android.app.WallpaperManager.getInstance(app)
        fun set() = org.robolectric.Shadows.shadowOf(manager).getBitmap(android.app.WallpaperManager.FLAG_SYSTEM)
        val before = set()
        vm.openSettings()
        settle()
        vm.openWallpapers()
        settle()
        picture("wallpapers")
        rule.onNode(hasContentDescription("Kuzey ışıkları")).performTouchInput { down(center); up() }
        settle()
        assertEquals(before, set())
        assertEquals(Overlay.Wallpapers, vm.uiState.value.overlay)
        back()
        assertEquals(Overlay.Settings, vm.uiState.value.overlay)
        vm.useWallpaper(com.liquidglass.launcher.customize.GlassWallpaper.AURORA)
        waitFor("the wallpaper") { set() != before }
        val picture = android.graphics.Bitmap.createBitmap(200, 400, android.graphics.Bitmap.Config.ARGB_8888)
        com.liquidglass.launcher.customize.GlassWallpaper.AURORA.draw(android.graphics.Canvas(picture), 200, 400)
        // Dark above, green light on the right.
        val light = picture.getPixel((picture.width * 0.85f).toInt(), (picture.height * 0.24f).toInt())
        assertTrue(android.graphics.Color.green(light) > 120 && android.graphics.Color.red(light) < 90)
        assertEquals(Overlay.None, vm.uiState.value.overlay)
    }

    @Test
    fun eachDayHasItsWallpaper() = launcher {
        val manager = android.app.WallpaperManager.getInstance(app)
        fun set() = org.robolectric.Shadows.shadowOf(manager).getBitmap(android.app.WallpaperManager.FLAG_SYSTEM)
        val daily = com.liquidglass.launcher.customize.DailyWallpaper(app)
        val day = java.time.LocalDate.of(2026, 12, 28)
        assertNotEquals(com.liquidglass.launcher.customize.DailyWallpaper.of(day), com.liquidglass.launcher.customize.DailyWallpaper.of(day.plusDays(1)))
        manager.setBitmap(android.graphics.Bitmap.createBitmap(3, 3, android.graphics.Bitmap.Config.ARGB_8888))
        kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.Default) { daily.refresh(day) }
        assertEquals("not asked for", 3, set()?.width)
        kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.Default) { daily.setOn(true) }
        assertNotEquals(3, set()?.width)
        manager.setBitmap(android.graphics.Bitmap.createBitmap(3, 3, android.graphics.Bitmap.Config.ARGB_8888))
        kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.Default) { daily.refresh() }
        assertEquals("once a day", 3, set()?.width)
        kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.Default) { daily.refresh(java.time.LocalDate.now().plusDays(1)) }
        assertNotEquals("the next day", 3, set()?.width)
        kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.Default) { daily.setOn(false) }

        vm.setDailyWallpaper(true)
        vm.openWallpapers()
        settle()
        picture("wallpapers-daily")
        vm.useWallpaper(com.liquidglass.launcher.customize.GlassWallpaper.AURORA)
        waitFor("one chosen by hand ends it") { !vm.uiState.value.settings.dailyWallpaper }
    }

    @Test
    fun theWebIsSearchedWhereTheUserWants() {
        fun first(engine: com.liquidglass.launcher.model.WebEngine) = com.liquidglass.launcher.data.search.WebSearch.intents(engine, "su & un").first()
        assertEquals(android.content.Intent.ACTION_WEB_SEARCH, first(com.liquidglass.launcher.model.WebEngine.PHONE).action)
        assertEquals("https://duckduckgo.com/?q=su%20%26%20un", first(com.liquidglass.launcher.model.WebEngine.DUCKDUCKGO).dataString)
        assertEquals("https://yandex.com.tr/search/?text=su%20%26%20un", first(com.liquidglass.launcher.model.WebEngine.YANDEX).dataString)
    }
}
