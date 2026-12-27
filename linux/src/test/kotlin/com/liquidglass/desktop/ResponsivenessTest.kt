package com.liquidglass.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.dp
import com.liquidglass.desktop.data.JsonFileStore
import com.liquidglass.desktop.desktop.IconResolver
import com.liquidglass.desktop.desktop.runCommand
import com.liquidglass.desktop.model.DesktopApp
import com.liquidglass.desktop.state.LauncherViewModel
import com.liquidglass.desktop.state.ShellViewModel
import com.liquidglass.desktop.system.BrightnessControl
import com.liquidglass.desktop.system.Shell
import com.liquidglass.desktop.system.VolumeControl
import com.liquidglass.desktop.ui.AppIcon
import com.liquidglass.desktop.ui.LocalIconResolver
import com.liquidglass.desktop.ui.shell.mouseClicks
import com.liquidglass.desktop.wm.WindowSnapshot
import com.liquidglass.desktop.wm.WindowSource
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Image
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Files
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.CoroutineContext

/** Slow tools, fast hands and busy windows must not freeze the shell or lose input. */
class ResponsivenessTest {

    private fun elapsedMs(block: () -> Unit): Long {
        val start = System.nanoTime()
        block()
        return (System.nanoTime() - start) / 1_000_000
    }

    // ------------------------------------------------------------- commands

    @Test(timeout = 20_000) fun aHangingCommandIsStoppedAtItsTimeout() {
        val pid = Files.createTempFile("lgl-pid", "").toFile()
        val took = elapsedMs { assertNull(runCommand(listOf("sh", "-c", "sleep 15 & echo $! > ${pid.path}; wait"), 400)) }
        assertTrue("took $took ms", took < 3_000)
        // What the command had started is gone too.
        val child = pid.readText().trim().toLong()
        val end = System.nanoTime() + 3_000_000_000
        while (ProcessHandle.of(child).map { it.isAlive }.orElse(false) && System.nanoTime() < end) Thread.sleep(20)
        assertTrue("the child still runs", !ProcessHandle.of(child).map { it.isAlive }.orElse(false))
        pid.delete()
    }

    /** A locker that goes to the background keeps the pipe open; the command itself has ended well. */
    @Test(timeout = 20_000) fun aBackgroundChildDoesNotHoldTheAnswer() {
        val took = elapsedMs { assertEquals("ok", runCommand(listOf("sh", "-c", "echo ok; sleep 6 &"), 2_000)?.trim()) }
        assertTrue("took $took ms", took < 3_000)
    }

    @Test fun commandsStillAnswerInFull() {
        assertEquals(200_000, runCommand(listOf("sh", "-c", "head -c 200000 /dev/zero | tr '\\0' x"))?.length)
        assertNull(runCommand(listOf("sh", "-c", "echo x; exit 3")))
        assertNull(runCommand(listOf("/no/such/tool")))
    }

    // -------------------------------------------------------------- sliders

    private object NoWindows : WindowSource {
        override fun managerName(): String? = null
        override fun snapshot() = WindowSnapshot(emptyList(), 0, 0, 1, false)
        override fun icon(id: Long, size: Int): BufferedImage? = null
        override fun activate(id: Long) = Unit
        override fun minimize(id: Long) = Unit
        override fun close(id: Long) = Unit
        override fun switchDesktop(index: Int) = Unit
        override fun setShowingDesktop(show: Boolean) = Unit
    }

    /** `wpctl` whose calls take a different time each; counts how many run at once. */
    private class SlowSound : Shell {
        val running = AtomicInteger()
        val most = AtomicInteger()
        val calls = AtomicInteger()
        @Volatile var volume = "0.40"

        override fun has(tool: String) = tool == "wpctl"
        override fun start(command: List<String>): Process? = null
        override fun run(command: List<String>, timeoutMs: Long): String? {
            if (command[1] == "get-volume") {
                val answer = "Volume: $volume"
                Thread.sleep(15)
                return answer
            }
            val n = calls.incrementAndGet()
            most.accumulateAndGet(running.incrementAndGet(), ::maxOf)
            Thread.sleep(if (n % 2 == 0) 5L else 60L)
            volume = command.last()
            running.decrementAndGet()
            return ""
        }
    }

    @Test(timeout = 30_000) fun draggingTheVolumeEndsWhereItWasLetGo() {
        val dir = Files.createTempDirectory("lgl-volume").toFile()
        val sound = SlowSound()
        Executors.newSingleThreadExecutor().asCoroutineDispatcher().use { main ->
            val scope = CoroutineScope(SupervisorJob() + main)
            val vm = ShellViewModel(
                scope, NoWindows, LauncherViewModel(scope, store = JsonFileStore(dir), startVisible = false),
                volumeControl = VolumeControl(sound), brightnessControl = BrightnessControl(File(dir, "none"), sound), desktopDir = dir,
            )
            val shown = ArrayList<Int>()
            runBlocking {
                withContext(main) { vm.start() }
                for (percent in 41..90) {
                    withContext(main) { vm.setVolume(percent) }
                    Thread.sleep(8)
                    shown += withContext(main) { vm.state.value.volume!!.percent }
                }
                val end = System.nanoTime() + 1_500_000_000
                while (System.nanoTime() < end) {
                    Thread.sleep(8)
                    shown += withContext(main) { vm.state.value.volume!!.percent }
                }
            }
            scope.cancel()
            assertEquals("0.90", sound.volume)
            assertEquals("one wpctl at a time", 1, sound.most.get())
            assertEquals("the slider never jumps back", shown.sorted(), shown)
            assertEquals(90, shown.last())
        }
        dir.deleteRecursively()
    }

    // ------------------------------------------------------- drawing, input

    private fun pixel(image: Image, x: Int, y: Int): Int = Bitmap.makeFromImage(image).getColor(x, y)

    @Test fun aKnownIconIsThereInTheFirstFrame() {
        ImageComposeScene(4, 4).close()
        val file = Files.createTempFile("lgl-icon", ".svg").toFile()
        file.writeText("""<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 10 10"><rect width="10" height="10" fill="#00ff00"/></svg>""")
        val resolver = IconResolver(themeOverride = "none")
        assertNotNull(resolver.load(file.path))
        val app = DesktopApp("a", "A", null, null, emptyList(), emptyList(), file.path, "a", false, null, "/a.desktop")
        // As on the real event thread, coroutines go on after the frame that started them.
        val later = object : CoroutineDispatcher() {
            override fun dispatch(context: CoroutineContext, block: Runnable) = Unit
        }
        val scene = ImageComposeScene(40, 40, coroutineContext = later) {
            CompositionLocalProvider(LocalIconResolver provides resolver) { AppIcon(app, 40.dp) }
        }
        assertEquals(0xFF00FF00.toInt(), pixel(scene.render(0), 20, 20))
        scene.close()
        file.delete()
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Test fun aClickSurvivesATitleChangeUnderIt() {
        var title by mutableStateOf("1")
        val clicked = ArrayList<String>()
        val scene = ImageComposeScene(40, 40) {
            val now = title
            Box(Modifier.fillMaxSize().mouseClicks(onPrimary = { clicked += now }))
        }
        scene.render(0)
        scene.sendPointerEvent(PointerEventType.Move, Offset(20f, 20f))
        scene.sendPointerEvent(PointerEventType.Press, Offset(20f, 20f), button = PointerButton.Primary)
        title = "2"
        scene.render(16_000_000)
        scene.sendPointerEvent(PointerEventType.Release, Offset(20f, 20f), button = PointerButton.Primary)
        scene.render(32_000_000)
        assertEquals(listOf("2"), clicked)
        scene.close()
    }
}
