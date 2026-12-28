package com.liquidglass.launcher

import com.liquidglass.launcher.ai.PhoneTini
import com.liquidglass.launcher.customize.PhoneCustomizer
import com.liquidglass.launcher.lock.LockScreenCustomizer
import com.liquidglass.launcher.model.GlassThemeMode
import com.liquidglass.launcher.model.GridPreset
import com.liquidglass.launcher.model.LauncherSettings
import com.liquidglass.launcher.model.LockClockLayout
import com.liquidglass.launcher.model.LockClockSize
import com.liquidglass.tini.AiApp
import com.liquidglass.tini.AiEngine
import com.liquidglass.tini.AiReply
import com.liquidglass.tini.AssistantViewModel
import com.liquidglass.tini.ControlResult
import com.liquidglass.tini.DeviceCommand
import com.liquidglass.tini.DeviceControls
import com.liquidglass.tini.ModelSource
import com.liquidglass.tini.ModelState
import com.liquidglass.tini.TiniDevice
import com.liquidglass.tini.TiniEndpoint
import com.liquidglass.tini.TiniServerException
import com.liquidglass.tini.Words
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

    private fun engine() = AiEngine(PhoneTini, { endpoint })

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
        val engine = AiEngine(PhoneTini, { error("must not start the model") })
        fun ask(q: String) = engine.send(q, apps, {}, { it }, { true }) as AiReply.Answer
        mapOf(
            "Kamerayı aç" to "Kamera", "youtube açar mısın" to "YouTube", "Hesap makinesini aç" to "Hesap Makinesi",
            "Ayarları açsana" to "Ayarlar", "Saat'i aç" to "Saat", "müziği aç" to "Müzik", "Settings'i aç" to "Ayarlar",
            "YouTube uygulamasını aç" to "YouTube",
        ).forEach { (q, app) -> assertEquals(q, listOf(app), ask(q).opened) }
        assertEquals("Telefonunda Spotify adında bir uygulama yok.", ask("Spotify'ı aç").text)
        assertEquals(PhoneTini.notOnline, ask("Bugün hava nasıl?").text)
        assertEquals(PhoneTini.notOnline, ask("Dolar kaç lira?").text)
        // Without device controls it says so, instead of pretending.
        assertEquals(PhoneTini.cannotDo, ask("Yarın 7'ye alarm kurar mısın?").text)
        assertEquals(PhoneTini.cannotDo, ask("Wi-Fi'ı aç").text)
        assertTrue(ask("Saat kaç?").text.matches(Regex("Saat \\d\\d:\\d\\d\\.")))
        assertTrue(ask("Bugün günlerden ne?").text.startsWith("Bugün "))
    }

    @Test fun deviceCommandsRunWithoutTheModel() {
        val done = CopyOnWriteArrayList<DeviceCommand>()
        val controls = DeviceControls { c -> if (c is DeviceCommand.PowerOff) null else ControlResult("Tamam.").also { done += c } }
        val engine = AiEngine(PhoneTini, { error("must not start the model") }, controls = controls)
        val apps = listOf(AiApp("yt", "YouTube", null), AiApp("fener", "Fener", null))
        fun ask(q: String) = engine.send(q, apps, {}, { it }, { true }) as AiReply.Answer
        assertEquals("Tamam.", ask("Yarın 7'ye alarm kurar mısın?").text)
        assertEquals("Tamam.", ask("youtube'da kedi videosu aç").text)
        // Until four in the morning, "tomorrow at seven" is the morning about to come.
        val days = if (java.time.LocalTime.now().hour < 4) 0 else 1
        assertEquals(listOf(DeviceCommand.Alarm(7, 0, inDays = days), DeviceCommand.Search(DeviceCommand.Site.YOUTUBE, "kedi videosu")), done)
        // Only the owner can turn a phone off.
        assertEquals(PhoneTini.cannotDo, ask("telefonu kapat").text)
        assertEquals("12 × 7 = 84", ask("12*7 kaç eder?").text)
        // What needs the internet is offered as a search.
        val weather = ask("Bugün hava nasıl?")
        assertEquals(PhoneTini.notOnline, weather.text)
        assertEquals(DeviceCommand.Search(DeviceCommand.Site.WEB, "Bugün hava nasıl"), weather.offer?.command)
        assertEquals(listOf("yt"), ask("YouTube'u aç").opened)
    }

    @Test fun plainLooksAreAppliedWithoutTheModel() {
        var settings = LauncherSettings()
        var painted: Pair<Int, Int>? = null
        val engine = AiEngine(PhoneTini, { error("must not start the model") })
        val phone = PhoneCustomizer(read = { settings }, update = { settings = it(settings) }, setWallpaper = { a, b -> painted = a to b; true })
        val lock = LockScreenCustomizer(read = { settings }, update = { settings = it(settings) })
        fun ask(q: String) = engine.send(q, emptyList(), {}, { null }, { true }, lockScreen = lock, look = phone) as AiReply.Answer
        ask("Ana ekranımı koyu yap")
        assertEquals(GlassThemeMode.DARK_GLASS, settings.themeMode)
        ask("Duvar kağıdımı mordan turuncuya geçir")
        assertEquals(0x7B3FD1 to 0xFF8A1F, painted)
        ask("Kilit ekranını turuncu yap, saat beyaz olsun")
        assertEquals("#FF8A1F", settings.lockTint)
        assertEquals("#F4F4F7", settings.lockClockColor)
        // Every part of the sentence counts.
        ask("Kilit ekranında saati büyüt, tarihi gizle")
        assertEquals(LockClockSize.LARGE, settings.lockClockSize)
        assertFalse(settings.lockShowDate)
    }

    @Test fun offersRunWhenTapped() {
        val done = CopyOnWriteArrayList<DeviceCommand>()
        val controls = DeviceControls { c -> ControlResult("Aramayı açtım.").also { done += c } }
        val vm = AssistantViewModel(
            scope, FakeModel(ModelState.Ready), { emptyList() }, { null }, {},
            AiEngine(PhoneTini, { error("must not start the model") }, controls = controls), keepLoaded = { false },
        )
        vm.start()
        waitFor { vm.state.value.ready }
        vm.open("Dolar kaç lira?")
        waitFor { !vm.state.value.busy && vm.state.value.messages.size == 2 }
        val m = vm.state.value.messages.last()
        assertEquals("Web'de ara", m.offer?.label)
        vm.accept(m.id)
        waitFor { vm.state.value.messages.size == 3 }
        vm.accept(m.id)
        assertEquals("Aramayı açtım.", vm.state.value.messages.last().text)
        assertNull(vm.state.value.messages[1].offer)
        Thread.sleep(100)
        assertEquals(1, done.size)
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
        assertEquals(setOf("clock_color", "tint_color"), PhoneTini.offered(TiniDevice.Look.LOCK, "Kilit ekranımı gün batımı renklerine boya", all).keys)
        assertTrue("show_notifications" in PhoneTini.offered(TiniDevice.Look.LOCK, "kilit ekranında bildirimleri gizle", all))
        assertTrue("reset" in PhoneTini.offered(TiniDevice.Look.LOCK, "kilit ekranını sıfırla", all))
        assertEquals("#FFFFFF", Words.readable("#ffffff"))
        assertFalse(Words.readable("#4A0E0E") == "#4A0E0E")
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
        vm.open("kilit ekranımı şeftali tonlarına boya, saat alt alta olsun")
        waitFor { !vm.state.value.busy && vm.state.value.messages.size == 2 }
        val answer = vm.state.value.messages.last()
        assertTrue(answer.text, answer.text.startsWith("Kilit ekranını değiştirdim: saat düzeni"))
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
            look = PhoneCustomizer(read = { settings }, update = { settings = it(settings) }, setWallpaper = { a, b -> painted = a to b; true }),
        )
        vm.start()
        waitFor { vm.state.value.ready }
        vm.open("Ana ekranımı koyu yap, simgeler büyük olsun, duvar kağıdı mordan turuncuya geçsin ki gözüm dinlensin")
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
        e.send("kilit ekranımın arka planı şeftali gibi olsun", emptyList(), {}, { null }, { true }, lockScreen = lock, look = phone)
        assertTrue(requests[0].contains("\"name\":\"customize_lock_screen\""))
        assertFalse(requests[0].contains("customize_phone"))
        assertEquals("#FF7A1A", settings.lockTint)
    }

    @Test fun failuresAreSaidPlainlyAndForgotten() {
        // The model could not be started: its reason reaches the user, the question is not kept.
        val broken = AiEngine(PhoneTini, { throw TiniServerException("Telefonda model için yeterli bellek yok.") })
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
        val engine = AiEngine(PhoneTini, { ep }, { turnEnds++ })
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
        val engine = AiEngine(PhoneTini, { throw TiniServerException("Telefonda model için yeterli bellek yok.") })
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

    @Test fun withoutTheModelOnlyConversationWaits() {
        val model = FakeModel(ModelState.Missing)
        val ran = CopyOnWriteArrayList<DeviceCommand>()
        val engine = AiEngine(PhoneTini, { endpoint }, controls = DeviceControls { c -> ran += c; ControlResult("Tamam.") })
        var settings = LauncherSettings()
        val vm = AssistantViewModel(
            scope, model, { emptyList() }, { null }, {}, engine,
            look = PhoneCustomizer(read = { settings }, update = { settings = it(settings) }, setWallpaper = { _, _ -> true }),
        )
        vm.start()
        vm.open()
        assertFalse(vm.state.value.chatting)
        fun ask(q: String): com.liquidglass.tini.ChatMessage {
            val n = vm.state.value.messages.size
            vm.ask(q)
            waitFor { !vm.state.value.busy && vm.state.value.messages.size == n + 2 }
            return vm.state.value.messages.last()
        }
        assertEquals("12 × 7 = 84", ask("12 çarpı 7 kaç eder").text)
        assertTrue(vm.state.value.chatting)
        assertEquals("Tamam.", ask("sesi kapat").text)
        // Not every word is understood, but the theme is.
        ask("ana ekranımı şöyle güzelce koyu cam yapsana")
        assertEquals(GlassThemeMode.DARK_GLASS, settings.themeMode)
        val answer = ask("bana bir şiir yaz")
        assertTrue(answer.text, answer.text.startsWith("Bunu konuşmak için dil modelim gerekiyor."))
        assertTrue(requests.isEmpty())
        vm.accept(answer.id)
        waitFor { vm.state.value.ready }
        assertEquals(1, model.downloads)
        assertNull(vm.state.value.messages.last().offer)
    }

    @Test fun looksAreUndoneByTapOrWord() {
        val before = LauncherSettings(gridPreset = GridPreset.GRID_5X6)
        var settings = before
        val phone = PhoneCustomizer(read = { settings }, update = { settings = it(settings) }, setWallpaper = { _, _ -> true })
        val lock = LockScreenCustomizer(read = { settings }, update = { settings = it(settings) })
        val engine = engine()
        fun ask(q: String) = engine.send(q, emptyList(), {}, { null }, { true }, lockScreen = lock, look = phone) as AiReply.Answer
        val dark = ask("ana ekranımı koyu cam yap, simgeleri büyüt")
        assertTrue(settings != before)
        assertEquals("Geri aldım, eskisi gibi.", engine.runCommand(dark.offer!!.command)!!.text)
        assertEquals(before, settings)
        ask("duvar kağıdımı mavi yap")
        // The old wallpaper cannot be read back on Android; that is said, not hidden.
        assertTrue(ask("geri al").text.contains("galeriden"))
        val lockAnswer = ask("kilit ekranındaki tarihi gizle")
        assertTrue(lockAnswer.text, lockAnswer.text.contains("kilit ekranı kapalı"))
        ask("geri al")
        assertEquals(before, settings)
        assertTrue(requests.isEmpty())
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
