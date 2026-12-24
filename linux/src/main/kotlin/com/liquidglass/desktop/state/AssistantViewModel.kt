package com.liquidglass.desktop.state

import androidx.compose.runtime.Immutable
import com.liquidglass.desktop.ai.AiApp
import com.liquidglass.desktop.ai.AiEngine
import com.liquidglass.desktop.ai.AiKeySource
import com.liquidglass.desktop.ai.AiKeyStore
import com.liquidglass.desktop.ai.AiLockScreen
import com.liquidglass.desktop.ai.AiReply
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicLong

@Immutable
data class ChatMessage(
    val id: Long,
    val fromUser: Boolean,
    val text: String,
    val opened: List<String> = emptyList(),
    /** Settings the assistant changed this turn, e.g. "Kilit ekranı: saat rengi". */
    val changes: List<String> = emptyList(),
    val error: Boolean = false,
    val streaming: Boolean = false,
    val note: String? = null,
)

@Immutable
data class AssistantUiState(
    val open: Boolean = false,
    val messages: List<ChatMessage> = emptyList(),
    val busy: Boolean = false,
    val keySource: AiKeySource = AiKeySource.NONE,
    val keyFormOpen: Boolean = false,
    val keyError: String? = null,
    /** Bumped whenever the input should take focus. */
    val focusTick: Int = 0,
) {
    val ready: Boolean get() = keySource != AiKeySource.NONE
}

/** Everything the assistant panel can ask for. */
interface AssistantActions {
    fun ask(text: String)
    fun stop()
    fun newChat()
    fun close()
    fun showKeyForm(show: Boolean)
    fun saveKey(key: String)
    fun removeKey()
}

/**
 * Chat with Claude from the launcher. Unidirectional: the panel renders [state] and calls the
 * actions; the engine runs on [io] and reports back through state updates only.
 */
class AssistantViewModel(
    private val scope: CoroutineScope,
    private val keyStore: AiKeyStore,
    private val apps: () -> List<AiApp>,
    /** Launches an app by id from a background thread; returns its name or null on failure. */
    private val openApp: (String) -> String?,
    private val engine: AiEngine = AiEngine(platform = "Linux masaüstü"),
    private val io: CoroutineDispatcher = Dispatchers.IO,
    /** Lock screen options the assistant may change; null where there are none. */
    private val lockScreen: AiLockScreen? = null,
    /** The launcher's own look and wallpaper; null where the assistant may not change them. */
    private val desktop: AiLockScreen? = null,
    /** Reads the "fast answers" setting at the start of each question. */
    private val fastMode: () -> Boolean = { true },
    /** How long after start the engine prepares itself in the background, when a key is set. */
    private val warmUpDelayMs: Long = WARM_UP_DELAY_MS,
) : AssistantActions {
    private val _state = MutableStateFlow(AssistantUiState())
    val state: StateFlow<AssistantUiState> = _state.asStateFlow()

    private val ids = AtomicLong()
    private var job: Job? = null
    /** Turn currently allowed to write to the UI; older turns' callbacks are ignored. */
    private val activeTurn = AtomicLong(-1)
    /** The key, read once from the store and kept until it is changed or removed here. */
    @Volatile private var cachedKey: String? = null
    @Volatile private var keyLoaded = false
    private var warmJob: Job? = null

    fun start() {
        scope.launch {
            val source = withContext(io) { keyStore.source() }
            _state.update { it.copy(keySource = source) }
            if (source != AiKeySource.NONE) {
                delay(warmUpDelayMs)
                warmUp()
            }
        }
    }

    /**
     * Gets the engine ready in the background (client, model check, connection) so the first
     * answer starts sooner. The engine does the work only once per key; repeated calls are cheap.
     */
    fun warmUp() {
        if (!_state.value.ready || warmJob?.isActive == true) return
        warmJob = scope.launch {
            val key = loadKey()
            withContext(io) { engine.warmUp(key) }
        }
    }

    private suspend fun loadKey(): String? {
        if (keyLoaded) return cachedKey
        val key = withContext(io) { keyStore.load() }
        cachedKey = key
        keyLoaded = true
        return key
    }

    private fun forgetKey() {
        cachedKey = null
        keyLoaded = false
    }

    fun open(question: String? = null) {
        _state.update { it.copy(open = true, focusTick = it.focusTick + 1, keyFormOpen = it.keyFormOpen || !it.ready) }
        if (!question.isNullOrBlank()) ask(question) else warmUp()
    }

    override fun close() {
        _state.update { it.copy(open = false, keyFormOpen = false, keyError = null) }
    }

    override fun ask(text: String) {
        val question = text.trim()
        if (question.isEmpty() || _state.value.busy) return
        if (!_state.value.ready) {
            _state.update { it.copy(open = true, keyFormOpen = true) }
            return
        }
        val userMsg = ChatMessage(ids.incrementAndGet(), fromUser = true, text = question)
        val replyId = ids.incrementAndGet()
        activeTurn.set(replyId)
        _state.update {
            it.copy(
                open = true,
                busy = true,
                messages = (it.messages + userMsg + ChatMessage(replyId, fromUser = false, text = "", streaming = true)).takeLast(MAX_MESSAGES),
            )
        }
        job = scope.launch {
            val key = loadKey()
            val catalog = apps()
            engine.fastMode = fastMode()
            val reply = withContext(io) {
                engine.send(
                    apiKey = key,
                    userText = question,
                    apps = catalog,
                    onText = { partial -> if (activeTurn.get() == replyId) updateMessage(replyId) { m -> m.copy(text = partial) } },
                    openApp = openApp,
                    isActive = { activeTurn.get() == replyId },
                    lockScreen = lockScreen,
                    desktop = desktop,
                )
            }
            if (activeTurn.get() != replyId) return@launch
            activeTurn.set(-1)
            when (reply) {
                is AiReply.Answer -> updateMessage(replyId) {
                    it.copy(
                        text = reply.text.ifBlank {
                            when {
                                reply.opened.isNotEmpty() -> "Açıldı."
                                reply.changes.isNotEmpty() -> "Değiştirildi."
                                else -> "(Boş yanıt)"
                            }
                        },
                        opened = reply.opened,
                        changes = reply.changes,
                        streaming = false,
                        note = if (reply.truncated) "Yanıt uzunluk sınırında kesildi." else null,
                    )
                }
                is AiReply.Failure -> {
                    updateMessage(replyId) { it.copy(text = reply.message, error = true, streaming = false) }
                    if (reply.keyProblem) {
                        forgetKey()
                        _state.update { it.copy(keyFormOpen = true) }
                    }
                }
                AiReply.Cancelled -> removeMessage(replyId)
            }
            _state.update { it.copy(busy = false, focusTick = it.focusTick + 1) }
        }
    }

    /** Stops the current answer; the half-written reply is marked as stopped. */
    override fun stop() {
        val turn = activeTurn.getAndSet(-1)
        if (turn < 0) return
        updateMessage(turn) { it.copy(streaming = false, note = "Durduruldu", text = it.text.ifBlank { "…" }) }
        _state.update { it.copy(busy = false) }
    }

    override fun newChat() {
        stop()
        scope.launch { withContext(io) { engine.reset() } }
        _state.update { it.copy(messages = emptyList(), focusTick = it.focusTick + 1) }
    }

    override fun showKeyForm(show: Boolean) {
        _state.update { it.copy(keyFormOpen = show, keyError = null, open = it.open || show) }
    }

    override fun saveKey(key: String) {
        scope.launch {
            val ok = withContext(io) { keyStore.save(key) }
            if (!ok) {
                _state.update { it.copy(keyError = "Bu bir Anthropic API anahtarına benzemiyor (sk-ant- ile başlar).") }
                return@launch
            }
            forgetKey()
            withContext(io) { engine.close() }
            val source = withContext(io) { keyStore.source() }
            _state.update { it.copy(keySource = source, keyFormOpen = false, keyError = null, focusTick = it.focusTick + 1) }
            warmUp()
        }
    }

    override fun removeKey() {
        scope.launch {
            withContext(io) {
                keyStore.clear()
                forgetKey()
                engine.close()
            }
            val source = withContext(io) { keyStore.source() }
            _state.update { it.copy(keySource = source) }
        }
    }

    private fun updateMessage(id: Long, transform: (ChatMessage) -> ChatMessage) {
        _state.update { s -> s.copy(messages = s.messages.map { if (it.id == id) transform(it) else it }) }
    }

    private fun removeMessage(id: Long) {
        _state.update { s -> s.copy(messages = s.messages.filterNot { it.id == id }) }
    }

    companion object {
        const val MAX_MESSAGES = 80
        /** Long enough for the launcher to finish starting before the SDK is loaded. */
        const val WARM_UP_DELAY_MS = 12_000L
    }
}
