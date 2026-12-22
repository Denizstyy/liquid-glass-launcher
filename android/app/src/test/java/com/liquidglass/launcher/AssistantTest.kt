package com.liquidglass.launcher

import androidx.test.core.app.ApplicationProvider
import com.liquidglass.launcher.ai.AiApp
import com.liquidglass.launcher.ai.AiEngine
import com.liquidglass.launcher.ai.AiKeySource
import com.liquidglass.launcher.ai.AiKeyStore
import com.liquidglass.launcher.ai.AiReply
import com.liquidglass.launcher.ai.SecretCipher
import com.liquidglass.launcher.lock.LockScreenCustomizer
import com.liquidglass.launcher.model.LauncherSettings
import com.liquidglass.launcher.model.LockClockLayout
import com.liquidglass.launcher.ui.screens.assistant.AssistantViewModel
import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Assistant on Android: encrypted key storage, the engine's tool loop and the ViewModel's state. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AssistantTest {
    /** Software AES-GCM standing in for the Android Keystore, which Robolectric lacks. */
    private class SoftCipher : SecretCipher {
        private val key = SecretKeySpec(ByteArray(32) { it.toByte() }, "AES")
        var resets = 0
        override fun encrypt(plain: ByteArray): Pair<ByteArray, ByteArray> {
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.ENCRYPT_MODE, key)
            return c.iv to c.doFinal(plain)
        }
        override fun decrypt(iv: ByteArray, cipherText: ByteArray): ByteArray {
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            return c.doFinal(cipherText)
        }
        override fun reset() { resets++ }
    }

    private val requests = CopyOnWriteArrayList<String>()
    private val responses = ArrayDeque<String>()
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { ex ->
            requests += ex.requestBody.readBytes().decodeToString()
            val body = synchronized(responses) { responses.removeFirstOrNull() } ?: ""
            // An "ERR <status> <json>" entry answers with that API error.
            val error = Regex("^ERR (\\d{3}) ").find(body)
            ex.responseHeaders.add("Content-Type", if (error != null) "application/json" else "text/event-stream")
            val bytes = (if (error != null) body.substring(error.range.last + 1) else body).toByteArray()
            ex.sendResponseHeaders(error?.groupValues?.get(1)?.toInt() ?: 200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        start()
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @After fun tearDown() {
        scope.cancel()
        server.stop(0)
    }

    private fun engine() = AiEngine("test") { key ->
        AnthropicOkHttpClient.builder().apiKey(key!!).baseUrl("http://127.0.0.1:${server.address.port}").maxRetries(0).build()
    }

    private fun sse(vararg events: String) = events.joinToString("") { e ->
        "event: " + Regex("\"type\":\"([a-z_]+)\"").find(e)!!.groupValues[1] + "\ndata: $e\n\n"
    }

    private fun start(id: String) =
        """{"type":"message_start","message":{"id":"$id","type":"message","role":"assistant","model":"claude-opus-5-5","content":[],"stop_reason":null,"stop_sequence":null,"usage":{"input_tokens":3,"output_tokens":1}}}"""

    private fun end(reason: String) = arrayOf(
        """{"type":"message_delta","delta":{"stop_reason":"$reason","stop_sequence":null},"usage":{"output_tokens":4}}""",
        """{"type":"message_stop"}""",
    )

    private fun toolCall(appId: String) = sse(
        start("m1"),
        """{"type":"content_block_start","index":0,"content_block":{"type":"tool_use","id":"toolu_1","name":"open_app","input":{}}}""",
        """{"type":"content_block_delta","index":0,"delta":{"type":"input_json_delta","partial_json":"{\"app_id\":\"$appId\"}"}}""",
        """{"type":"content_block_stop","index":0}""",
        *end("tool_use"),
    )

    private fun text(id: String, vararg chunks: String) = sse(
        start(id),
        """{"type":"content_block_start","index":0,"content_block":{"type":"text","text":""}}""",
        *chunks.map { """{"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"$it"}}""" }.toTypedArray(),
        """{"type":"content_block_stop","index":0}""",
        *end("end_turn"),
    )

    private val key = "sk-ant-api03-" + "k".repeat(40)

    @Test fun keyIsEncryptedAtRest() {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        val cipher = SoftCipher()
        val store = AiKeyStore(context, cipher)
        assertEquals(AiKeySource.NONE, store.source())
        assertFalse(store.save("not a key"))
        assertTrue(store.save(" $key "))
        assertEquals(key, store.load())
        val raw = context.getSharedPreferences("assistant_secure", 0).all.values.joinToString()
        assertFalse("plain key must not be stored", raw.contains("sk-ant"))
        // A ciphertext that no longer decrypts is dropped, not crashed on.
        context.getSharedPreferences("assistant_secure", 0).edit().putString("data", "AAAA").commit()
        assertNull(store.load())
        assertEquals(AiKeySource.NONE, store.source())
        assertTrue(cipher.resets > 0)
    }

    @Test fun engineRequiresKeyOnPhone() {
        val reply = AiEngine("test").send(null, "selam", emptyList(), {}, { null }, { true })
        assertTrue(reply is AiReply.Failure && reply.keyProblem)
    }

    @Test fun viewModelRunsToolLoop() {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        val store = AiKeyStore(context, SoftCipher()).apply { assertTrue(save(key)) }
        responses += toolCall("com.example.notes/.Main")
        responses += text("m2", "Notlar ", "açıldı.")
        val launched = CopyOnWriteArrayList<String>()
        var closed = false
        val vm = AssistantViewModel(
            scope = scope,
            keyStore = store,
            apps = { listOf(AiApp("com.example.notes/.Main", "Notlar", "Verimlilik")) },
            openApp = { id -> launched += id; "Notlar" },
            onClose = { closed = true },
            onOpenKeyPage = {},
            engine = engine(),
        )
        vm.start()
        waitFor { vm.state.value.ready }
        vm.open("notlarımı aç")
        waitFor { !vm.state.value.busy && vm.state.value.messages.size == 2 }
        val answer = vm.state.value.messages.last()
        assertEquals("Notlar açıldı.", answer.text)
        assertEquals(listOf("Notlar"), answer.opened)
        assertFalse(answer.streaming)
        assertEquals(listOf("com.example.notes/.Main"), launched)
        assertTrue(requests[0].contains("com.example.notes/.Main | Notlar | Verimlilik"))
        assertTrue(requests[0].contains("Android telefon") || requests[0].contains("test"))
        assertTrue(requests[1].contains("\"tool_use_id\":\"toolu_1\""))
        vm.close()
        assertTrue(closed)
        assertFalse(vm.state.value.open)
    }

    @Test fun viewModelCustomizesLockScreen() {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        val store = AiKeyStore(context, SoftCipher()).apply { assertTrue(save(key)) }
        val input = "{\\\"clock_color\\\":\\\"#ffd3b0\\\",\\\"clock_layout\\\":\\\"stacked\\\",\\\"tint_color\\\":\\\"#ff7a1a\\\"}"
        responses += sse(
            start("m1"),
            """{"type":"content_block_start","index":0,"content_block":{"type":"tool_use","id":"toolu_l","name":"customize_lock_screen","input":{}}}""",
            """{"type":"content_block_delta","index":0,"delta":{"type":"input_json_delta","partial_json":"$input"}}""",
            """{"type":"content_block_stop","index":0}""",
            *end("tool_use"),
        )
        responses += text("m2", "Gün batımı teması hazır.")
        var settings = LauncherSettings(lockScreenEnabled = true)
        val vm = AssistantViewModel(
            scope = scope,
            keyStore = store,
            apps = { emptyList() },
            openApp = { null },
            onClose = {},
            onOpenKeyPage = {},
            engine = engine(),
            lockScreen = LockScreenCustomizer(read = { settings }, update = { settings = it(settings) }),
        )
        vm.start()
        waitFor { vm.state.value.ready }
        vm.open("kilit ekranımı gün batımı yap")
        waitFor { !vm.state.value.busy && vm.state.value.messages.size == 2 }
        val answer = vm.state.value.messages.last()
        assertEquals("Gün batımı teması hazır.", answer.text)
        assertEquals(listOf("Kilit ekranı: saat düzeni, saat rengi, renk tonu"), answer.changes)
        assertEquals("#FFD3B0", settings.lockClockColor)
        assertEquals(LockClockLayout.STACKED, settings.lockClockLayout)
        assertEquals("#FF7A1A", settings.lockTint)
        assertTrue(requests[0].contains("clock_color=#FFFFFF"))
        assertTrue(requests[0].contains("\"name\":\"customize_lock_screen\""))
        assertTrue(requests[1].contains("Kaydedildi"))
    }

    @Test fun engineRecoversFromAccountErrors() = runBlocking {
        val engine = engine()
        val apps = listOf(AiApp("com.example.notes/.Main", "Notlar", null))
        // The account lacks the fallback beta: the same request goes out without it.
        responses += """ERR 400 {"type":"error","error":{"type":"invalid_request_error","message":"fallbacks: not enabled"}}"""
        responses += text("m1", "Merhaba!")
        val first = engine.send(key, "selam", apps, {}, { null }, { true })
        assertEquals("Merhaba!", (first as AiReply.Answer).text)
        assertTrue(requests[0].contains("\"fallbacks\""))
        assertFalse(requests[1].contains("\"fallbacks\""))
        // No credit: said plainly, and the question is not kept.
        responses += """ERR 400 {"type":"error","error":{"type":"invalid_request_error","message":"Your credit balance is too low to access the Anthropic API."}}"""
        val second = engine.send(key, "tekrar", apps, {}, { null }, { true })
        assertEquals(AiEngine.NO_CREDIT_MESSAGE, (second as AiReply.Failure).message)
        // A model the key cannot use: the next one answers.
        responses += """ERR 404 {"type":"error","error":{"type":"not_found_error","message":"model: claude-opus-5-5"}}"""
        responses += text("m2", "Buradayım.")
        val third = engine.send(key, "orada mısın", apps, {}, { null }, { true })
        assertEquals("Buradayım.", (third as AiReply.Answer).text)
        assertTrue(requests.last().contains("\"model\":\"claude-sonnet-5-5\""))
    }

    @Test fun viewModelAsksForKeyFirst() {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        val vm = AssistantViewModel(scope, AiKeyStore(context, SoftCipher()), { emptyList() }, { null }, {}, {}, engine())
        vm.start()
        vm.open("selam")
        waitFor { vm.state.value.keyFormOpen }
        assertTrue(vm.state.value.messages.isEmpty())
        vm.saveKey("yanlış")
        waitFor { vm.state.value.keyError != null }
        vm.saveKey(key)
        waitFor { vm.state.value.ready && !vm.state.value.keyFormOpen }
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
