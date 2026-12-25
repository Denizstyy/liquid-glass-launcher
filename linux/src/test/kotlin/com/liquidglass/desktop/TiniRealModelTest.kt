package com.liquidglass.desktop

import com.liquidglass.desktop.ai.DesktopTini
import com.liquidglass.desktop.model.LauncherSettings
import com.liquidglass.desktop.model.ThemeMode
import com.liquidglass.desktop.state.DesktopCustomizer
import com.liquidglass.desktop.state.LockerCustomizer
import com.liquidglass.tini.AiApp
import com.liquidglass.tini.AiEngine
import com.liquidglass.tini.AiReply
import com.liquidglass.tini.TiniServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** The real model behind the real engine. Skipped unless TINI_SERVER (llama-server) and TINI_MODEL (.gguf) are set. */
class TiniRealModelTest {
    @Test fun chatsAndCustomizesTheDesktop() {
        val binary = File(System.getenv("TINI_SERVER").orEmpty())
        val model = File(System.getenv("TINI_MODEL").orEmpty())
        assumeTrue(binary.isFile && model.isFile)
        val server = TiniServer(binary = binary, libDir = binary.parentFile, logFile = File.createTempFile("tini", ".log"), threads = 4)
        var settings = LauncherSettings()
        val painted = ArrayList<Pair<Int, Int>>()
        val look = DesktopCustomizer(read = { settings }, update = { settings = it(settings) }, paintWallpaper = { a, b -> painted += a to b; "/tmp/tini-wallpaper-1.png" })
        val lock = LockerCustomizer(read = { settings }, update = { settings = it(settings) }, locker = { "swaylock" })
        val apps = listOf("Firefox", "Dosyalar", "Terminal", "Ayarlar").map { AiApp("$it.desktop", it, null) }
        val engine = AiEngine(DesktopTini, { server.ensureRunning(model, it) }, server::done)
        fun ask(q: String): AiReply.Answer {
            val t = System.nanoTime()
            val r = engine.send(q, apps, {}, { id -> apps.first { it.id == id }.name }, { true }, lock, look = look)
            println("TINI> $q\n  [${(System.nanoTime() - t) / 1_000_000} ms] $r")
            return r as AiReply.Answer
        }
        try {
            val t = System.nanoTime()
            assertTrue(engine.warmUp())
            println("TINI> warm-up [${(System.nanoTime() - t) / 1_000_000} ms]")
            assertTrue(ask("Selam, sen kimsin?").text.isNotBlank())
            assertTrue(ask("Fransa'nın başkenti neresi?").text.contains("Paris"))
            ask("Bana iki cümlelik bir masal anlat")
            ask("Linux'ta gizli dosyaları nasıl görürüm?")
            engine.reset()
            ask("Duvar kağıdımı gün batımı gibi yap")
            assertEquals(1, painted.size)
            assertEquals("/tmp/tini-wallpaper-1.png", settings.wallpaperPath)
            engine.reset()
            ask("Masaüstümü daha ferah ve aydınlık bir temaya geçirir misin")
            assertEquals(ThemeMode.LIGHT, settings.theme)
            assertTrue(server.running)
        } finally {
            server.stop()
        }
        assertFalse(server.running)
    }
}
