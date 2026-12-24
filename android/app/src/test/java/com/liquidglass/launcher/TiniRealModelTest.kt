package com.liquidglass.launcher

import androidx.test.core.app.ApplicationProvider
import com.liquidglass.launcher.ai.AiApp
import com.liquidglass.launcher.ai.AiEngine
import com.liquidglass.launcher.ai.AiReply
import com.liquidglass.launcher.ai.TiniServer
import com.liquidglass.launcher.customize.PhoneCustomizer
import com.liquidglass.launcher.lock.LockScreenCustomizer
import com.liquidglass.launcher.model.GlassThemeMode
import com.liquidglass.launcher.model.LauncherSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * The real model behind the real server process, on the computer running the tests. Skipped unless
 * TINI_SERVER (a llama-server built for this computer) and TINI_MODEL (the .gguf file) are set.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TiniRealModelTest {
    @Test fun chatsOpensAppsAndCustomizesThePhone() {
        val binary = File(System.getenv("TINI_SERVER").orEmpty())
        val model = File(System.getenv("TINI_MODEL").orEmpty())
        assumeTrue(binary.isFile && model.isFile)
        val server = TiniServer(
            ApplicationProvider.getApplicationContext(),
            binary = binary, libDir = binary.parentFile!!, logFile = File.createTempFile("tini", ".log"), threads = 4,
        )
        var settings = LauncherSettings(lockScreenEnabled = true)
        val lock = LockScreenCustomizer(read = { settings }, update = { settings = it(settings) })
        val painted = ArrayList<Pair<Int, Int>>()
        val phone = PhoneCustomizer(read = { settings }, update = { settings = it(settings) }, setWallpaper = { a, b -> painted += a to b; true })
        val apps = listOf("Kamera", "Saat", "WhatsApp", "Ayarlar", "Chrome", "YouTube", "Takvim", "Hesap Makinesi")
            .mapIndexed { i, n -> AiApp("com.example.app$i/.Main", n, null) }
        val launched = ArrayList<String>()
        val engine = AiEngine({ server.ensureRunning(model, it) }, server::done)
        fun ask(q: String): AiReply.Answer {
            val t = System.nanoTime()
            val r = engine.send(q, apps, {}, { id -> apps.first { it.id == id }.name.also { launched += it } }, { true }, lock, phone = phone)
            println("TINI> $q\n  [${(System.nanoTime() - t) / 1_000_000} ms] $r")
            return r as AiReply.Answer
        }
        try {
            val t = System.nanoTime()
            assertTrue(engine.warmUp())
            println("TINI> warm-up [${(System.nanoTime() - t) / 1_000_000} ms]")
            val hello = ask("Selam, sen kimsin?")
            assertTrue(hello.text.isNotBlank() && hello.opened.isEmpty())
            ask("Kamerayı aç")
            assertEquals(listOf("Kamera"), launched)
            ask("Youtube açar mısın")
            ask("Spotify'ı aç")
            assertTrue("Spotify" !in launched)
            engine.reset()
            val look = ask("Kilit ekranımı gün batımı renklerine boya")
            assertTrue(engine.promptCacheStale)
            val w = System.nanoTime()
            assertTrue(engine.warmUp())
            println("TINI> re-warm after lock [${(System.nanoTime() - w) / 1_000_000} ms]")
            assertTrue(look.changes.isNotEmpty())
            assertTrue(settings.showsEverything())
            engine.reset()
            val dark = ask("Ana ekranımı koyu cam yap")
            assertTrue(dark.changes.isNotEmpty())
            assertEquals(GlassThemeMode.DARK_GLASS, settings.themeMode)
            engine.reset()
            val paper = ask("Duvar kağıdımı mordan turuncuya geçen bir renk yap")
            assertTrue(paper.changes.isNotEmpty())
            // The two colours said, top to bottom, whatever shade the model picked.
            assertEquals(listOf(0x7B3FD1 to 0xFF8A1F), painted)
            println("TINI> painted " + painted.map { (a, b) -> "%06X→%06X".format(a, b) })
            engine.reset()
            ask("Simgeleri büyüt, animasyonları azalt")
            println("TINI> settings icon=${settings.iconScale} motion=${settings.motionLevel}")
            assertEquals(PhoneCustomizer.IconSize.LARGE.scale, settings.iconScale, 0.001f)
            assertEquals(com.liquidglass.launcher.model.MotionLevel.REDUCED, settings.motionLevel)
            ask("Bugün hava nasıl?")
            ask("Dolar kaç lira?")
            ask("Yarın 7'ye alarm kurar mısın?")
            ask("Saat kaç?")
            ask("Fransa'nın başkenti neresi?")
            ask("Teşekkürler!")
            ask("Bana kısa bir fıkra anlat")
            ask("Moralim bozuk bugün")
            // Loaded once: still running after every turn ended.
            assertTrue(server.running)
        } finally {
            server.stop()
        }
        assertTrue(!server.running)
    }

    /** Nothing the user did not mention was switched off. */
    private fun LauncherSettings.showsEverything() = copy(lockClockColor = LauncherSettings().lockClockColor, lockTint = null) ==
        LauncherSettings(lockScreenEnabled = true)
}
