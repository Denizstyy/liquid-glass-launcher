package com.liquidglass.desktop.ai

import com.anthropic.client.AnthropicClient
import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.core.JsonValue
import com.anthropic.errors.AnthropicIoException
import com.anthropic.errors.AnthropicServiceException
import com.anthropic.errors.BadRequestException
import com.anthropic.errors.InternalServerException
import com.anthropic.errors.NotFoundException
import com.anthropic.errors.NoCredentialsException
import com.anthropic.errors.OverloadedException
import com.anthropic.errors.PaymentRequiredException
import com.anthropic.errors.PermissionDeniedException
import com.anthropic.errors.RateLimitException
import com.anthropic.errors.UnauthorizedException
import com.anthropic.helpers.BetaMessageAccumulator
import com.anthropic.models.beta.AnthropicBeta
import com.anthropic.core.RequestOptions
import com.anthropic.models.beta.messages.BetaCacheControlEphemeral
import com.anthropic.models.models.ModelRetrieveParams
import com.anthropic.models.beta.messages.BetaContentBlock
import com.anthropic.models.beta.messages.BetaContentBlockParam
import com.anthropic.models.beta.messages.BetaMessage
import com.anthropic.models.beta.messages.BetaMessageParam
import com.anthropic.models.beta.messages.BetaOutputConfig
import com.anthropic.models.beta.messages.BetaStopReason
import com.anthropic.models.beta.messages.BetaTextBlockParam
import com.anthropic.models.beta.messages.BetaTool
import com.anthropic.models.beta.messages.BetaToolResultBlockParam
import com.anthropic.models.beta.messages.MessageCreateParams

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
    data class Failure(val message: String, val keyProblem: Boolean = false) : AiReply
    data object Cancelled : AiReply
}

/**
 * Claude-backed assistant shared by the Linux and Android launchers.
 *
 * One instance holds one conversation. [send] is blocking (streams over HTTP) and must run off the
 * UI thread; it is not reentrant, callers serialize turns. Messages go back to the API exactly as
 * they came out (thinking and fallback blocks included) so the conversation stays valid.
 */
/**
 * What the engine found out about an API key: the model it may use and the optional features its
 * account accepts. Kept across restarts so a key is probed only once.
 */
data class AiTuning(val model: String, val fallbacks: Boolean, val fast: Boolean) {
    fun encode(): String = "$model|$fallbacks|$fast"

    companion object {
        fun decode(text: String?): AiTuning? {
            val parts = text?.split('|')?.takeIf { it.size == 3 } ?: return null
            val fallbacks = parts[1].toBooleanStrictOrNull() ?: return null
            val fast = parts[2].toBooleanStrictOrNull() ?: return null
            return AiTuning(parts[0], fallbacks, fast)
        }
    }
}

class AiEngine(
    private val platform: String,
    private val clientFactory: (apiKey: String?) -> AnthropicClient = ::defaultClient,
    /** Reads the saved [AiTuning.encode] text; called once, off the UI thread. */
    private val loadTuning: () -> String? = { null },
    /** Saves [AiTuning.encode] text whenever the engine learns something new about the key. */
    private val saveTuning: (String) -> Unit = {},
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val history = ArrayList<BetaMessageParam>()
    /** Index into [MODELS]; moves on when the key has no access to a model. */
    private var modelIndex = 0
    /** Off once the account turns out not to accept server-side fallbacks. */
    private var useFallbacks = true
    /** Off once the account turns out not to accept fast mode. */
    private var useFast = true
    private var restored = false
    private var client: AnthropicClient? = null
    private var clientKey: String? = null
    /** Whether [warmUp] already prepared the current client, model and connection. */
    private var warmed = false
    @Volatile private var lastNetworkAt = 0L

    /** User setting: ask for Claude's fast output mode where the model offers it. */
    @Volatile var fastMode: Boolean = true

    val isEmpty: Boolean get() = history.isEmpty()

    /** Starts a new conversation. */
    @Synchronized
    fun reset() {
        history.clear()
    }

    /** Drops the HTTP client, e.g. after the key changed. */
    @Synchronized
    fun close() {
        client?.close()
        client = null
        clientKey = null
        warmed = false
    }

    /** The model questions currently go to. */
    @Synchronized
    fun currentModel(): String {
        ensureRestored()
        return MODELS[modelIndex]
    }

    /**
     * Prepares what the first question needs, once per key: the HTTP client, the SDK's JSON
     * machinery, the tools, a TLS connection, and which model the key may use (remembered across
     * restarts). Later calls only reopen the connection when it has been idle long enough to be
     * closed. Never throws; returns false when it could not reach the API (the question will then
     * report why). Safe from any background thread, and concurrent with nothing but itself.
     */
    fun warmUp(apiKey: String?): Boolean {
        val c: AnthropicClient
        var model: String
        synchronized(this) {
            ensureRestored()
            c = try {
                clientFor(apiKey)
            } catch (e: RuntimeException) {
                return false
            }
            if (warmed && clock() - lastNetworkAt < CONNECTION_IDLE_MS) return true
            OPEN_APP_TOOL.name()
            model = MODELS[modelIndex]
        }
        while (true) {
            try {
                c.models().retrieve(model, ModelRetrieveParams.none(), RequestOptions.builder().timeout(WARM_UP_TIMEOUT).build())
                break
            } catch (e: NotFoundException) {
                val next = synchronized(this) {
                    if (MODELS[modelIndex] == model && modelIndex < MODELS.lastIndex) {
                        modelIndex++
                        remember()
                    }
                    MODELS[modelIndex]
                }
                if (next == model) return false
                model = next
            } catch (e: RuntimeException) {
                return false
            }
        }
        synchronized(this) {
            if (client === c) {
                warmed = true
                lastNetworkAt = clock()
            }
        }
        return true
    }

    private fun ensureRestored() {
        if (restored) return
        restored = true
        val saved = try {
            AiTuning.decode(loadTuning())
        } catch (e: RuntimeException) {
            null
        } ?: return
        val index = MODELS.indexOf(saved.model)
        if (index >= 0) modelIndex = index
        useFallbacks = saved.fallbacks
        useFast = saved.fast
    }

    private fun remember() {
        try {
            saveTuning(AiTuning(MODELS[modelIndex], useFallbacks, useFast).encode())
        } catch (e: RuntimeException) {
            // Not saved: the next start probes the key again, nothing worse.
        }
    }

    /**
     * Runs one user turn. [onText] receives the full assistant text of this turn so far, each time
     * it grows. [openApp] launches an app by id and returns its display name, or null when the
     * id is unknown or the launch failed. [lockScreen], when given, lets the assistant change the
     * lock screen look, [desktop] the launcher's own look and wallpaper. [isActive] is polled while streaming; returning false stops the turn and
     * leaves the conversation as it was before it.
     */
    @Synchronized
    fun send(
        apiKey: String?,
        userText: String,
        apps: List<AiApp>,
        onText: (String) -> Unit,
        openApp: (String) -> String?,
        isActive: () -> Boolean,
        lockScreen: AiLockScreen? = null,
        desktop: AiLockScreen? = null,
    ): AiReply {
        val text = userText.trim().take(MAX_USER_CHARS)
        if (text.isEmpty()) return AiReply.Cancelled
        ensureRestored()
        val checkpoint = history.size
        history += BetaMessageParam.ofUser(text)

        val c = try {
            clientFor(apiKey)
        } catch (e: NoCredentialsException) {
            rollback(checkpoint)
            return AiReply.Failure(NO_KEY_MESSAGE, keyProblem = true)
        }

        val system = systemBlocks(apps, lockScreen, desktop)
        val lockTool = lockScreen?.let(::lockToolFor)
        val desktopTool = desktop?.let(::desktopToolFor)
        val shown = StringBuilder()
        val opened = ArrayList<String>()
        val changes = ArrayList<String>()
        try {
            var rounds = 0
            // Moves this turn to the next model while the current one is overloaded.
            var overloadShift = 0
            // Fast mode has its own rate limit; when it is used up this turn goes at standard speed.
            var fastLimited = false
            while (rounds < MAX_ROUNDS) {
                if (!isActive()) {
                    rollback(checkpoint)
                    return AiReply.Cancelled
                }
                val model = MODELS[(modelIndex + overloadShift).coerceAtMost(MODELS.lastIndex)]
                val fallbacks = useFallbacks && model in FALLBACK_MODELS
                val fast = fastMode && useFast && !fastLimited && model in FAST_MODELS
                val params = MessageCreateParams.builder()
                    .model(model)
                    .maxTokens(MAX_TOKENS)
                    .outputConfig(BetaOutputConfig.builder().effort(BetaOutputConfig.Effort.LOW).build())
                    .systemOfBetaTextBlockParams(system)
                    .addTool(OPEN_APP_TOOL)
                    .apply { if (lockTool != null) addTool(lockTool) }
                    .apply { if (desktopTool != null) addTool(desktopTool) }
                    .messages(history.toList())
                    // Caches the conversation so far; the system prompt and tools carry their own breakpoint.
                    .cacheControl(BetaCacheControlEphemeral.builder().build())
                    .apply { if (fast) speed(MessageCreateParams.Speed.FAST) }
                    .apply {
                        // Refusals are retried server-side on the model Anthropic recommends for them.
                        if (fallbacks) {
                            fallbacksDefault()
                            addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01)
                        }
                    }
                    .build()

                val prefix = shown.toString()
                val streamed = StringBuilder()
                val accumulator = BetaMessageAccumulator.create()
                try {
                    c.beta().messages().createStreaming(params).use { stream ->
                        val events = stream.stream().iterator()
                        while (events.hasNext()) {
                            if (!isActive()) {
                                rollback(checkpoint)
                                return AiReply.Cancelled
                            }
                            val event = events.next()
                            accumulator.accumulate(event)
                            event.contentBlockDelta().flatMap { it.delta().text() }.ifPresent { delta ->
                                streamed.append(delta.text())
                                onText(joinParagraphs(prefix, streamed.toString()))
                            }
                        }
                    }
                } catch (e: BadRequestException) {
                    // Not every account has fast mode or the fallback beta; the request without them is valid.
                    if (fast && mentionsAny(e, "speed", "fast")) {
                        useFast = false
                        remember()
                        onText(prefix)
                        continue
                    }
                    if (fallbacks && mentionsAny(e, "fallback", "beta")) {
                        useFallbacks = false
                        remember()
                        onText(prefix)
                        continue
                    }
                    throw e
                } catch (e: RateLimitException) {
                    if (fast) {
                        fastLimited = true
                        onText(prefix)
                        continue
                    }
                    throw e
                } catch (e: NotFoundException) {
                    if (modelIndex < MODELS.lastIndex) {
                        modelIndex++
                        remember()
                        onText(prefix)
                        continue
                    }
                    throw e
                } catch (e: OverloadedException) {
                    if (modelIndex + overloadShift < MODELS.lastIndex) {
                        overloadShift++
                        onText(prefix)
                        continue
                    }
                    throw e
                }
                rounds++
                lastNetworkAt = clock()
                val message = accumulator.message()
                val stop = message.stopReason().orElse(null)

                if (stop == BetaStopReason.REFUSAL) {
                    // The whole fallback chain declined; partial output is discarded.
                    rollback(checkpoint)
                    return AiReply.Failure("Bu isteğe yanıt veremiyorum. Farklı bir şekilde sormayı deneyin.")
                }

                history += echoable(message)
                val turnText = finalText(message)
                if (turnText.isNotBlank()) {
                    shown.setLength(0)
                    shown.append(joinParagraphs(prefix, turnText))
                    onText(shown.toString())
                }

                when (stop) {
                    BetaStopReason.TOOL_USE -> {
                        val results = runTools(message, apps, openApp, opened, lockScreen, changes, desktop)
                        history += BetaMessageParam.ofUserOfContentBlockParams(results)
                    }
                    BetaStopReason.PAUSE_TURN -> Unit // Server paused a long turn; sending it back resumes it.
                    BetaStopReason.MAX_TOKENS -> return AiReply.Answer(shown.toString(), opened, truncated = true, changes = changes)
                    else -> return AiReply.Answer(shown.toString(), opened, truncated = false, changes = changes)
                }
            }
            return AiReply.Answer(shown.toString(), opened, truncated = true, changes = changes)
        } catch (e: UnauthorizedException) {
            rollback(checkpoint)
            return AiReply.Failure("API anahtarı geçersiz. Ayarlardan yeni bir anahtar girin.", keyProblem = true)
        } catch (e: PermissionDeniedException) {
            rollback(checkpoint)
            return AiReply.Failure("Bu API anahtarının Claude'u kullanma izni yok." + detail(e), keyProblem = true)
        } catch (e: PaymentRequiredException) {
            rollback(checkpoint)
            return AiReply.Failure(NO_CREDIT_MESSAGE)
        } catch (e: RateLimitException) {
            rollback(checkpoint)
            return AiReply.Failure("Çok fazla istek gönderildi. Biraz bekleyip tekrar deneyin.")
        } catch (e: OverloadedException) {
            rollback(checkpoint)
            return AiReply.Failure("Claude şu an çok yoğun. Birkaç saniye sonra tekrar deneyin.")
        } catch (e: InternalServerException) {
            rollback(checkpoint)
            return AiReply.Failure("Claude sunucusunda bir hata oluştu. Tekrar deneyin.")
        } catch (e: BadRequestException) {
            if (mentionsAny(e, "credit balance", "billing", "purchase credits")) {
                rollback(checkpoint)
                return AiReply.Failure(NO_CREDIT_MESSAGE)
            }
            // Most likely a conversation the API no longer accepts; start over rather than loop.
            history.clear()
            return AiReply.Failure("İstek reddedildi, sohbet sıfırlandı. Lütfen tekrar sorun." + detail(e))
        } catch (e: NotFoundException) {
            rollback(checkpoint)
            return AiReply.Failure("Bu API anahtarıyla Claude modellerine erişilemiyor." + detail(e), keyProblem = true)
        } catch (e: AnthropicServiceException) {
            rollback(checkpoint)
            return AiReply.Failure("Claude hata döndürdü (${e.statusCode()})." + detail(e) + " Tekrar deneyin.")
        } catch (e: NoCredentialsException) {
            rollback(checkpoint)
            return AiReply.Failure(NO_KEY_MESSAGE, keyProblem = true)
        } catch (e: AnthropicIoException) {
            rollback(checkpoint)
            return if (isActive()) AiReply.Failure("Claude'a bağlanılamadı. İnternet bağlantınızı kontrol edin.") else AiReply.Cancelled
        } catch (e: RuntimeException) {
            // A response the SDK could not read, or any other surprise: report it instead of crashing the launcher.
            rollback(checkpoint)
            return AiReply.Failure("Claude'un yanıtı işlenemedi (${e.javaClass.simpleName}). Tekrar deneyin.")
        }
    }

    private fun rollback(size: Int) {
        while (history.size > size) history.removeAt(history.size - 1)
    }

    private fun clientFor(apiKey: String?): AnthropicClient {
        val key = apiKey?.trim()?.takeIf { it.isNotEmpty() }
        client?.let { if (clientKey == key) return it }
        client?.close()
        warmed = false
        return clientFactory(key).also {
            client = it
            clientKey = key
        }
    }

    /** The tool for one platform's options; rebuilt only if a different [AiLockScreen] is passed. */
    private fun lockToolFor(lock: AiLockScreen): BetaTool {
        val cached = lockTool
        if (cached != null && cached.first === lock) return cached.second
        return buildLockTool(lock.options).also { lockTool = lock to it }
    }

    private var lockTool: Pair<AiLockScreen, BetaTool>? = null

    private fun desktopToolFor(desktop: AiLockScreen): BetaTool {
        val cached = desktopTool
        if (cached != null && cached.first === desktop) return cached.second
        return buildDesktopTool(desktop.options).also { desktopTool = desktop to it }
    }

    private var desktopTool: Pair<AiLockScreen, BetaTool>? = null

    private fun systemBlocks(apps: List<AiApp>, lockScreen: AiLockScreen?, desktop: AiLockScreen? = null): List<BetaTextBlockParam> {
        val catalog = apps.asSequence()
            .take(MAX_APPS)
            .joinToString("\n") { app ->
                val desc = app.description?.replace('\n', ' ')?.take(80)
                if (desc.isNullOrBlank()) "${app.id} | ${app.name}" else "${app.id} | ${app.name} | $desc"
            }
        // Joined after trimIndent: an interpolated multi-line catalog would stop it trimming anything.
        val rules = """
            Sen Liquid Glass Launcher'ın içindeki yardımcı asistansın; kullanıcı seni $platform üzerindeki başlatıcının arama alanından açar.
            Kullanıcıyla onun dilinde, çoğunlukla Türkçe konuş. Yanıtların kısa ve doğrudan olsun: birkaç cümle, gerekirse kısa bir liste. Başlık ve tablo kullanma.
            Kullanıcı bir uygulamayı açmak, bir iş için uygulama bulmak ya da "şunu aç" gibi bir şey istediğinde open_app aracıyla aşağıdaki listeden en uygun uygulamayı aç ve ne açtığını tek cümleyle söyle.
            Listede uygun uygulama yoksa bunu söyle ve kurulabilecek bir uygulama öner; liste dışında bir kimlik uydurma.
        """.trimIndent()
        val can = listOfNotNull("uygulama açmak", "masaüstünü özelleştirmek".takeIf { desktop != null }, "kilit ekranını düzenlemek".takeIf { lockScreen != null })
        val limits = listOfNotNull(
            LOCK_PROMPT.takeIf { lockScreen != null },
            DESKTOP_PROMPT.takeIf { desktop != null },
            can.joinToString(", ").replaceFirstChar { it.uppercase() } + " dışında cihazda işlem yapamazsın (dosya, diğer ayarlar, mesaj, alarm).",
        ).joinToString("\n")
        val stable = rules + "\n" + limits +
            " Bunlar istendiğinde kullanıcıya nasıl yapacağını kısaca anlat.\n" +
            "Güncel bilgiye (hava durumu, haberler, kurlar) erişimin yok; böyle bir soruda bunu açıkça söyle.\n\n" +
            "Kurulu uygulamalar (kimlik | ad | açıklama):\n" + catalog
        val now = java.time.ZonedDateTime.now()
        val volatile = buildString {
            append("Şu anki tarih ve saat: ")
            append(now.format(java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy EEEE, HH:mm", java.util.Locale.forLanguageTag("tr"))))
            if (lockScreen != null) {
                val current = try {
                    lockScreen.current()
                } catch (e: RuntimeException) {
                    "okunamadı"
                }
                append("\nKilit ekranının şu anki ayarları: ").append(current)
            }
            if (desktop != null) {
                val current = try {
                    desktop.current()
                } catch (e: RuntimeException) {
                    "okunamadı"
                }
                append("\nMasaüstünün şu anki ayarları: ").append(current)
            }
        }
        return listOf(
            BetaTextBlockParam.builder().text(stable).cacheControl(BetaCacheControlEphemeral.builder().build()).build(),
            BetaTextBlockParam.builder().text(volatile).build(),
        )
    }

    private fun runTools(
        message: BetaMessage,
        apps: List<AiApp>,
        openApp: (String) -> String?,
        opened: MutableList<String>,
        lockScreen: AiLockScreen?,
        changes: MutableList<String>,
        desktop: AiLockScreen? = null,
    ): List<BetaContentBlockParam> {
        val known = apps.associateBy { it.id }
        return afterLastFallback(message.content()).mapNotNull { block -> block.toolUse().orElse(null) }.map { call ->
            val target = when (call.name()) {
                CUSTOMIZE_LOCK -> lockScreen
                CUSTOMIZE_DESKTOP -> desktop
                else -> null
            }
            val result = if (target != null) {
                val input = readInput(call._input())
                val outcome = when {
                    input == null -> AiToolOutcome(false, "Girdi okunamadı; değiştirmek istediğin alanları bir nesne olarak gönder.")
                    input.isEmpty() -> AiToolOutcome(false, "Hiçbir alan gönderilmedi. Değiştirmek istediğin en az bir alanı gönder.")
                    else -> try {
                        target.apply(input)
                    } catch (e: RuntimeException) {
                        AiToolOutcome(false, "Ayarlar kaydedilemedi.")
                    }
                }
                if (outcome.ok) outcome.summary?.let { changes += it }
                BetaToolResultBlockParam.builder().toolUseId(call.id()).content(outcome.text).isError(!outcome.ok).build()
            } else if (call.name() != OPEN_APP) {
                BetaToolResultBlockParam.builder().toolUseId(call.id()).content("Bilinmeyen araç: ${call.name()}").isError(true).build()
            } else {
                val id = readAppId(call._input())
                when {
                    id == null -> BetaToolResultBlockParam.builder().toolUseId(call.id())
                        .content("app_id eksik ya da metin değil").isError(true).build()
                    id !in known -> BetaToolResultBlockParam.builder().toolUseId(call.id())
                        .content("'$id' kurulu uygulamalar listesinde yok. Listeden bir kimlik seç ya da kullanıcıya uygun uygulama olmadığını söyle.").isError(true).build()
                    else -> {
                        val name = openApp(id)
                        if (name != null) {
                            opened += name
                            BetaToolResultBlockParam.builder().toolUseId(call.id()).content("$name açıldı.").build()
                        } else {
                            BetaToolResultBlockParam.builder().toolUseId(call.id())
                                .content("${known.getValue(id).name} açılamadı.").isError(true).build()
                        }
                    }
                }
            }
            BetaContentBlockParam.ofToolResult(result)
        }
    }

    companion object {
        /** Tried in order; a key without access to one moves on to the next. */
        val MODELS = listOf("claude-opus-5-5", "claude-sonnet-5-5", "claude-haiku-5-5")
        val MODEL = MODELS.first()
        /** Models that take the server-side refusal fallback. */
        private val FALLBACK_MODELS = setOf("claude-opus-5-5", "claude-sonnet-5-5")
        /** Models that offer fast output mode on the Claude API. */
        private val FAST_MODELS = setOf("claude-opus-5-5")
        /** OkHttp drops idle connections after five minutes; reopen a little before that. */
        private const val CONNECTION_IDLE_MS = 4 * 60_000L
        private val WARM_UP_TIMEOUT: java.time.Duration = java.time.Duration.ofSeconds(15)
        const val NO_CREDIT_MESSAGE =
            "Anthropic hesabınızda kredi yok. console.anthropic.com › Plans & Billing bölümünden kredi yükleyin, sonra tekrar deneyin."
        const val OPEN_APP = "open_app"
        const val CUSTOMIZE_LOCK = "customize_lock_screen"
        const val CUSTOMIZE_DESKTOP = "customize_desktop"

        private const val LOCK_PROMPT =
            "Kullanıcı kilit ekranının görünümünü değiştirmek istediğinde (saat, renk, yazı, gösterilen öğeler, bir tema ya da ruh hali) " +
                "customize_lock_screen aracını kullan. Yalnızca değişecek alanları gönder. Bir tema tarif edilirse (ör. gün batımı, sade, neon) " +
                "uygun değerleri sen seç. Sonra neyi değiştirdiğini tek cümleyle söyle."
        private const val DESKTOP_PROMPT =
            "Kullanıcı masaüstünün, başlatıcının ya da duvar kâğıdının görünümünü değiştirmek istediğinde (tema, cam, simgeler, ızgara, animasyon, renkler) " +
                "customize_desktop aracını kullan. Bir tema ya da ruh hali tarif edilirse uygun değerleri ve duvar kâğıdı renklerini sen seç. " +
                "Kilit ekranı için customize_lock_screen'i kullan. Sonra neyi değiştirdiğini tek cümleyle söyle."
        const val NO_KEY_MESSAGE = "Yapay zeka için bir Anthropic API anahtarı gerekiyor. Anahtarınızı asistan panelinden ya da ayarlardan girin."
        private const val MAX_TOKENS = 16_000L
        private const val MAX_ROUNDS = 6
        private const val MAX_APPS = 600
        private const val MAX_USER_CHARS = 4_000

        private fun defaultClient(apiKey: String?): AnthropicClient =
            if (apiKey != null) {
                AnthropicOkHttpClient.builder().apiKey(apiKey).build()
            } else {
                // No key stored: fall back to ANTHROPIC_API_KEY or an `ant auth login` profile.
                AnthropicOkHttpClient.fromEnv()
            }

        // Built on first use: creating it loads the SDK and Jackson, which takes about half a
        // second on a cold JVM and must not happen while the launcher starts.
        private val OPEN_APP_TOOL: BetaTool by lazy {
            BetaTool.builder()
            .name(OPEN_APP)
            .description(
                "Kullanıcının cihazında kurulu bir uygulamayı açar. app_id, sistem isteminde verilen listedeki kimliklerden biri olmalı. " +
                    "Yalnızca kullanıcı bir uygulamayı açmak istediğinde ya da isteği açıkça bir uygulama gerektirdiğinde kullan.",
            )
            .inputSchema(
                BetaTool.InputSchema.builder()
                    .properties(
                        BetaTool.InputSchema.Properties.builder()
                            .putAdditionalProperty(
                                "app_id",
                                JsonValue.from(mapOf("type" to "string", "description" to "Listeden uygulama kimliği")),
                            )
                            .build(),
                    )
                    .required(listOf("app_id"))
                    .putAdditionalProperty("additionalProperties", JsonValue.from(false))
                    .build(),
            )
            .strict(true)
            .build()
        }

        /** The API's own error text, e.g. "model: not found". */
        internal fun apiMessage(e: AnthropicServiceException): String? {
            val fromBody = try {
                @Suppress("UNCHECKED_CAST")
                val body = e.body().convert(Map::class.java) as? Map<String, Any?>
                (body?.get("error") as? Map<*, *>)?.get("message") as? String
            } catch (x: RuntimeException) {
                null
            }
            return (fromBody ?: e.message)?.replace(Regex("\\s+"), " ")?.trim()?.takeIf { it.isNotEmpty() }
        }

        private fun mentionsAny(e: AnthropicServiceException, vararg words: String): Boolean {
            val text = (apiMessage(e).orEmpty() + " " + e.message.orEmpty()).lowercase()
            return words.any { it in text }
        }

        private fun detail(e: AnthropicServiceException): String =
            apiMessage(e)?.let { " (Ayrıntı: ${it.take(160)})" }.orEmpty()

        /** Reads app_id from a tool input; null when the input is cut off, malformed or not a string. */
        internal fun readAppId(input: JsonValue): String? =
            (readInput(input)?.get("app_id") as? String)?.trim()?.takeIf { it.isNotEmpty() }

        /** A tool input as a map; null when it is cut off or not an object. */
        internal fun readInput(input: JsonValue): Map<String, Any?>? {
            @Suppress("UNCHECKED_CAST")
            return try {
                input.convert(Map::class.java) as? Map<String, Any?>
            } catch (e: RuntimeException) {
                null
            }
        }

        /** customize_desktop with the launcher's look options; none of them is required. */
        internal fun buildDesktopTool(options: Map<String, Map<String, Any>>): BetaTool {
            val properties = BetaTool.InputSchema.Properties.builder()
            options.forEach { (name, schema) -> properties.putAdditionalProperty(name, JsonValue.from(schema)) }
            return BetaTool.builder()
                .name(CUSTOMIZE_DESKTOP)
                .description(
                    "Başlatıcının masaüstü görünümünü (tema, cam, simgeler, ızgara, animasyon) ve duvar kâğıdını değiştirir, kaydeder ve hemen uygular. " +
                        "Yalnızca değiştirmek istediğin alanları gönder; gönderilmeyen alanlar olduğu gibi kalır. Şu anki değerler sistem isteminde yazar.",
                )
                .inputSchema(
                    BetaTool.InputSchema.builder()
                        .properties(properties.build())
                        .putAdditionalProperty("additionalProperties", JsonValue.from(false))
                        .build(),
                )
                .strict(true)
                .build()
        }

        /** customize_lock_screen with the platform's options; none of them is required. */
        internal fun buildLockTool(options: Map<String, Map<String, Any>>): BetaTool {
            val properties = BetaTool.InputSchema.Properties.builder()
            options.forEach { (name, schema) -> properties.putAdditionalProperty(name, JsonValue.from(schema)) }
            return BetaTool.builder()
                .name(CUSTOMIZE_LOCK)
                .description(
                    "Kilit ekranının görünümünü değiştirir ve kaydeder. Yalnızca değiştirmek istediğin alanları gönder; " +
                        "gönderilmeyen alanlar olduğu gibi kalır. Şu anki değerler sistem isteminde yazar.",
                )
                .inputSchema(
                    BetaTool.InputSchema.builder()
                        .properties(properties.build())
                        .putAdditionalProperty("additionalProperties", JsonValue.from(false))
                        .build(),
                )
                .strict(true)
                .build()
        }

        /** Blocks the model still stands behind: everything after the last fallback boundary. */
        internal fun afterLastFallback(content: List<BetaContentBlock>): List<BetaContentBlock> {
            val last = content.indexOfLast { it.isFallback() }
            return if (last < 0) content else content.subList(last + 1, content.size)
        }

        /** Text of the final model's answer this round (text after the last fallback boundary). */
        internal fun finalText(message: BetaMessage): String =
            afterLastFallback(message.content()).mapNotNull { it.text().orElse(null)?.text() }.joinToString("").trim()

        /**
         * The assistant message as it must be sent back. After a mid-output fallback, thinking and
         * tool-use blocks before the last fallback boundary are omitted; the boundary itself stays.
         */
        internal fun echoable(message: BetaMessage): BetaMessageParam {
            val content = message.content()
            val last = content.indexOfLast { it.isFallback() }
            if (last < 0) return message.toParam()
            val kept = content.filterIndexed { i, block ->
                i >= last || !(block.isThinking() || block.isRedactedThinking() || block.isToolUse() || block.isServerToolUse())
            }
            return BetaMessageParam.ofAssistantOfContentBlockParams(kept.map { it.toParam() })
        }

        internal fun joinParagraphs(a: String, b: String): String = when {
            a.isBlank() -> b.trimStart()
            b.isBlank() -> a
            else -> a.trimEnd() + "\n\n" + b.trimStart()
        }
    }
}
