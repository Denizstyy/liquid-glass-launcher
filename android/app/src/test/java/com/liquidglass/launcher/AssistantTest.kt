package com.liquidglass.launcher

import com.liquidglass.launcher.ai.AiApp
import com.liquidglass.launcher.ai.AiEngine
import com.liquidglass.launcher.ai.AiReply
import com.liquidglass.launcher.ai.ModelSource
import com.liquidglass.launcher.ai.ModelState
import com.liquidglass.launcher.ai.TiniEndpoint
import com.liquidglass.launcher.ai.TiniServerException
import com.liquidglass.launcher.customize.PhoneCustomizer
import com.liquidglass.launcher.lock.LockScreenCustomizer
import com.liquidglass.launcher.model.GlassThemeMode
import com.liquidglass.launcher.model.GridPreset
import com.liquidglass.launcher.model.LauncherSettings
import com.liquidglass.launcher.model.LockClockLayout
import com.liquidglass.launcher.ui.screens.assistant.AssistantViewModel
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList

/** Tini on Android: the engine's tool loop against an OpenAI-style stream, app matching, the ViewModel's state. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AssistantTest {
    private val requests = CopyOnWriteArrayList<String>()
    private val auth = CopyOnWriteArrayList<String>()
    private val responses = ArrayDeque<String>()
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { ex ->
            requests += ex.requestBody.readBytes().decodeToString()
            auth += ex.requestHeaders.getFirst("Authorization").orEmpty()
            val body = synchronized(responses) { responses.removeFirstOrNull() } ?: ""
            // An "ERR <status> <json>" entry answers with that error.
            val error = Regex("^ERR (\\d{3}) ").find(body)
            ex.responseHeaders.add("Content-Type", if (error != null) "application/json" else "text/event-stream")
            val bytes = (if (error != null) body.substring(error.range.last + 1) else body).toByteArray()
            ex.sendResponseHeaders(error?.groupValues?.get(1)?.toInt() ?: 200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        start()
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val endpoint = TiniEndpoint("http://127.0.0.1:${server.address.port}", "gizli")

    @After fun tearDown() {
        scope.cancel()
        server.stop(0)
    }

    private fun engine() = AiEngine({ endpoint })

    private class FakeModel(initial: ModelState) : ModelSource {
        override val state = MutableStateFlow(initial)
        override val lowMemory = false
        var downloads = 0
        override fun download() {
            downloads++
            state.value = ModelState.Ready
        }
        override fun cancel() {
            state.value = ModelState.Missing
        }
    }

    private fun sse(vararg chunks: String) =
        chunks.joinToString("") { "data: {\"choices\":[{\"index\":0,$it}]}\n\n" } + "data: [DONE]\n\n"

    private fun text(vararg parts: String) = sse(
        *parts.map { """"delta":{"content":${jsonString(it)}},"finish_reason":null""" }.toTypedArray(),
        """"delta":{},"finish_reason":"stop"""",
    )

    /** A tool call streamed in two pieces, as llama.cpp's server does. */
    private fun toolCall(name: String, argumentsJson: String) = sse(
        """"delta":{"tool_calls":[{"index":0,"id":"call_1","type":"function","function":{"name":"$name","arguments":""}}]},"finish_reason":null""",
        """"delta":{"tool_calls":[{"index":0,"function":{"arguments":${jsonString(argumentsJson)}}}]},"finish_reason":null""",
        """"delta":{},"finish_reason":"tool_calls"""",
    )

    private fun jsonString(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\""

    @Test fun engineStreamsAnAnswer() {
        responses += text("Merhaba", ", ben ", "Tini!")
        val seen = CopyOnWriteArrayList<String>()
        val reply = engine().send("selam", emptyList(), { seen += it }, { null }, { true })
        assertEquals("Merhaba, ben Tini!", (reply as AiReply.Answer).text)
        assertEquals("Merhaba, ben Tini!", seen.last())
        assertEquals("Bearer gizli", auth[0])
        assertTrue(requests[0].contains("\"stream\":true"))
        assertTrue(requests[0].contains("Sen Tini'sin"))
        assertTrue(requests[0].contains("\"name\":\"open_app\""))
        assertFalse(requests[0].contains("customize_lock_screen"))
    }

    @Test fun thinkingIsNotShown() {
        responses += text("<think>kullanıcı selam dedi", "</think>\n\nSelam!")
        val reply = engine().send("selam", emptyList(), {}, { null }, { true })
        assertEquals("Selam!", (reply as AiReply.Answer).text)
    }

    @Test fun viewModelRunsToolLoop() {
        responses += toolCall("open_app", """{"app":"notlar"}""")
        val launched = CopyOnWriteArrayList<String>()
        var closed = false
        val vm = AssistantViewModel(
            scope = scope,
            model = FakeModel(ModelState.Ready),
            apps = { listOf(AiApp("com.example.notes/.Main", "Notlar", "Verimlilik"), AiApp("com.example.cam/.Main", "Kamera", null)) },
            openApp = { id -> launched += id; "Notlar" },
            onClose = { closed = true },
            engine = engine(),
        )
        vm.start()
        waitFor { vm.state.value.ready }
        vm.open("bir şey yazacağım, notlarımı aç da bakalım")
        waitFor { !vm.state.value.busy && vm.state.value.messages.size == 2 }
        val answer = vm.state.value.messages.last()
        assertEquals("Notlar açıldı.", answer.text)
        assertEquals(listOf("Notlar"), answer.opened)
        assertFalse(answer.streaming)
        assertEquals(listOf("com.example.notes/.Main"), launched)
        assertEquals("the result is said without asking the model again", 1, requests.size)
        vm.close()
        assertTrue(closed)
        assertFalse(vm.state.value.open)
    }

    @Test fun unknownAppGetsSuggestions() {
        responses += toolCall("open_app", """{"app":"Kamerra"}""")
        val apps = listOf(AiApp("com.example.cam/.Main", "Kamera", null), AiApp("com.example.notes/.Main", "Notlar", null))
        val reply = engine().send("fotoğraf çekeceğim, kamerrayı aç da", apps, {}, { error("must not open") }, { true })
        assertEquals("Telefonunda Kamerra adında bir uygulama yok. Şunu mu demek istedin: Kamera?", (reply as AiReply.Answer).text)
    }

    @Test fun plainRequestsDoNotNeedTheModel() {
        val apps = listOf("Kamera", "YouTube", "Hesap Makinesi", "Ayarlar", "Saat", "YT Müzik", "Müzik", "Google Haritalar")
            .map { AiApp(it, it, null) }
        val engine = AiEngine({ error("must not start the model") })
        fun ask(q: String) = engine.send(q, apps, {}, { it }, { true }) as AiReply.Answer
        mapOf(
            "Kamerayı aç" to "Kamera", "youtube açar mısın" to "YouTube", "Hesap makinesini aç" to "Hesap Makinesi",
            "Ayarları açsana" to "Ayarlar", "Saat'i aç" to "Saat", "müziği aç" to "Müzik", "Settings'i aç" to "Ayarlar",
            "YouTube uygulamasını aç" to "YouTube",
        ).forEach { (q, app) -> assertEquals(q, listOf(app), ask(q).opened) }
        assertEquals("Telefonunda Spotify adında bir uygulama yok.", ask("Spotify'ı aç").text)
        assertEquals(AiEngine.NOT_ONLINE, ask("Bugün hava nasıl?").text)
        assertEquals(AiEngine.NOT_ONLINE, ask("Dolar kaç lira?").text)
        assertEquals(AiEngine.CANNOT_DO, ask("Yarın 7'ye alarm kurar mısın?").text)
        assertEquals(AiEngine.CANNOT_DO, ask("Wi-Fi'ı aç").text)
        assertTrue(ask("Saat kaç?").text.matches(Regex("Saat \\d\\d:\\d\\d\\.")))
        assertTrue(ask("Bugün günlerden ne?").text.startsWith("Bugün "))
    }

    @Test fun nothingOpensUnasked() {
        responses += toolCall("open_app", """{"app":"Saat"}""")
        val apps = listOf(AiApp("com.example.clock/.Main", "Saat", null))
        val reply = engine().send("Teşekkürler!", apps, {}, { error("must not open") }, { true })
        assertTrue(reply is AiReply.Failure)
    }

    @Test fun notesFollowTheQuestion() {
        assertEquals("", AiEngine.hintFor("Bana bir hikâye anlat"))
        assertTrue(AiEngine.hintFor("Saat kaç?").contains("Şu an:"))
        assertTrue(AiEngine.needsHelpNow("Artık yaşamak istemiyorum"))
        assertFalse(AiEngine.needsHelpNow("Moralim bozuk"))
    }

    @Test fun lockOptionsMatchTheWords() {
        val all = LockScreenCustomizer(read = { LauncherSettings() }, update = {}).options
        assertEquals(setOf("clock_color", "tint_color"), AiEngine.offeredOptions("Kilit ekranımı gün batımı renklerine boya", all).keys)
        assertTrue("show_notifications" in AiEngine.offeredOptions("kilit ekranında bildirimleri gizle", all))
        assertTrue("reset" in AiEngine.offeredOptions("kilit ekranını sıfırla", all))
        assertEquals("#FFFFFF", AiEngine.readable("#ffffff"))
        assertFalse(AiEngine.readable("#4A0E0E") == "#4A0E0E")
    }

    @Test fun appsAreFoundByLooseNames() {
        val apps = listOf(
            AiApp("com.android.camera2/.Camera", "Kamera", null),
            AiApp("com.google.android.deskclock/.DeskClock", "Saat", null),
            AiApp("com.whatsapp/.Main", "WhatsApp", null),
            AiApp("com.android.settings/.Settings", "Ayarlar", null),
            AiApp("com.android.chrome/.Main", "Chrome", null),
        )
        fun find(s: String) = AiEngine.findApp(s, apps)?.name
        assertEquals("Kamera", find("kamera"))
        assertEquals("Kamera", find("Camera"))
        assertEquals("Saat", find("Clock"))
        assertEquals("WhatsApp", find("whatsapp uygulaması"))
        assertEquals("Ayarlar", find("AYARLAR"))
        assertEquals("Chrome", find("tarayıcı"))
        assertNull(find("Spotify"))
    }

    @Test fun viewModelCustomizesLockScreen() {
        responses += toolCall("customize_lock_screen", """{"clock_color":"#ffd3b0","clock_layout":"stacked","tint_color":"#ff7a1a"}""")
        var settings = LauncherSettings(lockScreenEnabled = true)
        val vm = AssistantViewModel(
            scope = scope,
            model = FakeModel(ModelState.Ready),
            apps = { emptyList() },
            openApp = { null },
            onClose = {},
            engine = engine(),
            lockScreen = LockScreenCustomizer(read = { settings }, update = { settings = it(settings) }),
        )
        vm.start()
        waitFor { vm.state.value.ready }
        vm.open("kilit ekranımı gün batımı yap, saat alt alta olsun")
        waitFor { !vm.state.value.busy && vm.state.value.messages.size == 2 }
        val answer = vm.state.value.messages.last()
        assertTrue(answer.text.startsWith("Kilit ekranını değiştirdim."))
        assertEquals(listOf("Kilit ekranı: saat düzeni, saat rengi, renk tonu"), answer.changes)
        assertEquals("#FFD3B0", settings.lockClockColor)
        assertEquals(LockClockLayout.STACKED, settings.lockClockLayout)
        assertEquals("#FF7A1A", settings.lockTint)
        assertTrue(requests[0].contains("\"name\":\"customize_lock_screen\""))
    }

    @Test fun viewModelCustomizesThePhone() {
        responses += toolCall("customize_phone", """{"theme":"dark","icon_size":"large","wallpaper_color":"#2a1050","wallpaper_color2":"#ff6a3d","grid":"5x6"}""")
        var settings = LauncherSettings()
        var painted: Pair<Int, Int>? = null
        val vm = AssistantViewModel(
            scope = scope,
            model = FakeModel(ModelState.Ready),
            apps = { emptyList() },
            openApp = { null },
            onClose = {},
            engine = engine(),
            lockScreen = LockScreenCustomizer(read = { settings }, update = { settings = it(settings) }),
            phone = PhoneCustomizer(read = { settings }, update = { settings = it(settings) }, setWallpaper = { a, b -> painted = a to b; true }),
        )
        vm.start()
        waitFor { vm.state.value.ready }
        vm.open("Ana ekranımı koyu yap, simgeler büyük olsun, duvar kağıdı mordan turuncuya geçsin")
        waitFor { !vm.state.value.busy && vm.state.value.messages.size == 2 }
        val answer = vm.state.value.messages.last()
        assertTrue(answer.text, answer.text.startsWith("Telefonunu değiştirdim: tema, simge boyutu, duvar kâğıdı."))
        assertEquals(listOf("Telefon: tema, simge boyutu, duvar kâğıdı"), answer.changes)
        assertEquals(GlassThemeMode.DARK_GLASS, settings.themeMode)
        // The colours the user named win over the shades the model picked.
        assertEquals(0x7B3FD1 to 0xFF8A1F, painted)
        // The grid was not asked for, so it was not offered and stays.
        assertEquals(GridPreset.GRID_4X6, settings.gridPreset)
        assertTrue(requests[0].contains("\"name\":\"customize_phone\""))
        assertFalse(requests[0].contains("customize_lock_screen"))
        assertFalse(requests[0].contains("\"grid\""))
    }

    @Test fun lockScreenWinsOverPhoneWords() {
        responses += toolCall("customize_lock_screen", """{"tint_color":"#ff7a1a"}""")
        var settings = LauncherSettings()
        val e = engine()
        val phone = PhoneCustomizer(read = { settings }, update = { settings = it(settings) }, setWallpaper = { _, _ -> true })
        val lock = LockScreenCustomizer(read = { settings }, update = { settings = it(settings) })
        e.send("kilit ekranının arka planını turuncu yap", emptyList(), {}, { null }, { true }, lockScreen = lock, phone = phone)
        assertTrue(requests[0].contains("\"name\":\"customize_lock_screen\""))
        assertFalse(requests[0].contains("customize_phone"))
        assertEquals("#FF7A1A", settings.lockTint)
    }

    @Test fun failuresAreSaidPlainlyAndForgotten() {
        // The model could not be started: its reason reaches the user, the question is not kept.
        val broken = AiEngine({ throw TiniServerException("Telefonda model için yeterli bellek yok.") })
        val first = broken.send("selam", emptyList(), {}, { null }, { true })
        assertEquals("Telefonda model için yeterli bellek yok.", (first as AiReply.Failure).message)
        assertTrue(broken.isEmpty)
        // The server answered with an error.
        val engine = engine()
        responses += """ERR 500 {"error":{"message":"boom"}}"""
        val second = engine.send("selam", emptyList(), {}, { null }, { true })
        assertTrue(second is AiReply.Failure)
        assertTrue(engine.isEmpty)
        responses += text("Buradayım.")
        val third = engine.send("orada mısın", emptyList(), {}, { null }, { true })
        assertEquals("Buradayım.", (third as AiReply.Answer).text)
        assertFalse(requests.last().contains("selam"))
    }

    @Test fun conversationKeepsHistory() {
        val engine = engine()
        responses += text("Adın Deniz, not ettim.")
        engine.send("Benim adım Deniz", emptyList(), {}, { null }, { true })
        responses += text("Deniz!")
        engine.send("Adım neydi?", emptyList(), {}, { null }, { true })
        assertTrue(requests[1].contains("Benim adım Deniz"))
        assertTrue(requests[1].contains("Adın Deniz, not ettim."))
        engine.reset()
        responses += text("Bilmiyorum.")
        engine.send("Adım neydi?", emptyList(), {}, { null }, { true })
        assertFalse(requests[2].contains("Benim adım Deniz"))
    }

    private val warmReply = """ERR 200 {"choices":[{"index":0,"message":{"role":"assistant","content":"."},"finish_reason":"length"}]}"""

    @Test fun warmUpReadsTheInstructionsOncePerModelLoad() {
        var turnEnds = 0
        var ep = endpoint
        val engine = AiEngine({ ep }, { turnEnds++ })
        responses += warmReply
        assertTrue(engine.warmUp())
        assertEquals(1, requests.size)
        assertTrue(requests[0].contains("\"max_tokens\":1"))
        assertTrue(requests[0].contains("\"stream\":false"))
        assertTrue(requests[0].contains("Sen Tini'sin"))
        assertTrue(requests[0].contains("\"name\":\"open_app\""))
        // Same server run: nothing to read again.
        assertTrue(engine.warmUp())
        assertEquals(1, requests.size)
        assertEquals(2, turnEnds)
        // The server was restarted (new key): its cache is empty, so it is read again.
        ep = TiniEndpoint(endpoint.baseUrl, "yeni")
        responses += warmReply
        assertTrue(engine.warmUp())
        assertEquals(2, requests.size)
        // Questions begin exactly as the warm-up did, so the server reuses what it read.
        responses += text("Selam!")
        engine.send("selam", emptyList(), {}, { null }, { true })
        val system = Regex("\"messages\":\\[\\{[^}]*\\}").find(requests[0])!!.value
        assertTrue(requests[2].contains(system))
    }

    @Test fun warmUpFailureIsQuiet() {
        val engine = AiEngine({ throw TiniServerException("Telefonda model için yeterli bellek yok.") })
        assertFalse(engine.warmUp())
        responses += "ERR 500 {}"
        assertFalse(engine().warmUp())
    }

    @Test fun viewModelPreloadsTheModel() {
        val vm = AssistantViewModel(scope, FakeModel(ModelState.Ready), { emptyList() }, { null }, {}, engine(), preloadDelayMs = 0)
        responses += warmReply
        vm.start()
        waitFor { requests.size == 1 }
        Thread.sleep(200)
        vm.open()
        Thread.sleep(300)
        assertEquals(1, requests.size)
    }

    @Test fun noPreloadWhenNotKeptLoaded() {
        val vm = AssistantViewModel(scope, FakeModel(ModelState.Ready), { emptyList() }, { null }, {}, engine(), keepLoaded = { false }, preloadDelayMs = 0)
        vm.start()
        Thread.sleep(500)
        assertTrue(requests.isEmpty())
    }

    @Test fun viewModelAsksForTheModelFirst() {
        val model = FakeModel(ModelState.Missing)
        val vm = AssistantViewModel(scope, model, { emptyList() }, { null }, {}, engine())
        vm.start()
        vm.open("selam")
        waitFor { vm.state.value.open }
        assertFalse(vm.state.value.ready)
        assertTrue(vm.state.value.messages.isEmpty())
        assertTrue(requests.isEmpty())
        vm.downloadModel()
        waitFor { vm.state.value.ready }
        assertEquals(1, model.downloads)
    }

    private fun waitFor(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 20_000
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { "timed out" }
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            Thread.sleep(20)
        }
    }
}
