package com.liquidglass.tini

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
import kotlinx.serialization.json.put
import java.io.IOException
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.SocketTimeoutException
import java.net.URL
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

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
        /** Something to do next, shown as a button under the answer. */
        val offer: Offer? = null,
    ) : AiReply
    data class Failure(val message: String) : AiReply
    /** Only the language model can answer this, and it is not on the device yet. */
    data object NeedsModel : AiReply
    data object Cancelled : AiReply
}

/**
 * Tini, running on the device: talks to the local llama.cpp server that [endpoint] starts.
 *
 * One instance holds one conversation. [send] is blocking (streams over HTTP) and must run off the
 * UI thread; it is not reentrant, callers serialize turns. Nothing leaves the device.
 */
class AiEngine(
    private val device: TiniDevice,
    /** Starts the model if needed and says where it listens; may block for a while, throws [TiniServerException]. */
    private val endpoint: (isActive: () -> Boolean) -> TiniEndpoint,
    /** Called when a turn is over, however it ended. */
    private val onTurnEnd: () -> Unit = {},
    /** Alarms, volume, search and the like; null where there are none. */
    private val controls: DeviceControls? = null,
) {
    /** What one turn did besides its text. */
    private class Turn {
        val opened = ArrayList<String>()
        val changes = ArrayList<String>()
        var offer: Offer? = null
    }

    private class Undo(val change: Int, val kind: TiniDevice.Look, val run: () -> String?)

    /** Also its own lock: a tap on "Geri al" does not wait for an answer being written. */
    private val undos = ArrayDeque<Undo>()
    private var changeCount = 0
    private val jokes = Jokes()

    private val history = ArrayList<JsonObject>()
    /** The server run whose prompt cache already holds the system prompt and tools. */
    @Volatile private var warmedFor: TiniEndpoint? = null

    /** A lock screen question changed the start of the prompt; [warmUp] puts the usual one back. */
    @Volatile var promptCacheStale: Boolean = false
        private set

    val isEmpty: Boolean @Synchronized get() = history.isEmpty()

    /**
     * Loads the model now and has it read the system prompt and tools, which every question starts
     * with. The server keeps what it read, so the first question only reads itself: this saves
     * most of the first answer's wait. Does nothing when this server run was already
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
                put("messages", JsonArray(listOf(message("system", device.prompt), message("user", "."))))
            }
            val c = URL(ep.baseUrl + "/v1/chat/completions").openConnection(Proxy.NO_PROXY) as HttpURLConnection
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
     * [lockScreen], when given, lets Tini change the lock screen; [look] the home screen or desktop
     * and the wallpaper. Without the model ([modelReady] false) everything that has one right answer
     * still works. [isActive] is polled while streaming; returning false stops the turn and
     * leaves the conversation as it was before it.
     */
    @Synchronized
    fun send(
        userText: String,
        apps: List<AiApp>,
        onText: (String) -> Unit,
        openApp: (String) -> String?,
        isActive: () -> Boolean,
        lockScreen: AiCustomizer? = null,
        onStatus: (String?) -> Unit = {},
        look: AiCustomizer? = null,
        modelReady: Boolean = true,
    ): AiReply {
        val text = userText.trim().take(MAX_USER_CHARS)
        if (text.isEmpty()) return AiReply.Cancelled
        if (needsHelpNow(text)) return AiReply.Answer(HELP_NOW, emptyList(), truncated = false)
        val turn = Turn()
        val folded = fold(text)
        if (UNDO.matches(folded)) return AiReply.Answer(undo(null).text, emptyList(), truncated = false)
        // Before the looks: "yapılacaklara duvar kağıdı ekle" is about the list.
        ownAnswer(text)?.let { return AiReply.Answer(it.text, emptyList(), truncated = false, offer = it.offer) }
        val target = when {
            lockScreen != null && device.aboutLock(folded) -> TiniDevice.Look.LOCK to lockScreen
            look != null && device.aboutLook(folded) && !Commands.isCommand(text) -> TiniDevice.Look.LOOK to look
            else -> null
        }
        // Kept out of the history: a small model repeats such ready answers to unrelated questions.
        if (target != null) {
            spoken(text, target.first, target.second, turn)?.let { return AiReply.Answer(it, emptyList(), truncated = false, changes = turn.changes, offer = turn.offer) }
        } else {
            direct(text, apps, openApp, turn.opened)?.let { return AiReply.Answer(it.text, turn.opened, truncated = false, offer = it.offer) }
        }
        if (!modelReady) {
            if (target == null || device.choices(target.first, text).isEmpty()) return AiReply.NeedsModel
            val done = customize(emptyMap(), text, target.first, target.second, target.second.options.keys, turn)
            return AiReply.Answer(done, emptyList(), truncated = false, changes = turn.changes, offer = turn.offer)
        }
        trimHistory()
        val checkpoint = history.size
        history += message("user", text + hintFor(text))

        try {
            onStatus(STATUS_WAKING)
            val ep = endpoint(isActive)
            onStatus(null)
            if (!isActive()) {
                rollback(checkpoint)
                return AiReply.Cancelled
            }
            // Different tools change the start of the prompt: the server's cache no longer fits it.
            if (target != null) {
                warmedFor = null
                promptCacheStale = true
            }
            val offered = target?.let { (kind, c) -> device.offered(kind, text, c.options) }.orEmpty()
            val body = buildJsonObject {
                put("model", "tini")
                put("stream", true)
                put("temperature", 0.3)
                put("top_p", 0.9)
                put("repeat_penalty", 1.1)
                put("max_tokens", MAX_TOKENS)
                put("tools", toolsFor(offered, target?.first ?: TiniDevice.Look.LOCK))
                put("messages", JsonArray(listOf(message("system", device.prompt)) + history))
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
                    call.name == OPEN_APP -> open(input, text, apps, openApp, turn.opened)
                    target != null && call.name == toolName(target.first) -> customize(input, text, target.first, target.second, offered.keys, turn)
                    else -> null
                }
            }.let { done ->
                // The model only chatted, but the user plainly said what to change.
                val missed = target != null && round.calls.none { it.name == toolName(target.first) } &&
                    device.choices(target.first, text).keys.any { it in offered }
                if (missed) done + customize(emptyMap(), text, target!!.first, target.second, offered.keys, turn) else done
            }
            val shown = if (results.isEmpty()) round.text else results.joinToString("\n")
            if (shown.isBlank()) {
                rollback(checkpoint)
                return AiReply.Failure("Bunu anlayamadım. Biraz daha açık yazar mısın?")
            }
            history += message("assistant", shown)
            return AiReply.Answer(shown, turn.opened, truncated = results.isEmpty() && round.finish == "length", changes = turn.changes, offer = turn.offer)
        } catch (e: TiniServerException) {
            rollback(checkpoint)
            return if (!isActive()) AiReply.Cancelled else AiReply.Failure(e.message ?: "Tini başlatılamadı.")
        } catch (e: IOException) {
            rollback(checkpoint)
            if (!isActive()) return AiReply.Cancelled
            return AiReply.Failure(
                if (e is SocketTimeoutException) "Tini çok uzun süre yanıt vermedi. Yeniden dene." else "Tini'ye ulaşılamadı. Yeniden dene.",
            )
        } catch (e: RuntimeException) {
            rollback(checkpoint)
            return AiReply.Failure("Tini'nin yanıtı okunamadı. Yeniden dene.")
        } finally {
            onStatus(null)
            onTurnEnd()
        }
    }

    private fun rollback(size: Int) {
        while (history.size > size) history.removeAt(history.lastIndex)
    }

    /** Keeps the context small: drops the oldest whole turns. */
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
        val c = URL(ep.baseUrl + "/v1/chat/completions").openConnection(Proxy.NO_PROXY) as HttpURLConnection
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

    private fun toolName(kind: TiniDevice.Look) = if (kind == TiniDevice.Look.LOCK) CUSTOMIZE_LOCK else device.lookTool

    /** A look described in words that are all understood is applied at once; null leaves it to the model. */
    private fun spoken(text: String, kind: TiniDevice.Look, customizer: AiCustomizer, turn: Turn): String? {
        if (!device.saidPlainly(kind, text)) return null
        val wanted = device.choices(kind, text)
        return customize(wanted, text, kind, customizer, customizer.options.keys, turn)
    }

    private class Direct(val text: String, val offer: Offer? = null)

    /**
     * Requests with one right answer, handled at once without waking the model: a small model gets
     * them wrong too often. Null when the model should answer.
     */
    private fun direct(text: String, apps: List<AiApp>, openApp: (String) -> String?, opened: MutableList<String>): Direct? {
        val t = fold(text)
        jokes.answer(t)?.let { return Direct(it) }
        Calculator.answer(text)?.let { return Direct(it) }
        val wanted = askedApp(text)
        // An app called "Fener" or "Ses Kaydedici" is meant when its whole name is said.
        val named = wanted?.names?.firstNotNullOfOrNull { findNamed(it, apps) }
        if (controls != null && (named == null || Commands.isSearch(text))) {
            when (val p = Commands.parse(text)) {
                is Commands.Parsed.Ask -> return Direct(p.question)
                is Commands.Parsed.Run -> {
                    val done = runCommand(p.command)
                    return if (done == null) Direct(device.cannotDo) else Direct(done.text, done.offer)
                }
                null -> Unit
            }
            Commands.directions(text)?.let { where -> runCommand(where)?.let { return Direct(it.text, it.offer) } }
        }
        if (IMPOSSIBLE.containsMatchIn("$t ")) return Direct(device.cannotDo)
        if (CURRENT.containsMatchIn("$t ")) {
            val search = if (controls == null) null else Offer("Web'de ara", DeviceCommand.Search(DeviceCommand.Site.WEB, text.trimEnd('?', ' ', '.')))
            return Direct(device.notOnline, search)
        }
        val now = ZonedDateTime.now()
        if (ASKS_TIME.matches(t)) return Direct("Saat " + now.format(DateTimeFormatter.ofPattern("HH:mm", TR)) + ".")
        if (ASKS_DATE.matches(t)) return Direct("Bugün " + now.format(DateTimeFormatter.ofPattern("d MMMM yyyy, EEEE", TR)) + ".")
        if (wanted == null) return null
        if (named != null) {
            val name = openApp(named.id) ?: return Direct("${named.name} açılamadı.")
            opened += name
            return Direct("$name açıldı.")
        }
        return if (wanted.properName) Direct(notInstalled(wanted.shown, apps)) else null
    }

    private fun remember(kind: TiniDevice.Look, run: () -> String?): Int = synchronized(undos) {
        undos += Undo(++changeCount, kind, run)
        if (undos.size > MAX_UNDOS) undos.removeFirst()
        changeCount
    }

    /** Goes back to before [change]; later changes of the same look go with it. */
    private fun undo(change: Int?): ControlResult = synchronized(undos) {
        val u = if (change == null) undos.lastOrNull() else undos.firstOrNull { it.change == change }
        if (u == null) return ControlResult(if (change == null) "Geri alabileceğim bir değişiklik yok." else "Bunu zaten geri aldım.")
        undos.removeAll { it.kind == u.kind && it.change >= u.change }
        val left = u.run()
        ControlResult(if (left == null) "Geri aldım, eskisi gibi." else "Geri aldım. $left")
    }

    /** Runs [command]; null when the device cannot. A failure inside it becomes an answer, not a crash. */
    fun runCommand(command: DeviceCommand): ControlResult? = try {
        if (command is DeviceCommand.UndoLook) undo(command.change) else controls?.run(command)
    } catch (e: RuntimeException) {
        ControlResult("Bunu yaparken bir sorun çıktı. Biraz sonra yeniden dene.")
    }

    private fun ownAnswer(text: String): ControlResult? = try {
        controls?.answer(text)
    } catch (e: RuntimeException) {
        null
    }

    private fun notInstalled(wanted: String, apps: List<AiApp>): String {
        val close = closeNames(wanted, apps)
        return "${device.here} $wanted adında bir uygulama yok." +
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
        kind: TiniDevice.Look,
        customizer: AiCustomizer,
        offered: Set<String>,
        turn: Turn,
    ): String {
        // What the user plainly said wins over the model's guess at it.
        val said = device.choices(kind, userText).filterKeys { it in offered }
        val sent = input.orEmpty().filterKeys { it in offered }
        val wanted = (sent + said).let { if (kind == TiniDevice.Look.LOCK) device.checkLock(it, userText) else it }
        val outcome = if (wanted.isEmpty()) {
            AiToolOutcome(false, "")
        } else {
            try {
                customizer.apply(wanted)
            } catch (e: RuntimeException) {
                AiToolOutcome(false, "")
            }
        }
        val summary = outcome.summary
        return when {
            outcome.ok && summary != null -> {
                turn.changes += summary
                turn.offer = outcome.undo?.let { Offer("Geri al", DeviceCommand.UndoLook(remember(kind, it))) }
                val what = summary.substringAfter(": ")
                (if (kind == TiniDevice.Look.LOCK) device.lockChanged(what) else device.lookChanged(what)) + outcome.note?.let { " $it" }.orEmpty()
            }
            outcome.ok -> if (kind == TiniDevice.Look.LOCK) device.lockSame else device.lookSame
            else -> "Bunu değiştiremedim. Ne istediğini biraz daha açık yazar mısın?"
        }
    }

    /** Settings the tools of one request offer; [TiniDevice.offered] picks them. */
    internal fun toolsFor(options: Map<String, Map<String, Any>>, kind: TiniDevice.Look = TiniDevice.Look.LOCK): JsonArray = buildJsonArray {
        add(openAppTool)
        if (options.isNotEmpty()) {
            val text = if (kind == TiniDevice.Look.LOCK) LOCK_TOOL_TEXT else device.lookToolText
            add(
                tool(
                    toolName(kind),
                    "$text Yalnızca değiştirmek istediğin alanları gönder; gönderilmeyenler olduğu gibi kalır.",
                    buildJsonObject {
                        put("type", "object")
                        put("properties", JsonObject(options.mapValues { (_, schema) -> toJson(schema) }))
                    },
                ),
            )
        }
    }

    private val openAppTool: JsonObject = tool(
        OPEN_APP,
        device.openAppText,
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

    companion object {
        private const val MAX_UNDOS = 20
        private val UNDO = Regex("(hayir |yok |tini )*((bunu|son degisikligi|degisikligi|yaptigini) )?(geri al(sana|ir misin)?|eski haline (getir|dondur))( lutfen)?")

        const val OPEN_APP = "open_app"
        const val CUSTOMIZE_LOCK = "customize_lock_screen"
        private const val LOCK_TOOL_TEXT = "Kilit ekranının görünümünü değiştirir ve kaydeder."
        const val STATUS_WAKING = "Tini uyanıyor…"
        private const val MAX_TOKENS = 350
        private const val MAX_CALLS = 3
        private const val MAX_USER_CHARS = 2_000
        /** Roughly 2 500 tokens of history, leaving room in the 4 096 context for tools and the answer. */
        private const val MAX_HISTORY_CHARS = 7_000
        /** A slow device may need minutes to read the first prompt. */
        private const val READ_TIMEOUT_MS = 300_000

        private val JSON = Json { ignoreUnknownKeys = true }
        private val TR = Words.TR

        private val CURRENT = Regex(
            "\\b(hava (durumu|nasil|kac)|havalar nasil|yagmur (yagacak|yagiyor|var)|kar yag(acak|iyor)|kac derece|" +
                "(dolar|euro|sterlin|altin|bitcoin|gram altin|borsa) (ne kadar|kac|kuru|fiyat|ne oldu)|doviz|" +
                "(son dakika|guncel) |haberler(de| ne|i oku)|mac (kac|sonuc|ne zaman|skor)|puan durumu)",
        )
        /** Things no command covers. What the device can do is caught by [Commands] before this. */
        private val IMPOSSIBLE = Regex(
            "\\b(alarm(i|imi)? (kur|ayarla|ekle)|\\w+ alarm (kur|ayarla)|hatirlatici (kur|ekle)|bana hatirlat|zamanlayici (kur|baslat)|" +
                "mesaj (at|gonder|yaz)|sms (at|gonder)|(e posta|mail|eposta) (at|gonder|yaz)|telefon et|" +
                "(wifi|wi fi|bluetooth|mobil veri)\\w*( i| yi| u)? (ac|kapat)|parlaklig\\w* (ac|kis|artir|azalt))",
        )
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

        private fun message(role: String, content: String) = buildJsonObject {
            put("role", role)
            put("content", content)
        }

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

        internal fun fold(s: String): String = Words.fold(s)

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
