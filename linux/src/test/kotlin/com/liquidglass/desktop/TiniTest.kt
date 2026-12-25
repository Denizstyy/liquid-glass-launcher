package com.liquidglass.desktop

import com.liquidglass.desktop.ai.DesktopTini
import com.liquidglass.desktop.model.LauncherSettings
import com.liquidglass.desktop.model.MotionLevel
import com.liquidglass.desktop.model.ThemeMode
import com.liquidglass.desktop.state.DesktopCustomizer
import com.liquidglass.desktop.state.LockerCustomizer
import com.liquidglass.desktop.state.WallpaperPainter
import com.liquidglass.tini.AiApp
import com.liquidglass.tini.AiEngine
import com.liquidglass.tini.AiReply
import com.liquidglass.tini.DeviceCommand
import com.liquidglass.tini.Words
import com.liquidglass.tini.TiniDevice.Look
import com.liquidglass.tini.TiniEndpoint
import com.liquidglass.tini.TiniServerException
import com.sun.net.httpserver.HttpServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.InetSocketAddress
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import javax.imageio.ImageIO

/** Tini on the desktop: the shared engine with the desktop's words, looks and answers. */
class TiniTest {
    private val requests = CopyOnWriteArrayList<String>()
    private val responses = ArrayDeque<String>()
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { ex ->
            requests += ex.requestBody.readBytes().decodeToString()
            val bytes = (synchronized(responses) { responses.removeFirstOrNull() } ?: "").toByteArray()
            ex.responseHeaders.add("Content-Type", "text/event-stream")
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        start()
    }
    private val engine = AiEngine(DesktopTini, { TiniEndpoint("http://127.0.0.1:${server.address.port}", "gizli") })
    private val apps = listOf(AiApp("firefox.desktop", "Firefox", "Web tarayıcısı"), AiApp("org.gnome.Nautilus.desktop", "Dosyalar", null))

    private var settings = LauncherSettings()
    private var painted: Pair<Int, Int>? = null
    private val desktop = DesktopCustomizer(
        read = { settings }, update = { settings = it(settings) }, paintWallpaper = { a, b -> painted = a to b; "/tmp/tini-wallpaper-1.png" },
    )
    private var lockerName: String? = "swaylock"
    private val lock = LockerCustomizer(read = { settings }, update = { settings = it(settings) }, locker = { lockerName })

    @After fun tearDown() = server.stop(0)

    private fun quote(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

    private fun sse(vararg chunks: String) = chunks.joinToString("") { "data: {\"choices\":[{\"index\":0,$it}]}\n\n" } + "data: [DONE]\n\n"

    private fun text(s: String) = sse(""""delta":{"content":${quote(s)}},"finish_reason":null""", """"delta":{},"finish_reason":"stop"""")

    private fun toolCall(name: String, args: String) = sse(
        """"delta":{"tool_calls":[{"index":0,"id":"c1","type":"function","function":{"name":"$name","arguments":${quote(args)}}}]},"finish_reason":null""",
        """"delta":{},"finish_reason":"tool_calls"""",
    )

    private fun ask(q: String, openApp: (String) -> String? = { null }): AiReply.Answer =
        engine.send(q, apps, {}, openApp, { true }, lockScreen = lock, look = desktop) as AiReply.Answer

    /** The README's and the site's looks need no model. */
    @Test fun documentedLooksAreSaidPlainly() {
        for (
            said in listOf(
                "Koyu cam yap", "duvar kağıdımı mordan turuncuya geçir", "duvar kağıdımı deniz gibi yap", "simgeleri büyüt, animasyonları azalt",
                "duvar kağıdımı gün batımı gibi yap",
            )
        ) assertTrue(said, DesktopTini.aboutLook(Words.fold(said)) && DesktopTini.saidPlainly(Look.LOOK, said))
    }

    @Test fun chatsAsTheComputersTini() {
        responses += text("Selam! Ben Tini.")
        assertEquals("Selam! Ben Tini.", ask("selam, sen kimsin?").text)
        assertTrue(requests.single().contains("Linux bilgisayarında yaşayan"))
        assertFalse(requests.single().contains("customize_desktop"))
    }

    @Test fun opensAppsWithoutTheModel() {
        val opened = ask("Firefox'u aç") { id -> apps.first { it.id == id }.name }
        assertEquals("Firefox açıldı.", opened.text)
        assertEquals("Bilgisayarında Spotify adında bir uygulama yok.", ask("Spotify'ı aç").text)
        assertTrue(requests.isEmpty())
    }

    @Test fun plainDesktopWishesNeedNoModel() {
        val r = ask("Masaüstümü koyu yap, simgeleri büyüt, 7 sütun olsun")
        assertEquals(ThemeMode.DARK, settings.theme)
        assertEquals(DesktopCustomizer.IconSize.LARGE.px, settings.iconSize)
        assertEquals(7, settings.columns)
        assertTrue(r.text, r.text.startsWith("Masaüstünü değiştirdim"))
        ask("widget'ları gizle, animasyonları azalt")
        assertFalse(settings.showWidgets)
        assertEquals(MotionLevel.REDUCED, settings.motion)
        assertTrue(requests.isEmpty())
    }

    @Test fun lockWishesNeedNoModel() {
        ask("kilit ekranımı mor yap")
        assertEquals("#7B3FD1", settings.lockColor)
        assertEquals(LauncherSettings.DEFAULT_LOCK_ACCENT, settings.lockAccent)
        ask("kilit ekranındaki halkayı yeşil yap")
        assertTrue(settings.lockAccent != LauncherSettings.DEFAULT_LOCK_ACCENT)
        assertEquals("#7B3FD1", settings.lockColor)
        assertTrue(requests.isEmpty())
    }

    @Test fun aLockerThatCannotShowTheLookIsNamed() {
        lockerName = "light-locker"
        assertTrue(ask("kilit ekranımı mavi yap").text.contains("swaylock"))
    }

    @Test fun vagueWishesGoThroughTheTool() {
        responses += toolCall("customize_desktop", """{"wallpaper_color":"#2a1050","wallpaper_color2":"#ff6a3d","glass":0.9}""")
        val r = ask("duvar kâğıdımı çocukluğumun yazlarına benzet")
        assertEquals(0x2A1050 to 0xFF6A3D, painted)
        assertEquals("/tmp/tini-wallpaper-1.png", settings.wallpaperPath)
        // Not asked for, so not changed.
        assertEquals(LauncherSettings().glassIntensity, settings.glassIntensity, 0.001f)
        assertEquals(listOf("Masaüstü: duvar kâğıdı"), r.changes)
        assertTrue(requests.single().contains("\"name\":\"customize_desktop\""))
    }

    @Test fun changesAreUndone() {
        settings = settings.copy(wallpaperPath = "/home/x/tatil.jpg", columns = 9, favorites = listOf("a"))
        val before = settings
        val first = ask("duvar kağıdımı mavi yap")
        ask("masaüstümü koyu yap, simgeleri küçült")
        settings = settings.copy(favorites = listOf("a", "b"))
        assertEquals("Geri al", first.offer!!.label)
        assertEquals("Geri aldım, eskisi gibi.", engine.runCommand(first.offer!!.command)!!.text)
        // Only the look went back, and the button works once.
        assertEquals(before.copy(favorites = listOf("a", "b")), settings)
        assertEquals("Bunu zaten geri aldım.", engine.runCommand(first.offer!!.command)!!.text)
        assertEquals("Geri alabileceğim bir değişiklik yok.", ask("geri al").text)
        ask("kilit ekranımı kırmızı yap")
        assertEquals("Geri aldım, eskisi gibi.", ask("Hayır, geri al").text)
        assertEquals(before.lockColor, settings.lockColor)
    }

    @Test fun resetRemovesOnlyAPaintedWallpaper() {
        val own = LauncherSettings(wallpaperPath = "/home/x/tatil.jpg", columns = 9)
        val painted = LauncherSettings(wallpaperPath = "/home/x/.config/l/wallpapers/tini-wallpaper-12.png")
        assertEquals(LauncherSettings(wallpaperPath = "/home/x/tatil.jpg"), DesktopCustomizer.applyChanges(own, mapOf("reset" to true)).settings)
        assertNull(DesktopCustomizer.applyChanges(painted, mapOf("reset" to true)).settings.wallpaperPath)
    }

    @Test fun desktopWordsAreUnderstood() {
        fun look(s: String) = DesktopTini.choices(Look.LOOK, s)
        assertEquals(mapOf("columns" to 6, "rows" to 4), look("ızgarayı altı sütun ve 4 satır yap"))
        assertEquals(mapOf("theme" to "light"), look("açık tema olsun"))
        assertEquals(mapOf("show_suggestions" to false), look("sık kullanılanları gizle"))
        assertEquals(mapOf("reset" to true), look("masaüstünü sıfırla"))
        assertEquals(mapOf("show_indicator" to false), DesktopTini.choices(Look.LOCK, "kilit ekranındaki halkayı gizle"))
        for (s in listOf("masaüstünü sıfırla", "temayı koyu yap", "simgeleri büyüt", "duvar kağıdım mavi olsun", "ızgarayı 6 sütun yap", "widget'ları göster")) {
            assertTrue(s, DesktopTini.aboutLook(com.liquidglass.tini.Words.fold(s)))
            assertTrue(s, DesktopTini.saidPlainly(Look.LOOK, s))
        }
        assertEquals(mapOf("wallpaper_color" to "#3FB8E0", "wallpaper_color2" to "#0B3C6F"), look("duvar kağıdımı deniz gibi yap"))
        assertTrue(DesktopTini.saidPlainly(Look.LOOK, "duvar kağıdımı deniz gibi yap"))
        assertFalse(DesktopTini.saidPlainly(Look.LOOK, "duvar kağıdımı annemin sevdiği gibi yap"))
        for (s in listOf("camdan bir şehir hikâyesi anlat", "bana bir şiir yaz", "kaç satır kod yazdın")) assertFalse(s, DesktopTini.aboutLook(com.liquidglass.tini.Words.fold(s)))
    }

    @Test fun noModelIsSaidPlainly() {
        val asleep = AiEngine(DesktopTini, { throw TiniServerException("Tini'nin modeli henüz indirilmedi.") })
        val r = asleep.send("bana bir şiir yaz", apps, {}, { null }, { true })
        assertEquals("Tini'nin modeli henüz indirilmedi.", (r as AiReply.Failure).message)
        assertNull(asleep.runCommand(DeviceCommand.Battery))
    }

    @Test fun desktopValuesAreCheckedAndClamped() {
        val r = DesktopCustomizer.applyChanges(
            LauncherSettings(),
            mapOf("columns" to 30, "rows" to 3, "theme" to "pembe", "glass" to -2.0, "motion" to "REDUCED", "wallpaper_color" to "mor"),
        )
        assertEquals(10, r.settings.columns)
        assertEquals(3, r.settings.rows)
        assertEquals(0f, r.settings.glassIntensity, 0.0001f)
        assertEquals(MotionLevel.REDUCED, r.settings.motion)
        assertEquals(listOf("tema", "duvar kâğıdı rengi"), r.rejected)
        assertNull(r.wallpaper)
        val reset = DesktopCustomizer.applyChanges(r.settings.copy(favorites = listOf("a")), mapOf("reset" to true)).settings
        assertEquals(LauncherSettings().columns, reset.columns)
        assertEquals(listOf("a"), reset.favorites)
    }

    @Test fun badLockColourChangesNothing() {
        val r = lock.apply(mapOf("accent_color" to "mor"))
        assertFalse(r.ok)
        assertEquals(LauncherSettings(), settings)
    }

    @Test fun wallpaperPainterKeepsTheOneBefore() {
        val dir = Files.createTempDirectory("wp").toFile()
        val painter = WallpaperPainter(dir, 40, 30)
        val files = listOf(0x000000 to 0xFFFFFF, 0x00FF00 to 0x00FF00, 0xFF0000 to 0x0000FF).map { (a, b) -> File(painter.paint(a, b)!!).also { Thread.sleep(3) } }
        assertEquals(listOf(false, true, true), files.map { it.exists() })
        val img = ImageIO.read(files.last())
        assertEquals(40, img.width)
        assertTrue((img.getRGB(20, 0) and 0xFF0000) shr 16 > 200)
        assertTrue((img.getRGB(20, 29) and 0xFF) > 200)
        assertTrue(WallpaperPainter.isPainted(files.last().path))
        dir.deleteRecursively()
    }
}
