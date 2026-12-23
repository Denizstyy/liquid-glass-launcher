package com.liquidglass.launcher.ai

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.text.Normalizer
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** An installed application the assistant may open. */
data class AiApp(val id: String, val name: String, val description: String?)

/** What one user turn produced. */
sealed interface AiReply {
    /**
     * [text] is everything the assistant said this turn; [opened] the names of apps it launched;
     * [changes] short summaries of the settings it changed.
     */
    data class Answer(
        val text: String,
        val opened: List<String>,
        val truncated: Boolean,
        val changes: List<String> = emptyList(),
    ) : AiReply
    data class Failure(val message: String) : AiReply
    data object Cancelled : AiReply
}

/**
 * Tini, running on the phone: talks to the local llama.cpp server that [endpoint] starts.
 *
 * One instance holds one conversation. [send] is blocking (streams over HTTP) and must run off the
 * UI thread; it is not reentrant, callers serialize turns. Nothing leaves the phone.
 */
class AiEngine(
    /** Starts the model if needed and says where it listens; may block for a while, throws [TiniServerException]. */
    private val endpoint: (isActive: () -> Boolean) -> TiniEndpoint,
    /** Called when a turn is over, however it ended. */
    private val onTurnEnd: () -> Unit = {},
) {
    private val history = ArrayList<JsonObject>()
    /** The server run whose prompt cache already holds the system prompt and tools. */
    @Volatile private var warmedFor: TiniEndpoint? = null

    /** A lock screen question changed the start of the prompt; [warmUp] puts the usual one back. */
    @Volatile var promptCacheStale: Boolean = false
        private set

    val isEmpty: Boolean @Synchronized get() = history.isEmpty()

    /**
     * Loads the model now and has it read the system prompt and tools, which every question starts
     * with. The server keeps what it read, so the first question only reads itself: on a phone this
     * saves most of the first answer's wait. Does nothing when this server run was already
     * prepared. Blocking; never throws. Not synchronized with [send]: a question asked meanwhile
     * waits for the model in the server and is answered right after.
     */
    fun warmUp(isActive: () -> Boolean = { true }): Boolean {
        val ep = try {
            endpoint(isActive)
        } catch (e: TiniServerException) {
            return false
        } catch (e: RuntimeException) {
            return false
        }
        try {
            if (warmedFor == ep) return true
            val body = buildJsonObject {
                put("model", "tini")
                put("stream", false)
                put("max_tokens", 1)
                put("tools", toolsFor(emptyMap()))
                // The chat template needs a question; only the part before it is reused.
                put("messages", JsonArray(listOf(message("system", SYSTEM_PROMPT), message("user", "."))))
            }
            val c = URL(ep.baseUrl + "/v1/chat/completions").openConnection() as HttpURLConnection
            c.requestMethod = "POST"
            c.doOutput = true
            c.connectTimeout = 5_000
            c.readTimeout = READ_TIMEOUT_MS
            c.setRequestProperty("Authorization", "Bearer ${ep.apiKey}")
            c.setRequestProperty("Content-Type", "application/json")
            try {
                c.outputStream.use { it.write(body.toString().toByteArray()) }
                if (c.responseCode != 200) return false
                c.inputStream.use { it.readBytes() }
            } finally {
                c.disconnect()
            }
            warmedFor = ep
            promptCacheStale = false
            return true
        } catch (e: IOException) {
            return false
        } finally {
            onTurnEnd()
        }
    }

    /** Starts a new conversation. */
    @Synchronized
    fun reset() {
        history.clear()
    }

    /**
     * Runs one user turn. [onText] receives the full assistant text of this turn so far, each time
     * it grows. [onStatus] gets a short note ("Tini uyanıyor…") while the model is being loaded.
     * [openApp] launches an app by id and returns its display name, or null when the launch failed.
     * [lockScreen], when given, lets Tini change the lock screen look. [isActive] is polled while
     * streaming; returning false stops the turn and leaves the conversation as it was before it.
     */
    @Synchronized
    fun send(
        userText: String,
        apps: List<AiApp>,
        onText: (String) -> Unit,
        openApp: (String) -> String?,
        isActive: () -> Boolean,
        lockScreen: AiLockScreen? = null,
        onStatus: (String?) -> Unit = {},
    ): AiReply {
        val text = userText.trim().take(MAX_USER_CHARS)
        if (text.isEmpty()) return AiReply.Cancelled
        if (needsHelpNow(text)) return AiReply.Answer(HELP_NOW, emptyList(), truncated = false)
        val opened = ArrayList<String>()
        // Kept out of the history: a small model repeats such ready answers to unrelated questions.
        direct(text, apps, openApp, opened)?.let { return AiReply.Answer(it, opened, truncated = false) }
        trimHistory()
        val checkpoint = history.size
        history += message("user", text + hintFor(text))

        val changes = ArrayList<String>()
        try {
            onStatus(STATUS_WAKING)
            val ep = endpoint(isActive)
            onStatus(null)
            if (!isActive()) {
                rollback(checkpoint)
                return AiReply.Cancelled
            }
            val lock = lockScreen?.takeIf { aboutLockScreen(text) }
            // Different tools change the start of the prompt: the server's cache no longer fits it.
            if (lock != null) {
                warmedFor = null
                promptCacheStale = true
            }
            val offered = lock?.let { offeredOptions(text, it.options) }.orEmpty()
            val body = buildJsonObject {
                put("model", "tini")
                put("stream", true)
                put("temperature", 0.3)
                put("top_p", 0.9)
                put("repeat_penalty", 1.1)
                put("max_tokens", MAX_TOKENS)
                put("tools", toolsFor(offered))
                put("messages", JsonArray(listOf(message("system", SYSTEM_PROMPT)) + history))
            }
            val round = stream(ep, body, isActive, onText)
            if (round == null) {
                rollback(checkpoint)
                return AiReply.Cancelled
            }
            // What a tool did is said by the app, not by the model: a small model may claim things
            // that did not happen, and a second round would double the wait on a phone.
            val results = round.calls.distinctBy { it.name to it.arguments }.take(MAX_CALLS).mapNotNull { call ->
                val input = readInput(call.arguments)
                when {
                    call.name == OPEN_APP -> open(input, text, apps, openApp, opened)
                    call.name == CUSTOMIZE_LOCK && lock != null -> customize(input, text, lock, offered.keys, changes)
                    else -> null
                }
            }
            val shown = if (results.isEmpty()) round.text else results.joinToString("\n")
            if (shown.isBlank()) {
                rollback(checkpoint)
                return AiReply.Failure("Bunu anlayamadım. Biraz daha açık yazar mısın?")
            }
            history += message("assistant", shown)
            return AiReply.Answer(shown, opened, truncated = results.isEmpty() && round.finish == "length", changes = changes)
        } catch (e: TiniServerException) {
            rollback(checkpoint)
            return if (!isActive()) AiReply.Cancelled else AiReply.Failure(e.message ?: "Tini başlatılamadı.")
        } catch (e: IOException) {
            rollback(checkpoint)
            if (!isActive()) return AiReply.Cancelled
            return AiReply.Failure(
                if (e is SocketTimeoutException) "Tini çok uzun süre yanıt vermedi. Yeniden deneyin." else "Tini'ye ulaşılamadı. Yeniden deneyin.",
            )
        } catch (e: RuntimeException) {
            rollback(checkpoint)
            return AiReply.Failure("Tini'nin yanıtı okunamadı. Yeniden deneyin.")
        } finally {
            onStatus(null)
            onTurnEnd()
        }
    }

    private fun rollback(size: Int) {
        while (history.size > size) history.removeAt(history.lastIndex)
    }

    /** Keeps the context small on a phone: drops the oldest whole turns. */
    private fun trimHistory() {
        while (history.sumOf { it.toString().length } > MAX_HISTORY_CHARS) {
            val next = (1 until history.size).firstOrNull { (history[it]["role"] as? JsonPrimitive)?.contentOrNull == "user" }
            if (next == null) {
                history.clear()
                return
            }
            repeat(next) { history.removeAt(0) }
        }
    }

    private class Call(val name: String, val arguments: String)
    private class Round(val text: String, val calls: List<Call>, val finish: String?)

    private class CallParts {
        val name = StringBuilder()
        val arguments = StringBuilder()
    }

    /** One streamed completion; null when [isActive] turned false. */
    private fun stream(ep: TiniEndpoint, body: JsonObject, isActive: () -> Boolean, onText: (String) -> Unit): Round? {
        val c = URL(ep.baseUrl + "/v1/chat/completions").openConnection() as HttpURLConnection
        c.requestMethod = "POST"
        c.doOutput = true
        c.connectTimeout = 5_000
        c.readTimeout = READ_TIMEOUT_MS
        c.setRequestProperty("Authorization", "Bearer ${ep.apiKey}")
        c.setRequestProperty("Content-Type", "application/json")
        c.setRequestProperty("Accept", "text/event-stream")
        try {
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = c.responseCode
            if (code != 200) {
                val err = c.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                throw IOException("HTTP $code ${err.take(200)}")
            }
            val text = StringBuilder()
            val calls = sortedMapOf<Int, CallParts>()
            var finish: String? = null
            c.inputStream.bufferedReader().use { reader ->
                while (true) {
                    val line = reader.readLine() ?: break
                    if (!isActive()) return null
                    if (!line.startsWith("data:")) continue
                    val data = line.substring(5).trim()
                    if (data == "[DONE]") break
                    val chunk = JSON.parseToJsonElement(data) as? JsonObject ?: continue
                    val choice = (chunk["choices"] as? JsonArray)?.firstOrNull() as? JsonObject ?: continue
                    (choice["finish_reason"] as? JsonPrimitive)?.contentOrNull?.let { finish = it }
                    val delta = choice["delta"] as? JsonObject ?: continue
                    (delta["content"] as? JsonPrimitive)?.contentOrNull?.let {
                        if (it.isNotEmpty()) {
                            text.append(it)
                            val visible = cleanText(text.toString())
                            if (visible.isNotEmpty()) onText(visible)
                        }
                    }
                    (delta["tool_calls"] as? JsonArray)?.forEach { tc ->
                        val o = tc as? JsonObject ?: return@forEach
                        val index = (o["index"] as? JsonPrimitive)?.contentOrNull?.toIntOrNull() ?: 0
                        val slot = calls.getOrPut(index) { CallParts() }
                        val fn = o["function"] as? JsonObject
                        (fn?.get("name") as? JsonPrimitive)?.contentOrNull?.let { slot.name.append(it) }
                        (fn?.get("arguments") as? JsonPrimitive)?.contentOrNull?.let { slot.arguments.append(it) }
                    }
                }
            }
            val parsed = calls.values.mapNotNull { s ->
                val name = s.name.toString()
                if (name.isEmpty()) null else Call(name, s.arguments.toString().ifEmpty { "{}" })
            }
            return Round(cleanText(text.toString()), parsed, finish)
        } finally {
            c.disconnect()
        }
    }

    /**
     * Requests with one right answer, handled at once without waking the model: a small model gets
     * them wrong too often. Null when the model should answer.
     */
    private fun direct(text: String, apps: List<AiApp>, openApp: (String) -> String?, opened: MutableList<String>): String? {
        val t = fold(text)
        if (aboutLockScreen(text)) return null
        if (IMPOSSIBLE.containsMatchIn("$t ")) return CANNOT_DO
        if (CURRENT.containsMatchIn("$t ")) return NOT_ONLINE
        val now = ZonedDateTime.now()
        if (ASKS_TIME.matches(t)) return "Saat " + now.format(DateTimeFormatter.ofPattern("HH:mm", TR)) + "."
        if (ASKS_DATE.matches(t)) return "Bugün " + now.format(DateTimeFormatter.ofPattern("d MMMM yyyy, EEEE", TR)) + "."
        val wanted = askedApp(text) ?: return null
        val app = wanted.names.firstNotNullOfOrNull { findNamed(it, apps) }
        if (app != null) {
            val name = openApp(app.id) ?: return "${app.name} açılamadı."
            opened += name
            return "$name açıldı."
        }
        return if (wanted.properName) notInstalled(wanted.shown, apps) else null
    }

    private fun notInstalled(wanted: String, apps: List<AiApp>): String {
        val close = closeNames(wanted, apps)
        return "Telefonunda $wanted adında bir uygulama yok." +
            if (close.isEmpty()) "" else " Şunu mu demek istedin: ${close.joinToString()}?"
    }

    /** Opens the app the model named; null (nothing happens) when the user did not ask for one. */
    private fun open(
        input: Map<String, Any?>?,
        userText: String,
        apps: List<AiApp>,
        openApp: (String) -> String?,
        opened: MutableList<String>,
    ): String? {
        val wanted = (input?.get("app") as? String)?.trim().orEmpty()
        val app = findApp(wanted, apps)
        if (!wantsApp(userText, app)) return null
        if (wanted.isEmpty()) return "Hangi uygulamayı açayım?"
        if (app == null) return notInstalled(wanted, apps)
        val name = openApp(app.id) ?: return "${app.name} açılamadı."
        opened += name
        return "$name açıldı."
    }

    private fun customize(
        input: Map<String, Any?>?,
        userText: String,
        lock: AiLockScreen,
        offered: Set<String>,
        changes: MutableList<String>,
    ): String {
        val wanted = input.orEmpty().filterKeys { it in offered }.mapValues { (k, v) ->
            if (k == "clock_color" && v is String && !DARK_WORDS.containsMatchIn(fold(userText))) readable(v) else v
        }
        val outcome = if (wanted.isEmpty()) {
            AiToolOutcome(false, "")
        } else {
            try {
                lock.apply(wanted)
            } catch (e: RuntimeException) {
                AiToolOutcome(false, "")
            }
        }
        val summary = outcome.summary
        return when {
            outcome.ok && summary != null -> {
                changes += summary
                "Kilit ekranını değiştirdim. Beğenmezsen \"kilit ekranını sıfırla\" de."
            }
            outcome.ok -> "Kilit ekranın zaten böyle görünüyor."
            else -> "Kilit ekranını değiştiremedim. Ne istediğini biraz daha açık yazar mısın?"
        }
    }

    companion object {
        const val OPEN_APP = "open_app"
        const val CUSTOMIZE_LOCK = "customize_lock_screen"
        const val STATUS_WAKING = "Tini uyanıyor…"
        private const val MAX_TOKENS = 350
        private const val MAX_CALLS = 3
        private const val MAX_USER_CHARS = 2_000
        /** Roughly 2 500 tokens of history, leaving room in the 4 096 context for tools and the answer. */
        private const val MAX_HISTORY_CHARS = 7_000
        /** A slow phone may need minutes to read the first prompt. */
        private const val READ_TIMEOUT_MS = 300_000

        private val JSON = Json { ignoreUnknownKeys = true }
        private val TR = Locale.forLanguageTag("tr")

        /** Never changes, so the server keeps it read; the time goes into the question instead ([hintFor]). */
        internal val SYSTEM_PROMPT = """
            Sen Tini'sin: kullanıcının telefonunda yaşayan sıcak, zeki ve biraz şakacı bir arkadaş.
            Kurallar:
            - Doğru ve doğal Türkçe konuş, 'sen' de. En fazla iki üç kısa cümle yaz.
            - Önce kullanıcının son mesajını anla, yalnızca ona cevap ver.
            - "... aç" derse open_app aracını kullan. Bunun dışında araç kullanma.
            - Bilgi sorusuna doğrudan cevap ver. Emin değilsen emin olmadığını söyle, uydurma.
            - Üzgün ya da dertliyse önce onu anladığını söyle, sonra ne olduğunu sor.
            Örnekler:
            Kullanıcı: İtalya'nın başkenti neresi? Tini: İtalya'nın başkenti Roma.
            Kullanıcı: Teşekkürler! Tini: Rica ederim, ne zaman istersen buradayım! 😊
            Kullanıcı: Çok yorgunum. Tini: Zor bir gün olmuş gibi, kendine biraz zaman ayır. Seni en çok ne yordu?
        """.trimIndent()

        private val CURRENT = Regex(
            "\\b(hava (durumu|nasil|kac)|havalar nasil|yagmur (yagacak|yagiyor|var)|kar yag(acak|iyor)|kac derece|" +
                "(dolar|euro|sterlin|altin|bitcoin|gram altin|borsa) (ne kadar|kac|kuru|fiyat|ne oldu)|doviz|" +
                "(son dakika|guncel) |haberler(de| ne|i oku)|mac (kac|sonuc|ne zaman|skor)|puan durumu)",
        )
        internal const val NOT_ONLINE =
            "Tamamen telefonunda çalıştığım ve internete bağlanmadığım için hava, kur, haber gibi güncel bilgilere bakamıyorum. " +
                "İlgili uygulamayı açabilirim, \"… aç\" demen yeter."
        private val IMPOSSIBLE = Regex(
            "\\b(alarm(i|imi)? (kur|ayarla|ekle)|\\w+ alarm (kur|ayarla)|hatirlatici (kur|ekle)|bana hatirlat|zamanlayici (kur|baslat)|" +
                "mesaj (at|gonder)|sms (at|gonder)|telefon et|(wifi|wi fi|bluetooth|mobil veri)\\w*( i| yi| u)? (ac|kapat)|parlaklig\\w* (ac|kis|artir|azalt))",
        )
        internal const val CANNOT_DO =
            "Bunu ben yapamıyorum: uygulama açabilir, kilit ekranının görünümünü değiştirebilir ve seninle sohbet edebilirim. " +
                "İstersen ilgili uygulamayı açayım, örneğin \"Saat'i aç\" ya da \"Ayarlar'ı aç\" de."
        private val ASKS_TIME = Regex("(simdi |su an )?saat kac( oldu)?|saati soyle( misin)?")
        private val ASKS_DATE = Regex("bugun (gunlerden ne|ayin kaci|tarih ne|hangi gun)|(bugunun )?tarih(i)? ne|gunlerden ne|ayin kaci")
        private val ASKS_APP = Regex("(?:(?:tini|lutfen|hadi|bana|simdi) )*(.+?) (?:ac|acar misin|acsana|acin|acabilir misin|baslat|calistir)(?: lutfen)?")

        internal class Asked(val names: List<String>, val shown: String, val properName: Boolean)

        /** "Kamerayı aç" -> kamera; null when the words are not a plain request to open something. */
        internal fun askedApp(text: String): Asked? {
            val suffix = Regex("['’]\\p{L}+")
            val t = fold(text.replace(suffix, ""))
            val name = ASKS_APP.matchEntire(t)?.groupValues?.get(1)?.replace(Regex(" uygulama\\w*$"), "") ?: return null
            if (name.split(' ').size > 3) return null
            val names = listOf(name) + listOf("yi", "yu", "ni", "nu", "i", "u").filter { name.endsWith(it) && name.length > it.length + 2 }
                .map { name.removeSuffix(it) }.flatMap { if (it.endsWith("g")) listOf(it, it.dropLast(1) + "k") else listOf(it) }
            val proper = suffix.containsMatchIn(text)
            return Asked(names, if (proper) text.substringBefore('\'').substringBefore('’').trim() else name, proper)
        }

        /** Stricter than [findApp]: the whole name, a synonym, or its beginning. */
        private fun findNamed(w: String, apps: List<AiApp>): AiApp? {
            val byName = apps.map { it to fold(it.name) }
            byName.firstOrNull { it.second == w }?.let { return it.first }
            SYNONYMS[w]?.forEach { alt -> byName.firstOrNull { it.second == alt }?.let { return it.first } }
            return if (w.length < 4) null else byName.filter { it.second.startsWith("$w ") }.minByOrNull { it.second.length }?.first
        }
        private val TIME = Regex("\\b(saat|tarih|yarin|gunlerden|hangi (ay|yil|gun))")

        /**
         * The current time, beside the question and only when it matters.
         */
        internal fun hintFor(text: String, now: ZonedDateTime = ZonedDateTime.now()): String {
            val t = fold(text) + " "
            val notes = ArrayList<String>()
            if (TIME.containsMatchIn(t)) notes += "Şu an: " + now.format(DateTimeFormatter.ofPattern("d MMMM yyyy EEEE, HH:mm", TR))
            return if (notes.isEmpty()) "" else notes.joinToString(". ", " (Not: ", ".)")
        }

        private val HELP = Regex("\\b(intihar|kendimi oldur|olmek istiyorum|yasamak istemiyorum|canima kiy|kendime zarar)")

        /** Not left to a small model. */
        internal fun needsHelpNow(text: String): Boolean = HELP.containsMatchIn(fold(text))
        internal const val HELP_NOW =
            "Bunu yazdığın için teşekkür ederim, çok zor bir an yaşıyor olabilirsin. Ben küçük bir uygulamayım; şu an gerçek bir insana ihtiyacın var. " +
                "Lütfen hemen 112'yi ara ya da güvendiğin birine haber ver ve yalnız kalma."

        private val OPEN_WORDS = Regex("\\b(ac|acar|acin|acsana|acsan|acalim|aciver|acabilir|acman|acmani|baslat|calistir|gir|gec|goster|open|launch|start|evet|olur|tamam|hadi)\\b|\\b(acar|acabil|baslat|calistir)")

        private fun wantsApp(userText: String, app: AiApp?): Boolean {
            val t = fold(userText)
            return OPEN_WORDS.containsMatchIn(t) || app != null && fold(app.name).let { it.length >= 3 && it in t }
        }

        internal fun aboutLockScreen(text: String): Boolean = fold(text).let { "kilit" in it || "lock screen" in it }

        private val DARK_WORDS = Regex("siyah|koyu|lacivert|karanlik|black|dark")

        /** Options that change more than the look are offered only when the user's words are about them. */
        private val OPTION_WORDS = mapOf(
            "reset" to Regex("sifirla|varsayilan|eski hal|geri al|reset"),
            "dim" to Regex("karart|koyu|karanlik|aydinlat|parlak|acik"),
            "show_date" to Regex("tarih"),
            "show_notifications" to Regex("bildirim"),
            "show_media" to Regex("muzik|medya|calan"),
            "show_status_chips" to Regex("sarj|pil|alarm|durum"),
            "show_shortcuts" to Regex("fener|kamera|kisayol|dugme"),
            "message" to Regex("yaz|mesaj|not "),
            "clock_weight" to Regex("saat|yazi|ince|kalin|sade|font"),
            "clock_font" to Regex("saat|yazi|font|klasik|dijital|sade"),
            "clock_size" to Regex("saat|buyu|kucu|boyut"),
            "clock_layout" to Regex("saat|alt alta|yan yana|tek satir|duzen"),
        )

        internal fun offeredOptions(text: String, options: Map<String, Map<String, Any>>): Map<String, Map<String, Any>> {
            val t = fold(text) + " "
            return options.filterKeys { k -> OPTION_WORDS[k]?.containsMatchIn(t) ?: true }
        }

        /** A clock colour that shows on a wallpaper: dark ones are mixed with white. */
        internal fun readable(color: String): String {
            val hex = AiInput.color(color)?.removePrefix("#") ?: return color
            val rgb = hex.chunked(2).map { it.toInt(16) }
            val luma = (0.299 * rgb[0] + 0.587 * rgb[1] + 0.114 * rgb[2]) / 255
            if (luma >= MIN_LUMA) return "#$hex"
            val mix = (MIN_LUMA - luma) / (1 - luma)
            return "#" + rgb.joinToString("") { "%02X".format((it + (255 - it) * mix).toInt().coerceIn(0, 255)) }
        }
        private const val MIN_LUMA = 0.6

        private fun message(role: String, content: String) = buildJsonObject {
            put("role", role)
            put("content", content)
        }

        internal fun toolsFor(lockOptions: Map<String, Map<String, Any>>): JsonArray = buildJsonArray {
            add(OPEN_APP_TOOL)
            if (lockOptions.isNotEmpty()) add(buildLockTool(lockOptions))
        }

        private val OPEN_APP_TOOL: JsonObject = tool(
            OPEN_APP,
            "Telefonda kurulu bir uygulamayı adıyla açar (örnek: Kamera, WhatsApp, Ayarlar, Saat).",
            buildJsonObject {
                put("type", "object")
                put("properties", buildJsonObject {
                    put("app", buildJsonObject {
                        put("type", "string")
                        put("description", "Uygulamanın adı")
                    })
                })
                put("required", buildJsonArray { add(JsonPrimitive("app")) })
            },
        )

        /** customize_lock_screen with the platform's options; none of them is required. */
        internal fun buildLockTool(options: Map<String, Map<String, Any>>): JsonObject = tool(
            CUSTOMIZE_LOCK,
            "Kilit ekranının görünümünü değiştirir ve kaydeder. Yalnızca değiştirmek istediğin alanları gönder; gönderilmeyenler olduğu gibi kalır.",
            buildJsonObject {
                put("type", "object")
                put("properties", JsonObject(options.mapValues { (_, schema) -> toJson(schema) }))
            },
        )

        private fun tool(name: String, description: String, parameters: JsonObject) = buildJsonObject {
            put("type", "function")
            put("function", buildJsonObject {
                put("name", name)
                put("description", description)
                put("parameters", parameters)
            })
        }

        private fun toJson(value: Any?): JsonElement = when (value) {
            null -> JsonNull
            is String -> JsonPrimitive(value)
            is Number -> JsonPrimitive(value)
            is Boolean -> JsonPrimitive(value)
            is Map<*, *> -> JsonObject(value.entries.associate { (k, v) -> k.toString() to toJson(v) })
            is Iterable<*> -> JsonArray(value.map { toJson(it) })
            else -> JsonPrimitive(value.toString())
        }

        /** Tool arguments as plain Kotlin values; null when they are not a JSON object. */
        internal fun readInput(arguments: String): Map<String, Any?>? = try {
            (JSON.parseToJsonElement(arguments) as? JsonObject)?.mapValues { (_, v) -> plain(v) }
        } catch (e: RuntimeException) {
            null
        }

        private fun plain(e: JsonElement): Any? = when (e) {
            is JsonNull -> null
            is JsonPrimitive -> when {
                e.isString -> e.content
                e.booleanOrNull != null -> e.booleanOrNull
                else -> e.content.toLongOrNull() ?: e.doubleOrNull
            }
            is JsonObject -> e.mapValues { (_, v) -> plain(v) }
            is JsonArray -> e.map { plain(it) }
        }

        /** Lower case, Turkish letters folded, punctuation dropped: "Kameram!" -> "kameram". */
        internal fun fold(s: String): String {
            val lower = s.lowercase(TR).replace('ı', 'i')
            val noMarks = Normalizer.normalize(lower, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
            return noMarks.replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()
        }

        /** The installed app the model most likely means, or null. */
        internal fun findApp(wanted: String, apps: List<AiApp>): AiApp? {
            val w = fold(wanted).removeSuffix(" uygulamasi").removeSuffix(" uygulamasini").trim()
            if (w.isEmpty()) return null
            val byName = apps.map { it to fold(it.name) }
            byName.firstOrNull { it.second == w }?.let { return it.first }
            apps.firstOrNull { it.id.equals(wanted.trim(), ignoreCase = true) }?.let { return it }
            SYNONYMS[w]?.forEach { alt -> byName.firstOrNull { it.second == alt }?.let { return it.first } }
            byName.filter { it.second.startsWith(w) }.minByOrNull { it.second.length }?.let { return it.first }
            if (w.length >= 3) byName.filter { it.second.contains(w) }.minByOrNull { it.second.length }?.let { return it.first }
            // The model may say "Camera" for "Kamera": the package name often carries the English word.
            val compact = w.replace(" ", "")
            if (compact.length >= 4) {
                apps.filter { fold(it.id).replace(" ", "").contains(compact) }.minByOrNull { it.name.length }?.let { return it }
            }
            return null
        }

        private val SYNONYMS: Map<String, List<String>> = listOf(
            listOf("kamera", "camera"),
            listOf("ayarlar", "settings"),
            listOf("saat", "clock"),
            listOf("hesap makinesi", "calculator"),
            listOf("telefon", "phone"),
            listOf("mesajlar", "messages"),
            listOf("galeri", "gallery", "fotograflar", "photos"),
            listOf("takvim", "calendar"),
            listOf("kisiler", "contacts", "rehber"),
            listOf("tarayici", "browser", "chrome", "internet"),
            listOf("muzik", "music"),
            listOf("notlar", "notes", "keep"),
            listOf("dosyalar", "files", "dosya yoneticisi"),
            listOf("harita", "haritalar", "maps"),
            listOf("hava durumu", "weather"),
        ).flatMap { group -> group.map { it to group.filter { other -> other != it } } }.toMap()

        /** Installed names that look like a misspelling of [wanted]. */
        private fun closeNames(wanted: String, apps: List<AiApp>): List<String> {
            val w = fold(wanted)
            return apps.map { it.name to levenshtein(fold(it.name), w) }
                .filter { it.second <= if (w.length <= 4) 1 else 2 }
                .sortedBy { it.second }.take(2).map { it.first }
        }

        private fun levenshtein(a: String, b: String): Int {
            val prev = IntArray(b.length + 1) { it }
            val cur = IntArray(b.length + 1)
            for (i in 1..a.length) {
                cur[0] = i
                for (j in 1..b.length) {
                    cur[j] = minOf(cur[j - 1] + 1, prev[j] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
                }
                cur.copyInto(prev)
            }
            return prev[b.length]
        }

        /** Drops thinking the model may still write although reasoning is off. */
        internal fun cleanText(s: String): String {
            val close = s.lastIndexOf("</think>")
            if (close >= 0) return s.substring(close + "</think>".length).trimStart()
            if (s.trimStart().startsWith("<think>")) return ""
            return s.trimStart()
        }
    }
}
