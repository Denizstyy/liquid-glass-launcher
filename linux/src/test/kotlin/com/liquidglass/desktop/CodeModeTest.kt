package com.liquidglass.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.MouseButton
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.liquidglass.code.CodeApp
import com.liquidglass.code.CodeSuggestion
import com.liquidglass.code.CodeSuggestions
import com.liquidglass.code.CodeTools
import com.liquidglass.desktop.data.JsonFileStore
import com.liquidglass.desktop.desktop.AppLauncher
import com.liquidglass.desktop.desktop.AppScanner
import com.liquidglass.desktop.model.AppCategory
import com.liquidglass.desktop.model.DesktopApp
import com.liquidglass.desktop.model.LauncherSettings
import com.liquidglass.desktop.model.ThemeMode
import com.liquidglass.desktop.model.ViewMode
import com.liquidglass.desktop.state.DesktopCustomizer
import com.liquidglass.desktop.state.DesktopItem
import com.liquidglass.desktop.state.LauncherEvent
import com.liquidglass.desktop.state.LauncherUiState
import com.liquidglass.desktop.state.LauncherViewModel
import com.liquidglass.desktop.state.Search
import com.liquidglass.desktop.state.search.SearchGroup
import com.liquidglass.desktop.state.search.SearchHit
import com.liquidglass.desktop.system.CodeWallpaper
import com.liquidglass.desktop.system.WallpaperProcessor
import com.liquidglass.desktop.ui.LauncherActions
import com.liquidglass.desktop.ui.LauncherScreen
import com.liquidglass.desktop.ui.LocalMotion
import com.liquidglass.desktop.ui.LocalRootSize
import com.liquidglass.desktop.ui.shell.DesktopActions
import com.liquidglass.desktop.ui.shell.ShellDesktop
import com.liquidglass.desktop.model.MotionLevel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.jetbrains.skia.Image
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** Holds the real screens with a mouse, and checks what the mode changes and what it leaves alone. */
@OptIn(ExperimentalTestApi::class)
class CodeModeTest {

    private val outDir = File(System.getProperty("liquidglass.screenshotDir") ?: "build/screenshots").apply { mkdirs() }

    private val apps = listOf(
        fakeApp("Dosyalar", categories = listOf("FileManager")), fakeApp("Takvim", categories = listOf("Calendar")), fakeApp("Müzik", categories = listOf("AudioVideo")),
        fakeApp("KeePassXC", categories = listOf("Utility", "Security")), fakeApp("Burp Suite", categories = listOf("Security")),
        fakeApp("Wireshark", categories = listOf("Network", "Monitor")), fakeApp("Nmap", categories = listOf("Network", "Security")),
        fakeApp("Terminal", categories = listOf("System", "TerminalEmulator")), fakeApp("htop", categories = listOf("System", "Monitor")), fakeApp("Alacritty", categories = listOf("System", "TerminalEmulator")),
        fakeApp("VSCodium", categories = listOf("Development", "IDE")), fakeApp("Git Cola", categories = listOf("Development", "RevisionControl")), fakeApp("DBeaver", categories = listOf("Development", "Database")),
        fakeApp("Qt Creator", categories = listOf("Development", "IDE")), fakeApp("GNOME Builder", categories = listOf("Development", "IDE")),
    )

    private fun wallpaper() = WallpaperProcessor.fromImage(CodeWallpaper.paint(320, 200, 1f), 20, "test")

    private val start = LauncherUiState(
        loading = false,
        apps = apps,
        settings = LauncherSettings(motion = MotionLevel.STANDARD, favorites = apps.take(3).map { it.id }, homeApps = apps.take(3).map { it.id }, showWidgets = false),
        favorites = apps.take(3),
        homeApps = apps.take(3),
        library = apps.groupBy { AppCategory.of(it) }.toList(),
        codeTools = CodeTools.build(apps, CodeSuggestions.linux) { CodeApp(it.id, it.name, it.categories) },
        codeWallpaper = CodeWallpaper.create(48),
    )

    /** The view model's part, reduced to what the screens need. */
    private inner class Fake(val state: MutableStateFlow<LauncherUiState> = MutableStateFlow(start)) : LauncherActions, DesktopActions {
        val calls = ArrayList<String>()
        override fun launch(app: DesktopApp) { calls += "launch ${app.name}" }
        override fun onQueryChange(query: String) = state.update { it.copy(query = query, groups = listOf(SearchGroup("apps", "Uygulamalar", Search.rank(apps, query, emptyMap()).map { a -> SearchHit.App(a) }))) }
        override fun launchSelected() = Unit
        override fun setPage(page: Int) = Unit
        override fun setViewMode(mode: ViewMode) = state.update { it.copy(viewMode = mode) }
        override fun openCategory(category: AppCategory?) = Unit
        override fun onBackgroundClick() { calls += "background" }
        override fun toggleFavorite(app: DesktopApp) = Unit
        override fun moveFavorite(app: DesktopApp, delta: Int) = Unit
        override fun toggleHome(app: DesktopApp) = Unit
        override fun openSettings(open: Boolean) = Unit
        override fun mediaPlayPause() = Unit
        override fun mediaNext() = Unit
        override fun mediaPrevious() = Unit
        override fun askAssistant(question: String?) = Unit
        override fun open(item: DesktopItem) { calls += "open ${item.name}" }
        override fun openMenu(at: Offset) { calls += "menu" }
        override fun enterCodeMode() { calls += "enter"; mode(true) }
        override fun exitCodeMode() { calls += "exit"; mode(false) }
        override fun openSuggestion(tool: CodeSuggestion) { calls += "suggest ${tool.name}" }
        private fun mode(on: Boolean) = state.update { it.copy(settings = it.settings.copy(codeMode = on)) }
        val on get() = state.value.settings.codeMode
    }

    private fun launcherTest(body: ComposeUiTest.(Fake) -> Unit) = runDesktopComposeUiTest(WIDTH, HEIGHT) {
        val fake = Fake()
        setContent {
            val state by fake.state.collectAsState()
            Box(Modifier.size(WIDTH.dp, HEIGHT.dp).testTag("root")) {
                LauncherScreen(state, fake, FocusRequester(), {}, null, settingsContent = {})
            }
        }
        mainClock.autoAdvance = false
        mainClock.advanceTimeBy(1_000)
        body(fake)
    }

    private fun desktopTest(items: List<DesktopItem>, body: ComposeUiTest.(Fake) -> Unit) = runDesktopComposeUiTest(WIDTH, HEIGHT) {
        val fake = Fake(MutableStateFlow(start.copy(settings = start.settings.copy(showWidgets = true))))
        setContent {
            val state by fake.state.collectAsState()
            CompositionLocalProvider(LocalMotion provides MotionLevel.STANDARD, LocalRootSize provides IntSize(WIDTH, HEIGHT)) {
                Box(Modifier.size(WIDTH.dp, (HEIGHT - PANEL_HEIGHT).dp).testTag("root")) { ShellDesktop(state, items, fake) }
            }
        }
        mainClock.autoAdvance = false
        mainClock.advanceTimeBy(1_000)
        body(fake)
    }

    private fun ComposeUiTest.press(x: Float, y: Float, button: MouseButton = MouseButton.Primary) =
        onNodeWithTag("root").performMouseInput { moveTo(Offset(x, y)); press(button) }

    private fun ComposeUiTest.release(button: MouseButton = MouseButton.Primary) = onNodeWithTag("root").performMouseInput { release(button) }

    private fun ComposeUiTest.picture(name: String) {
        val image = onNodeWithTag("root").captureToImage()
        val bytes = Image.makeFromBitmap(image.asSkiaBitmap()).encodeToData()!!.bytes
        File(outDir, "$name.png").writeBytes(bytes)
        assertTrue("$name looks empty", bytes.size > 30_000)
    }

    private fun ComposeUiTest.shows(text: String) = onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    @Test fun holdingTheLauncherOpensTheToolsAndExitBringsTheHomePageBack() = launcherTest { fake ->
        press(1200f, 420f)
        mainClock.advanceTimeBy(2_000)
        picture("linux-code-ring")
        assertFalse("two seconds are not enough", fake.on)
        mainClock.advanceTimeBy(1_100)
        assertTrue(fake.on)
        mainClock.advanceTimeBy(250)
        picture("linux-code-opening")
        release()
        mainClock.advanceTimeBy(1_000)
        assertEquals("letting go neither closes the launcher nor starts anything", listOf("enter"), fake.calls)
        assertTrue(shows("Güvenlik") && shows("Kod") && shows("15 kurulu araç").not())
        assertFalse("the home page is not there any more", shows("Takvim"))
        picture("linux-code-mode")

        onNodeWithText("Git Cola").performClick()
        onNodeWithText("Ghidra").performClick()
        mainClock.advanceTimeBy(200)
        assertEquals(listOf("enter", "launch Git Cola", "suggest Ghidra"), fake.calls)
        assertTrue("starting a tool leaves the mode on", fake.on)

        onNodeWithText("Çık").performClick()
        mainClock.advanceTimeBy(200)
        picture("linux-code-closing")
        mainClock.advanceTimeBy(1_000)
        assertFalse(fake.on)
        assertTrue(shows("Takvim"))
        assertFalse(shows("Güvenlik"))
        assertEquals("nothing else changed", start.settings, fake.state.value.settings)
    }

    @Test fun holdingAnAppOpensTheModeInsteadOfStartingIt() = launcherTest { fake ->
        val icon = onAllNodesWithText("Takvim").fetchSemanticsNodes().first().boundsInRoot.center
        press(icon.x, icon.y)
        mainClock.advanceTimeBy(3_100)
        release()
        mainClock.advanceTimeBy(800)
        assertEquals(listOf("enter"), fake.calls)
    }

    @Test fun shorterMovedOrOtherPressesDoNotOpenIt() = launcherTest { fake ->
        press(1200f, 420f)
        mainClock.advanceTimeBy(2_700)
        release()
        mainClock.advanceTimeBy(1_000)
        assertFalse(fake.on)
        press(1200f, 420f)
        mainClock.advanceTimeBy(1_000)
        onNodeWithTag("root").performMouseInput { moveBy(Offset(0f, 90f)) }
        mainClock.advanceTimeBy(3_000)
        release()
        assertFalse("moved away", fake.on)
        press(1200f, 420f, MouseButton.Secondary)
        mainClock.advanceTimeBy(3_500)
        release(MouseButton.Secondary)
        assertFalse("the right button has its own menu", fake.on)
        fake.setViewMode(ViewMode.LIBRARY)
        mainClock.advanceTimeBy(500)
        press(1590f, 420f)
        mainClock.advanceTimeBy(3_500)
        release()
        assertFalse("only the home page opens it", fake.on)
    }

    @Test fun searchWorksInTheMode() = launcherTest { fake ->
        fake.enterCodeMode()
        mainClock.advanceTimeBy(1_000)
        val field = onNode(hasSetTextAction())
        field.performTextInput("wire")
        mainClock.advanceTimeBy(600)
        assertEquals("wire", fake.state.value.query)
        assertFalse(shows("Güvenlik"))
        picture("linux-code-search")
        field.performTextClearance()
        mainClock.advanceTimeBy(600)
        assertEquals("deleting the text ends the search", "", fake.state.value.query)
        assertTrue(shows("Güvenlik"))
    }

    @Test fun theDesktopOpensAndClosesItToo() {
        val folder = DesktopItem(File("/tmp/Projeler"), "Projeler", app = null, iconName = "folder", directory = true)
        desktopTest(listOf(folder)) { fake ->
            assertTrue(shows("Projeler"))
            press(700f, 400f)
            mainClock.advanceTimeBy(3_100)
            release()
            mainClock.advanceTimeBy(1_000)
            assertTrue(fake.on)
            assertFalse(shows("Projeler"))
            picture("linux-code-desktop")
            onNodeWithText("Wireshark").performClick()
            assertEquals("launch Wireshark", fake.calls.last())
            press(700f, 780f)
            mainClock.advanceTimeBy(3_100)
            release()
            assertEquals("holding inside the mode does nothing", 1, fake.calls.count { it == "enter" })
            press(20f, 700f, MouseButton.Secondary)
            release(MouseButton.Secondary)
            assertEquals("the desktop menu still opens", "menu", fake.calls.last())
            onNodeWithText("Çık").performClick()
            mainClock.advanceTimeBy(1_000)
            assertFalse(fake.on)
            assertTrue(shows("Projeler"))
            press(700f, 400f)
            mainClock.advanceTimeBy(3_100)
            release()
            assertTrue("it can be opened again", fake.on)
        }
    }

    // ---------------------------------------------------------------- view model

    private fun viewModelTest(saved: LauncherSettings? = null, body: suspend (LauncherViewModel, JsonFileStore, MutableList<String>) -> Unit) {
        val home = Files.createTempDirectory("lgl-code").toFile()
        val dir = File(home, "applications").apply { mkdirs() }
        File(dir, "tool.desktop").writeText("[Desktop Entry]\nType=Application\nName=Wireshark\nExec=true\nCategories=Network;Monitor;\n")
        File(dir, "takvim.desktop").writeText("[Desktop Entry]\nType=Application\nName=Takvim\nExec=true\nCategories=Office;Calendar;\n")
        val store = JsonFileStore(File(home, "config"))
        saved?.let(store::saveSettings)
        val scanner = AppScanner(env = mapOf("XDG_DATA_HOME" to home.path, "XDG_DATA_DIRS" to home.path), home = home.path)
        val opened = java.util.Collections.synchronizedList(ArrayList<String>())
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val vm = LauncherViewModel(
                scope = scope, scanner = scanner, launcher = AppLauncher(scanner), store = store,
                paintCode = { WallpaperProcessor.fromImage(CodeWallpaper.paint(320, 200, 1f), it, "code") },
                openUrl = { opened += it; "ghidra" !in it.lowercase() },
            )
            vm.start()
            runBlocking {
                withTimeout(10_000) { vm.state.first { !it.loading && it.settings.homeApps != null } }
                body(vm, store, opened)
            }
        } finally {
            scope.cancel()
            home.deleteRecursively()
        }
    }

    @Test fun theModeIsOneFlagAndEverythingElseStays() = viewModelTest { vm, store, _ ->
        val before = vm.state.value.settings
        assertEquals(listOf("Wireshark"), vm.state.value.codeTools.sections.flatMap { it.apps }.map { it.name })
        vm.onQueryChange("tak")
        vm.enterCodeMode()
        assertEquals(before.copy(codeMode = true), vm.state.value.settings)
        assertEquals("", vm.state.value.query)
        withTimeout(5_000) { vm.state.first { it.codeWallpaper != null } }
        assertEquals("code", vm.state.value.shownWallpaper?.source)
        vm.saveNow()
        withTimeout(5_000) { while (!store.loadSettings().codeMode) kotlinx.coroutines.delay(20) }
        vm.updateSettings { it.copy(iconSize = 96) }
        assertTrue("other settings do not end it", vm.state.value.settings.codeMode)
        vm.updateSettings { it.copy(iconSize = before.iconSize) }
        vm.exitCodeMode()
        assertEquals(before, vm.state.value.settings)
        withTimeout(5_000) { vm.state.first { it.codeWallpaper == null } }
    }

    @Test fun aNewLookEndsTheModeAndIsKept() = viewModelTest { vm, _, _ ->
        vm.enterCodeMode()
        vm.setTheme(ThemeMode.LIGHT)
        assertFalse(vm.state.value.settings.codeMode)
        assertEquals(ThemeMode.LIGHT, vm.state.value.settings.theme)
        // Tini's restyle writes the whole look at once; the flag must not come back with it.
        val tini = DesktopCustomizer(read = { vm.state.value.settings }, update = { vm.updateSettings(it) }, paintWallpaper = { _, _ -> "/tmp/tini-wallpaper-1.png" })
        vm.enterCodeMode()
        val outcome = tini.apply(mapOf("wallpaper_color" to "#112233", "icon_size" to "large"))
        assertTrue(outcome.ok)
        assertFalse(vm.state.value.settings.codeMode)
        assertEquals("/tmp/tini-wallpaper-1.png", vm.state.value.settings.wallpaperPath)
    }

    @Test fun aRestartInTheModeComesBackInIt() = viewModelTest(LauncherSettings(codeMode = true, homeApps = listOf("takvim.desktop"))) { vm, _, _ ->
        assertTrue(vm.state.value.settings.codeMode)
        withTimeout(5_000) { vm.state.first { it.codeWallpaper != null } }
        vm.exitCodeMode()
        assertEquals(LauncherSettings(homeApps = listOf("takvim.desktop")), vm.state.value.settings)
    }

    @Test fun suggestionsOpenInTheBrowserAndFailuresAreSaid() = viewModelTest { vm, _, opened ->
        vm.openSuggestion(CodeSuggestions.linux.first { it.name == "KeePassXC" })
        withTimeout(5_000) { vm.state.first { !it.visible } }
        assertEquals(listOf("https://flathub.org/apps/org.keepassxc.KeePassXC"), opened.toList())
        vm.show()
        vm.openSuggestion(CodeSuggestions.linux.first { it.name == "Ghidra" })
        val event = withTimeout(5_000) { vm.events.first() }
        assertTrue((event as LauncherEvent.Message).text.contains("flathub.org"))
        assertTrue("the launcher stays open to say so", vm.state.value.visible)
    }
}

private const val WIDTH = 1600
private const val HEIGHT = 1000
