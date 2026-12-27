package com.liquidglass.desktop

import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import com.liquidglass.code.CodeSuggestion
import com.liquidglass.desktop.model.AppCategory
import com.liquidglass.desktop.model.DesktopApp
import com.liquidglass.desktop.model.LauncherSettings
import com.liquidglass.desktop.model.MotionLevel
import com.liquidglass.desktop.model.ViewMode
import com.liquidglass.desktop.state.LauncherUiState
import com.liquidglass.desktop.system.Shell
import com.liquidglass.desktop.system.SystemMotion
import com.liquidglass.desktop.system.WallpaperProcessor
import com.liquidglass.desktop.ui.LauncherActions
import com.liquidglass.desktop.ui.LauncherScreen
import com.liquidglass.desktop.ui.drawCover
import com.liquidglass.desktop.ui.lingering
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Image
import org.jetbrains.skia.Surface
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import java.util.concurrent.Executors

/** Opening, closing and what happens to the animations when they are turned off. */
class MotionTest {

    /** One scene on a clock the test moves itself; a single thread owns it, as in the application. */
    private class Scene(content: @Composable () -> Unit) {
        private val executor = Executors.newSingleThreadExecutor()
        private val ui = executor.asCoroutineDispatcher()
        private val scene = runBlocking(ui) { ImageComposeScene(W, H, Density(1f), ui, content) }
        private var now = 0L

        /** Runs [ms] in frames of a 60 Hz screen and returns the last one's pixels. */
        fun run(ms: Int): ByteArray {
            var image = frame()
            repeat(ms / 16) {
                now += 16_000_000L
                image = frame()
            }
            return pixels(image)
        }

        private fun frame(): Image {
            runBlocking(ui) { Snapshot.sendApplyNotifications() }
            // Whatever that started has had its turn on the thread by now.
            return runBlocking(ui) { scene.render(now) }
        }

        fun click(x: Float, y: Float) = runBlocking(ui) {
            scene.sendPointerEvent(PointerEventType.Press, Offset(x, y))
            scene.sendPointerEvent(PointerEventType.Release, Offset(x, y))
        }

        fun close() {
            runBlocking(ui) { scene.close() }
            executor.shutdown()
        }
    }

    private var backgroundClicks = 0

    private val actions = object : LauncherActions {
        override fun launch(app: DesktopApp) = Unit
        override fun onQueryChange(query: String) = Unit
        override fun launchSelected() = Unit
        override fun setPage(page: Int) = Unit
        override fun setViewMode(mode: ViewMode) = Unit
        override fun openCategory(category: AppCategory?) = Unit
        override fun onBackgroundClick() { backgroundClicks++ }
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
    }

    private fun state(motion: MotionLevel): LauncherUiState {
        val app = fakeApp("Terminal")
        val surface = Surface.makeRasterN32Premul(W, H)
        surface.canvas.clear(0xFF204060.toInt())
        surface.canvas.drawRect(org.jetbrains.skia.Rect(100f, 100f, 300f, 200f), org.jetbrains.skia.Paint().apply { color = 0xFFFFB040.toInt() })
        return LauncherUiState(
            loading = false, apps = listOf(app), homeApps = listOf(app), favorites = listOf(app),
            settings = LauncherSettings(motion = motion, showWidgets = false),
            wallpaper = WallpaperProcessor.fromImage(surface.makeImageSnapshot(), 20, "test"),
        )
    }

    private fun launcher(state: () -> LauncherUiState) = Scene {
        LauncherScreen(state(), actions, FocusRequester(), {}, message = null, settingsContent = { Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Red) }) })
    }

    @Test fun openingStartsAndClosingEndsAtTheDesktopsWallpaper() {
        for (motion in MotionLevel.entries) {
            val open = state(motion)
            var shown by mutableStateOf(open)
            val scene = launcher { shown }
            val desktop = Scene { Box(Modifier.fillMaxSize().drawBehind { drawCover(open.wallpaper!!.sharp, IntSize(W, H), Offset.Zero) }) }
            val wallpaper = desktop.run(0)
            assertArrayEquals("$motion opening", wallpaper, scene.run(0))
            assertFalse("$motion open", wallpaper.contentEquals(scene.run(1_200)))
            shown = open.copy(visible = false)
            assertFalse("$motion closing at once", wallpaper.contentEquals(scene.run(48)))
            assertArrayEquals("$motion closed", wallpaper, scene.run(400))
            scene.close()
            desktop.close()
        }
    }

    /** Hiding shuts the settings in the same step; they must fade with the window, not come back later. */
    @Test fun sheetsLeaveWithTheWindowAndStayGone() {
        val open = state(MotionLevel.RICH)
        var shown by mutableStateOf(open.copy(settingsOpen = true))
        val scene = launcher { shown }
        fun red(pixels: ByteArray): Int = pixels[(H / 2 * W + 5) * 4 + 2].toInt() and 0xFF
        assertEquals(255, red(scene.run(1_000)))
        shown = open.copy(visible = false)
        assertTrue(red(scene.run(48)) > 60)
        scene.run(400)
        val plain = launcher { open }
        val expected = red(plain.run(1_200))
        shown = open.copy(focusSearchTick = 1)
        // Only the wallpaper (red 0x20) can be here so early.
        assertTrue(red(scene.run(64)) <= 0x24)
        assertEquals(expected, red(scene.run(1_200)))
        scene.close()
        plain.close()
    }

    @Test fun aLeavingWindowTakesNoClicks() {
        val open = state(MotionLevel.RICH)
        var shown by mutableStateOf(open)
        val scene = launcher { shown }
        scene.run(1_000)
        scene.click(5f, H / 2f)
        assertEquals(1, backgroundClicks)
        shown = open.copy(visible = false)
        scene.run(48)
        scene.click(5f, H / 2f)
        assertEquals(1, backgroundClicks)
        scene.close()
    }

    @Test fun closedThingsLingerOnlyWhenTheyCanAnimate() {
        var value by mutableStateOf<String?>("a")
        var kept: String? = null
        var gone: String? = null
        val scene = Scene {
            kept = lingering(value, 60_000)
            gone = lingering(value, 0)
        }
        scene.run(32)
        value = "b"
        scene.run(32)
        assertEquals("b" to "b", kept to gone)
        value = null
        scene.run(32)
        assertEquals("b" to null, kept to gone)
        scene.close()
    }

    @Test fun theSystemsSettingLowersTheUsersChoice() {
        val settings = LauncherSettings(motion = MotionLevel.RICH)
        assertEquals(MotionLevel.RICH, LauncherUiState(settings = settings).motion)
        assertEquals(MotionLevel.REDUCED, LauncherUiState(settings = settings, systemStill = true).motion)
    }

    @Test fun readsTheSystemsSetting() {
        val config = Files.createTempDirectory("lgl-motion").toFile()
        fun gsettings(answer: String?) = object : Shell {
            override fun has(tool: String) = answer != null
            override fun run(command: List<String>, timeoutMs: Long) = answer
            override fun start(command: List<String>): Process? = null
        }
        try {
            assertTrue(SystemMotion(gsettings("false\n"), config, "ubuntu:GNOME").isOff())
            assertFalse(SystemMotion(gsettings("true\n"), config, "ubuntu:GNOME").isOff())
            assertFalse(SystemMotion(gsettings(null), config, "").isOff())
            config.resolve("gtk-3.0").mkdirs()
            config.resolve("gtk-3.0/settings.ini").writeText("[Settings]\ngtk-enable-animations = 0\n")
            assertTrue(SystemMotion(gsettings(null), config, "").isOff())
            config.resolve("kdeglobals").writeText("[KDE]\nAnimationDurationFactor=0\n")
            assertTrue(SystemMotion(gsettings("true"), config, "KDE").isOff())
            config.resolve("kdeglobals").writeText("[KDE]\nAnimationDurationFactor=0.5\n")
            assertFalse(SystemMotion(gsettings("true"), config, "KDE").isOff())
        } finally {
            config.deleteRecursively()
        }
    }

    private companion object {
        const val W = 800
        const val H = 600

        fun pixels(image: Image): ByteArray = Bitmap.makeFromImage(image).readPixels()!!
    }
}
