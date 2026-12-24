package com.liquidglass.desktop

import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.core.JsonValue
import com.liquidglass.desktop.ai.AiApp
import com.liquidglass.desktop.ai.AiEngine
import com.liquidglass.desktop.ai.AiKeySource
import com.liquidglass.desktop.ai.AiKeyStore
import com.liquidglass.desktop.ai.AiReply
import com.liquidglass.desktop.ai.AiTuning
import com.liquidglass.desktop.model.LauncherSettings
import com.liquidglass.desktop.state.LockerCustomizer
import com.sun.net.httpserver.HttpServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermission
import java.util.concurrent.CopyOnWriteArrayList

/** Runs the assistant engine against a local fake of the Messages API that speaks SSE. */
class AiTest {
    private val requests = CopyOnWriteArrayList<String>()
    /** "METHOD /path" of every request, in order. */
    private val calls = CopyOnWriteArrayList<String>()
    private val responses = ArrayDeque<Pair<Int, String>>()
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { ex ->
            requests += ex.requestBody.readBytes().decodeToString()
            calls += "${ex.requestMethod} ${ex.requestURI.path}"
            val (code, body) = synchronized(responses) { responses.removeFirstOrNull() } ?: (500 to "{}")
            val sse = body.startsWith("event:")
            ex.responseHeaders.add("Content-Type", if (sse) "text/event-stream" else "application/json")
            val bytes = body.toByteArray()
            ex.sendResponseHeaders(code, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        start()
    }

    private fun client(key: String?) = AnthropicOkHttpClient.builder()
        .apiKey(key ?: "sk-none")
        .baseUrl("http://127.0.0.1:${server.address.port}")
        .maxRetries(0)
        .build()

    private val engine = AiEngine("test", ::client)

    private var now = 1_000_000L
    private val saved = CopyOnWriteArrayList<String>()

    private fun rememberingEngine(initial: String? = null) =
        AiEngine("test", ::client, loadTuning = { initial }, saveTuning = { saved += it }, clock = { now })

    private fun modelInfo(id: String) =
        """{"type":"model","id":"$id","display_name":"$id","created_at":"2026-01-01T00:00:00Z"}"""

    private val apps = listOf(
        AiApp("gimp", "GIMP", "Görüntü düzenleyici"),
        AiApp("editor", "Metin Düzenleyici", null),
    )

    @After fun stop() {
        engine.close()
        server.stop(0)
    }

    private fun sse(vararg events: String) = events.joinToString("") { e ->
        val type = Regex("\"type\":\"([a-z_]+)\"").find(e)!!.groupValues[1]
        "event: $type\ndata: $e\n\n"
    }

    private fun start(id: String) =
        """{"type":"message_start","message":{"id":"$id","type":"message","role":"assistant","model":"claude-opus-5-5","content":[],"stop_reason":null,"stop_sequence":null,"usage":{"input_tokens":12,"output_tokens":1}}}"""

    private fun end(reason: String) = arrayOf(
        """{"type":"message_delta","delta":{"stop_reason":"$reason","stop_sequence":null},"usage":{"output_tokens":9}}""",
        """{"type":"message_stop"}""",
    )

    private fun textMessage(id: String, reason: String, vararg chunks: String) = sse(
        start(id),
        """{"type":"content_block_start","index":0,"content_block":{"type":"text","text":""}}""",
        *chunks.map { """{"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"$it"}}""" }.toTypedArray(),
        """{"type":"content_block_stop","index":0}""",
        *end(reason),
    )

    private fun toolMessage(id: String, appId: String) = sse(
        start(id),
        """{"type":"content_block_start","index":0,"content_block":{"type":"text","text":""}}""",
        """{"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"Açıyorum."}}""",
        """{"type":"content_block_stop","index":0}""",
        """{"type":"content_block_start","index":1,"content_block":{"type":"tool_use","id":"toolu_1","name":"open_app","input":{}}}""",
        """{"type":"content_block_delta","index":1,"delta":{"type":"input_json_delta","partial_json":"{\"app_id\": "}}""",
        """{"type":"content_block_delta","index":1,"delta":{"type":"input_json_delta","partial_json":"\"$appId\"}"}}""",
        """{"type":"content_block_stop","index":1}""",
        *end("tool_use"),
    )

    private fun send(text: String, launched: MutableList<String> = mutableListOf(), seen: MutableList<String> = mutableListOf()) =
        engine.send("sk-test-key", text, apps, { seen += it }, { id -> launched += id; apps.first { it.id == id }.name }, { true })

    @Test fun streamsPlainAnswer() {
        responses += 200 to textMessage("msg_1", "end_turn", "Merhaba", ", nasıl yardımcı olabilirim?")
        val seen = mutableListOf<String>()
        val reply = send("selam", seen = seen)
        assertEquals(AiReply.Answer("Merhaba, nasıl yardımcı olabilirim?", emptyList(), truncated = false), reply)
        assertEquals("Merhaba", seen.first())
        val body = requests.single()
        assertTrue(body.contains("\"model\":\"claude-opus-5-5\""))
        assertTrue(body.contains("\"fallbacks\":\"default\""))
        assertTrue(body.contains("\"cache_control\""))
        assertTrue(body.contains("\"strict\":true"))
        assertTrue(body.contains("\"effort\":\"low\""))
        assertTrue(body.contains("gimp | GIMP | Görüntü düzenleyici"))
        assertFalse(body.contains("\"thinking\""))
    }

    @Test fun opensAppThroughToolLoop() {
        responses += 200 to toolMessage("msg_1", "gimp")
        responses += 200 to textMessage("msg_2", "end_turn", "GIMP açıldı.")
        val launched = mutableListOf<String>()
        val reply = send("fotoğraf düzenlemek istiyorum", launched)
        assertEquals(listOf("gimp"), launched)
        reply as AiReply.Answer
        assertEquals(listOf("GIMP"), reply.opened)
        assertEquals("Açıyorum.\n\nGIMP açıldı.", reply.text)
        assertEquals(2, requests.size)
        val second = requests[1]
        assertTrue(second.contains("\"tool_use_id\":\"toolu_1\""))
        assertTrue(second.contains("GIMP açıldı."))
        // The assistant turn goes back unchanged, tool call included.
        assertTrue(second.contains("\"name\":\"open_app\""))
    }

    @Test fun unknownAppIsReportedAsToolError() {
        responses += 200 to toolMessage("msg_1", "photoshop")
        responses += 200 to textMessage("msg_2", "end_turn", "Kurulu değil.")
        val launched = mutableListOf<String>()
        val reply = send("photoshop aç", launched)
        assertTrue(launched.isEmpty())
        assertTrue(reply is AiReply.Answer)
        assertTrue(requests[1].contains("\"is_error\":true"))
    }

    @Test fun refusalRollsBackTurn() {
        responses += 200 to textMessage("msg_1", "refusal", "Ya")
        val reply = send("kötü istek")
        assertTrue(reply is AiReply.Failure)
        assertTrue(engine.isEmpty)
    }

    @Test fun badKeyIsKeyProblem() {
        responses += 401 to """{"type":"error","error":{"type":"authentication_error","message":"invalid x-api-key"}}"""
        val reply = send("selam")
        reply as AiReply.Failure
        assertTrue(reply.keyProblem)
        assertTrue(engine.isEmpty)
    }

    @Test fun cancelledTurnLeavesNoHistory() {
        responses += 200 to textMessage("msg_1", "end_turn", "a", "b", "c")
        var calls = 0
        val reply = engine.send("sk-test-key", "selam", apps, {}, { null }, { calls++ < 2 })
        assertEquals(AiReply.Cancelled, reply)
        assertTrue(engine.isEmpty)
    }

    @Test fun conversationContinues() {
        responses += 200 to textMessage("msg_1", "end_turn", "Bir.")
        responses += 200 to textMessage("msg_2", "end_turn", "İki.")
        send("bir")
        send("iki")
        val second = requests[1]
        assertTrue(second.contains("Bir."))
        assertTrue(second.indexOf("\"bir\"") < second.indexOf("\"iki\""))
    }

    private fun lockCall(json: String) = sse(
        start("msg_lock"),
        """{"type":"content_block_start","index":0,"content_block":{"type":"tool_use","id":"toolu_lock","name":"customize_lock_screen","input":{}}}""",
        """{"type":"content_block_delta","index":0,"delta":{"type":"input_json_delta","partial_json":"${json.replace("\"", "\\\"")}"}}""",
        """{"type":"content_block_stop","index":0}""",
        *end("tool_use"),
    )

    @Test fun customizesLockScreenThroughTool() {
        var settings = LauncherSettings()
        val lock = LockerCustomizer(read = { settings }, update = { settings = it(settings) }, locker = { "swaylock" })
        responses += 200 to lockCall("""{"background_color":"#2a1446","show_indicator":false}""")
        responses += 200 to textMessage("msg_2", "end_turn", "Kilit ekranını mor yaptım.")
        val reply = engine.send("sk-test-key", "kilit ekranımı mor yap", apps, {}, { null }, { true }, lockScreen = lock)
        reply as AiReply.Answer
        assertEquals("#2A1446", settings.lockColor)
        assertFalse(settings.lockShowIndicator)
        assertEquals(listOf("Ekran kilidi: arka plan rengi, halka"), reply.changes)
        val first = requests[0]
        assertTrue(first.contains("\"name\":\"customize_lock_screen\""))
        assertTrue(first.contains("background_color=#1B1D2A"))
        assertTrue(first.contains("kilitleyici=swaylock"))
        assertTrue(requests[1].contains("Kaydedildi: arka plan rengi, halka"))
    }

    @Test fun badLockValueIsToolError() {
        var settings = LauncherSettings()
        val lock = LockerCustomizer(read = { settings }, update = { settings = it(settings) }, locker = { null })
        responses += 200 to lockCall("""{"accent_color":"mor"}""")
        responses += 200 to textMessage("msg_2", "end_turn", "Renk geçersizdi.")
        val reply = engine.send("sk-test-key", "halkayı mor yap", apps, {}, { null }, { true }, lockScreen = lock)
        reply as AiReply.Answer
        assertTrue(reply.changes.isEmpty())
        assertEquals(LauncherSettings.DEFAULT_LOCK_ACCENT, settings.lockAccent)
        assertTrue(requests[1].contains("\"is_error\":true"))
    }

    @Test fun customizesDesktopThroughTool() {
        var settings = LauncherSettings()
        var painted: Pair<Int, Int>? = null
        val desktop = com.liquidglass.desktop.state.DesktopCustomizer(
            read = { settings }, update = { settings = it(settings) }, paintWallpaper = { a, b -> painted = a to b; "/tmp/tini-wallpaper-1.png" },
        )
        responses += 200 to sse(
            start("msg_desk"),
            """{"type":"content_block_start","index":0,"content_block":{"type":"tool_use","id":"toolu_desk","name":"customize_desktop","input":{}}}""",
            """{"type":"content_block_delta","index":0,"delta":{"type":"input_json_delta","partial_json":"${"""{"theme":"light","icon_size":"large","wallpaper_color":"#2a1050","wallpaper_color2":"#ff6a3d"}""".replace("\"", "\\\"")}"}}""",
            """{"type":"content_block_stop","index":0}""",
            *end("tool_use"),
        )
        responses += 200 to textMessage("msg_2", "end_turn", "Masaüstünü açık temaya aldım.")
        val reply = engine.send("sk-test-key", "masaüstünü açık tema yap, duvar kâğıdı mordan turuncuya", apps, {}, { null }, { true }, desktop = desktop)
        reply as AiReply.Answer
        assertEquals(com.liquidglass.desktop.model.ThemeMode.LIGHT, settings.theme)
        assertEquals(96, settings.iconSize)
        assertEquals(0x2A1050 to 0xFF6A3D, painted)
        assertEquals("/tmp/tini-wallpaper-1.png", settings.wallpaperPath)
        assertEquals(listOf("Masaüstü: tema, simge boyutu, duvar kâğıdı"), reply.changes)
        assertTrue(requests[0].contains("\"name\":\"customize_desktop\""))
        assertTrue(requests[0].contains("Masaüstünün şu anki ayarları: theme=dark"))
        assertTrue(requests[1].contains("Kaydedildi ve hemen uygulandı"))
    }

    @Test fun desktopValuesAreCheckedAndClamped() {
        val r = com.liquidglass.desktop.state.DesktopCustomizer.applyChanges(
            LauncherSettings(),
            mapOf("columns" to 30, "rows" to 3, "theme" to "pembe", "glass" to -2.0, "motion" to "REDUCED", "wallpaper_color" to "mor"),
        )
        assertEquals(10, r.settings.columns)
        assertEquals(3, r.settings.rows)
        assertEquals(0f, r.settings.glassIntensity, 0.0001f)
        assertEquals(com.liquidglass.desktop.model.MotionLevel.REDUCED, r.settings.motion)
        assertEquals(listOf("tema", "duvar kâğıdı rengi"), r.rejected)
        assertEquals(null, r.wallpaper)
        val reset = com.liquidglass.desktop.state.DesktopCustomizer.applyChanges(r.settings.copy(favorites = listOf("a")), mapOf("reset" to true)).settings
        assertEquals(LauncherSettings().columns, reset.columns)
        assertEquals(listOf("a"), reset.favorites)
    }

    @Test fun wallpaperPainterWritesOneGradient() {
        val dir = java.nio.file.Files.createTempDirectory("wp").toFile()
        val painter = com.liquidglass.desktop.state.WallpaperPainter(dir, 40, 30)
        val first = painter.paint(0x000000, 0xFFFFFF)!!
        Thread.sleep(2)
        val second = painter.paint(0xFF0000, 0x0000FF)!!
        assertFalse(java.io.File(first).exists())
        val img = javax.imageio.ImageIO.read(java.io.File(second))
        assertEquals(40, img.width)
        assertTrue((img.getRGB(20, 0) and 0xFF0000) shr 16 > 200)
        assertTrue((img.getRGB(20, 29) and 0xFF) > 200)
        assertEquals(1, dir.listFiles()!!.size)
    }

    @Test fun noLockToolWithoutLockScreen() {
        responses += 200 to textMessage("msg_1", "end_turn", "Tamam.")
        send("selam")
        assertFalse(requests.single().contains("customize_lock_screen"))
        assertTrue(requests.single().contains("Uygulama açmak dışında"))
    }

    private fun apiError(type: String, message: String) =
        """{"type":"error","error":{"type":"$type","message":"$message"}}"""

    @Test fun retriesWithoutFallbacksWhenAccountLacksThem() {
        responses += 400 to apiError("invalid_request_error", "fallbacks: this beta is not enabled for your organization")
        responses += 200 to textMessage("msg_1", "end_turn", "Merhaba!")
        val reply = send("selam")
        assertEquals("Merhaba!", (reply as AiReply.Answer).text)
        assertEquals(2, requests.size)
        assertTrue(requests[0].contains("\"fallbacks\""))
        assertFalse(requests[1].contains("\"fallbacks\""))
        // Remembered for the rest of the conversation.
        responses += 200 to textMessage("msg_2", "end_turn", "Tamam.")
        send("devam")
        assertFalse(requests[2].contains("\"fallbacks\""))
    }

    @Test fun noCreditSaysSo() {
        responses += 400 to apiError("invalid_request_error", "Your credit balance is too low to access the Anthropic API.")
        val reply = send("selam")
        assertEquals(AiEngine.NO_CREDIT_MESSAGE, (reply as AiReply.Failure).message)
        assertTrue(engine.isEmpty)
    }

    @Test fun movesToNextModelWhenKeyLacksOne() {
        responses += 404 to apiError("not_found_error", "model: claude-opus-5-5")
        responses += 200 to textMessage("msg_1", "end_turn", "Buradayım.")
        val reply = send("selam")
        assertEquals("Buradayım.", (reply as AiReply.Answer).text)
        assertTrue(requests[1].contains("\"model\":\"claude-sonnet-5-5\""))
    }

    @Test fun overloadTriesAnotherModelForThisTurn() {
        responses += 529 to apiError("overloaded_error", "Overloaded")
        responses += 200 to textMessage("msg_1", "end_turn", "Geldim.")
        responses += 200 to textMessage("msg_2", "end_turn", "Yine Opus.")
        assertEquals("Geldim.", (send("selam") as AiReply.Answer).text)
        assertTrue(requests.last().contains("\"model\":\"claude-sonnet-5-5\""))
        send("tekrar")
        assertTrue(requests.last().contains("\"model\":\"claude-opus-5-5\""))
    }

    @Test fun asksForFastModeAndCachesTheConversation() {
        responses += 200 to textMessage("msg_1", "end_turn", "Hızlıyım.")
        send("selam")
        val body = requests.single()
        assertTrue(body, body.contains("\"speed\":\"fast\""))
        assertTrue(body, body.contains("\"cache_control\":{\"type\":\"ephemeral\"}}"))
    }

    @Test fun fastModeCanBeTurnedOff() {
        engine.fastMode = false
        responses += 200 to textMessage("msg_1", "end_turn", "Normal.")
        send("selam")
        assertFalse(requests.single().contains("\"speed\""))
    }

    @Test fun accountWithoutFastModeIsRememberedAcrossRestarts() {
        val first = rememberingEngine()
        responses += 400 to apiError("invalid_request_error", "speed: fast mode is not available for this organization")
        responses += 200 to textMessage("msg_1", "end_turn", "Tamam.")
        val reply = first.send("sk-test-key", "selam", apps, {}, { null }, { true })
        assertEquals("Tamam.", (reply as AiReply.Answer).text)
        assertFalse(requests[1].contains("\"speed\""))
        assertEquals(AiTuning("claude-opus-5-5", fallbacks = true, fast = false), AiTuning.decode(saved.last()))
        first.close()

        val second = rememberingEngine(saved.last())
        responses += 200 to textMessage("msg_2", "end_turn", "Yine tamam.")
        second.send("sk-test-key", "selam", apps, {}, { null }, { true })
        assertFalse(requests.last().contains("\"speed\""))
        second.close()
    }

    @Test fun fastRateLimitFallsBackForThisTurnOnly() {
        responses += 429 to apiError("rate_limit_error", "fast mode rate limit")
        responses += 200 to textMessage("msg_1", "end_turn", "Yavaş ama geldi.")
        responses += 200 to textMessage("msg_2", "end_turn", "Yine hızlı.")
        assertEquals("Yavaş ama geldi.", (send("selam") as AiReply.Answer).text)
        assertTrue(requests[0].contains("\"speed\":\"fast\""))
        assertFalse(requests[1].contains("\"speed\""))
        send("tekrar")
        assertTrue(requests[2].contains("\"speed\":\"fast\""))
    }

    @Test fun warmUpPicksTheModelOnceAndRemembersIt() {
        val first = rememberingEngine()
        responses += 404 to apiError("not_found_error", "model: claude-opus-5-5")
        responses += 200 to modelInfo("claude-sonnet-5-5")
        assertTrue(first.warmUp("sk-test-key"))
        assertEquals(listOf("GET /v1/models/claude-opus-5-5", "GET /v1/models/claude-sonnet-5-5"), calls.toList())
        assertEquals("claude-sonnet-5-5", first.currentModel())
        // Already prepared: no second round trip while the connection is fresh.
        assertTrue(first.warmUp("sk-test-key"))
        assertEquals(2, calls.size)
        responses += 200 to textMessage("msg_1", "end_turn", "Sonnet burada.")
        first.send("sk-test-key", "selam", apps, {}, { null }, { true })
        assertTrue(requests.last().contains("\"model\":\"claude-sonnet-5-5\""))
        first.close()

        // A restart starts from the saved model without probing Opus again.
        val second = rememberingEngine(saved.last())
        assertEquals("claude-sonnet-5-5", second.currentModel())
        responses += 200 to textMessage("msg_2", "end_turn", "Yine Sonnet.")
        second.send("sk-test-key", "selam", apps, {}, { null }, { true })
        assertEquals("POST /v1/messages", calls.last())
        assertTrue(requests.last().contains("\"model\":\"claude-sonnet-5-5\""))
        second.close()
    }

    @Test fun warmUpReopensOnlyAnIdleConnection() {
        val e = rememberingEngine()
        responses += 200 to modelInfo("claude-opus-5-5")
        assertTrue(e.warmUp("sk-test-key"))
        now += 60_000
        assertTrue(e.warmUp("sk-test-key"))
        assertEquals(1, calls.size)
        now += 10 * 60_000
        responses += 200 to modelInfo("claude-opus-5-5")
        assertTrue(e.warmUp("sk-test-key"))
        assertEquals(2, calls.size)
        e.close()
    }

    @Test fun warmUpFailureIsQuiet() {
        responses += 401 to apiError("authentication_error", "invalid x-api-key")
        assertFalse(engine.warmUp("sk-test-key"))
        // The question itself still runs and reports the problem.
        responses += 401 to apiError("authentication_error", "invalid x-api-key")
        assertTrue((send("selam") as AiReply.Failure).keyProblem)
    }

    @Test fun tuningTextIsReadDefensively() {
        assertEquals(null, AiTuning.decode(null))
        assertEquals(null, AiTuning.decode("garbage"))
        assertEquals(null, AiTuning.decode("claude-opus-5-5|yes|true"))
        val unknownModel = rememberingEngine("claude-old|true|true")
        assertEquals("claude-opus-5-5", unknownModel.currentModel())
        unknownModel.close()
    }

    @Test fun otherErrorsShowTheApiText() {
        responses += 400 to apiError("invalid_request_error", "messages: something odd")
        val reply = send("selam") as AiReply.Failure
        assertTrue(reply.message, reply.message.contains("messages: something odd"))
    }

    @Test fun readsAppIdDefensively() {
        assertEquals("gimp", AiEngine.readAppId(JsonValue.from(mapOf("app_id" to " gimp "))))
        assertNull(AiEngine.readAppId(JsonValue.from(mapOf("app_id" to 5))))
        assertNull(AiEngine.readAppId(JsonValue.from(mapOf("other" to "x"))))
        assertNull(AiEngine.readAppId(JsonValue.from("text")))
        assertEquals("a\n\nb", AiEngine.joinParagraphs("a ", " b"))
        assertEquals("b", AiEngine.joinParagraphs("", " b"))
    }

    @Test fun keyStoreRoundTripIsPrivate() {
        val dir = Files.createTempDirectory("aikey").toFile()
        val home = Files.createTempDirectory("aihome").toFile()
        val store = AiKeyStore(dir, env = emptyMap(), home = home.path)
        assertEquals(AiKeySource.NONE, store.source())
        assertFalse(store.save("not a key"))
        val key = "sk-ant-api03-" + "x".repeat(40)
        assertTrue(store.save(" $key\n"))
        assertEquals(key, store.load())
        assertEquals(AiKeySource.STORED, store.source())
        val file = dir.listFiles()!!.single()
        assertEquals(setOf(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE), Files.getPosixFilePermissions(file.toPath()))
        assertTrue(store.clear())
        assertNull(store.load())
        assertEquals(AiKeySource.ENVIRONMENT, AiKeyStore(dir, env = mapOf("ANTHROPIC_API_KEY" to "sk-x"), home = home.path).source())
    }
}
