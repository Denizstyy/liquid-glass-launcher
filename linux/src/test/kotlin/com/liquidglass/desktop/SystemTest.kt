package com.liquidglass.desktop

import com.liquidglass.desktop.data.JsonFileStore
import com.liquidglass.desktop.desktop.AppScanner
import com.liquidglass.desktop.desktop.IconResolver
import com.liquidglass.desktop.ipc.Command
import com.liquidglass.desktop.ipc.SingleInstance
import com.liquidglass.desktop.model.LauncherSettings
import com.liquidglass.desktop.system.BatteryReader
import org.jetbrains.skia.Surface
import androidx.compose.ui.graphics.toPixelMap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class SystemTest {

    private fun tmp(): File = Files.createTempDirectory("lgl").toFile().apply { deleteOnExit() }

    private fun entry(name: String, extra: String = "") = "[Desktop Entry]\nType=Application\nName=$name\nExec=$name\n$extra\n"

    @Test fun scannerPrecedenceSubdirsAndHidden() {
        val root = tmp()
        val home = File(root, "home/.local/share/applications").apply { mkdirs() }
        val sys = File(root, "usr/share/applications").apply { mkdirs() }
        File(sys, "editor.desktop").writeText(entry("SystemEditor"))
        File(home, "editor.desktop").writeText(entry("MyEditor"))
        File(sys, "hidden.desktop").writeText(entry("Hidden", "NoDisplay=true"))
        File(home, "masked.desktop").writeText(entry("Masked", "Hidden=true"))
        File(sys, "masked.desktop").writeText(entry("ShouldNotShow"))
        File(sys, "kde").mkdirs()
        File(sys, "kde/konsole.desktop").writeText(entry("Konsole"))
        val env = mapOf("XDG_DATA_HOME" to File(root, "home/.local/share").path, "XDG_DATA_DIRS" to File(root, "usr/share").path, "PATH" to "/usr/bin")
        val scanner = AppScanner(env, File(root, "home").path)
        val apps = scanner.scan()
        assertEquals(listOf("Konsole", "MyEditor"), apps.map { it.name })
        assertEquals("kde-konsole.desktop", apps.first().id)
        val before = scanner.fingerprint()
        Thread.sleep(1100)
        File(sys, "new.desktop").writeText(entry("New"))
        assertTrue(before != scanner.fingerprint())
    }

    @Test fun iconThemeLookupPngAndSvg() {
        val root = tmp()
        val theme = File(root, "share/icons/hicolor")
        File(theme, "48x48/apps").mkdirs()
        File(theme, "scalable/apps").mkdirs()
        File(theme, "index.theme").writeText("[Icon Theme]\nName=Hicolor\nDirectories=48x48/apps,scalable/apps\n\n[48x48/apps]\nSize=48\nType=Fixed\n\n[scalable/apps]\nSize=128\nType=Scalable\n")
        val surface = Surface.makeRasterN32Premul(48, 48)
        surface.canvas.clear(0xFF3366FF.toInt())
        File(theme, "48x48/apps/png-app.png").writeBytes(surface.makeImageSnapshot().encodeToData()!!.bytes)
        File(theme, "scalable/apps/svg-app.svg").writeText("<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 16 16'><circle cx='8' cy='8' r='7' fill='#e33'/></svg>")
        val resolver = IconResolver(targetPx = 64, env = mapOf("XDG_DATA_DIRS" to File(root, "share").path), home = root.path, themeOverride = "hicolor")
        val png = resolver.load("png-app")
        val svg = resolver.load("svg-app")
        assertNotNull(png)
        assertNotNull(svg)
        assertEquals(64, png!!.width)
        assertEquals(64, svg!!.height)
        assertNull(resolver.load("missing-icon"))

        // Inkscape-style icon: width/height in px, no viewBox. Must fill the square, not a corner.
        File(theme, "scalable/apps/no-viewbox.svg").writeText("<svg xmlns='http://www.w3.org/2000/svg' width='48px' height='48px'><rect x='4' y='4' width='40' height='40' fill='#2a2'/></svg>")
        val pixels = resolver.load("no-viewbox")!!.toPixelMap()
        assertTrue("centre should be painted", pixels[32, 32].alpha > 0.9f)
        assertTrue("far corner should be painted", pixels[54, 54].alpha > 0.9f)

        File(theme, "scalable/apps/empty.svg").writeText("<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 16 16'></svg>")
        assertNull("blank renders fall back to the monogram", resolver.load("empty"))
    }

    @Test fun singleInstanceRoundTrip() {
        val socket = File(tmp(), "test.sock")
        val first = SingleInstance(socket)
        val received = CountDownLatch(1)
        val got = java.util.concurrent.atomic.AtomicReference<Command?>()
        assertTrue(first.listen { got.set(it); received.countDown() })
        assertTrue(SingleInstance(socket).sendToRunning(Command.TOGGLE))
        assertTrue(received.await(5, TimeUnit.SECONDS))
        assertEquals(Command.TOGGLE, got.get())
        // A second instance must not take over a live socket.
        assertFalse(SingleInstance(socket).listen { })
        got.set(null)
        assertTrue(SingleInstance(socket).sendToRunning(Command.SHOW))
        assertTrue(waitFor { got.get() == Command.SHOW })
        first.close()
        // A stale socket file left by a crash is replaced.
        socket.createNewFile()
        val third = SingleInstance(socket)
        assertTrue(third.listen { })
        third.close()
        assertFalse(SingleInstance(socket).sendToRunning(Command.SHOW))
    }

    @Test fun storeRoundTripAndCorruption() {
        val dir = tmp()
        val store = JsonFileStore(dir)
        assertEquals(LauncherSettings(), store.loadSettings())
        store.saveSettings(LauncherSettings(columns = 99, favorites = listOf("a", "a", "b")))
        val loaded = store.loadSettings()
        assertEquals(10, loaded.columns)
        assertEquals(listOf("a", "b"), loaded.favorites)
        File(dir, "settings.json").writeText("{ broken")
        assertEquals(LauncherSettings(), store.loadSettings())
        assertTrue(dir.listFiles()!!.any { it.name.startsWith("settings.json.bozuk-") })
    }

    @Test fun batteryFromSysfs() {
        val root = tmp()
        File(root, "BAT0").apply { mkdirs() }.also {
            File(it, "type").writeText("Battery\n"); File(it, "capacity").writeText("57\n"); File(it, "status").writeText("Discharging\n")
        }
        File(root, "AC").apply { mkdirs() }.also { File(it, "type").writeText("Mains\n"); File(it, "online").writeText("0\n") }
        val status = BatteryReader(root).read()!!
        assertEquals(57, status.percent)
        assertFalse(status.charging)
        assertNull(BatteryReader(tmp()).read())
    }

    private fun waitFor(condition: () -> Boolean): Boolean {
        val end = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < end) {
            if (condition()) return true
            Thread.sleep(20)
        }
        return false
    }
}
