package com.liquidglass.launcher.ui.screens.assistant

import androidx.compose.runtime.Immutable
import com.liquidglass.launcher.ai.AiApp
import com.liquidglass.launcher.ai.AiEngine
import com.liquidglass.launcher.ai.AiLockScreen
import com.liquidglass.launcher.ai.AiReply
import com.liquidglass.launcher.ai.ModelSource
import com.liquidglass.launcher.ai.ModelState
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.delay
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
    /** Whether Tini's model is on the phone, being downloaded, or missing. */
    val model: ModelState = ModelState.Missing,
    /** The phone has less memory than the model is comfortable with. */
    val lowMemory: Boolean = false,
    /** A short note while nothing is written yet, e.g. "Tini uyanıyor…". */
    val status: String? = null,
    /** Bumped whenever the input should take focus. */
    val focusTick: Int = 0,
) {
    val ready: Boolean get() = model == ModelState.Ready
}

interface AssistantActions {
    fun ask(text: String)
    fun stop()
    fun newChat()
    fun close()
    fun downloadModel()
    fun cancelDownload()
}

/**
 * Chat with Tini, which runs on the phone (UDF): the sheet renders [state] and calls the actions;
 * the engine runs on [io] and reports back through state updates only. App launches requested by
 * the model go through [openApp], which must be safe to call from a background thread.
 */
class AssistantViewModel(
    private val scope: CoroutineScope,
    private val model: ModelSource,
    private val apps: () -> List<AiApp>,
    private val openApp: (String) -> String?,
    private val onClose: () -> Unit,
    private val engine: AiEngine,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    /** Lock screen options the assistant may change; null where there are none. */
    private val lockScreen: AiLockScreen? = null,
    /** Home screen and wallpaper options the assistant may change; null where there are none. */
    private val phone: AiLockScreen? = null,
    /** The "keep Tini loaded" setting: when on, the model is loaded soon after start. */
    private val keepLoaded: () -> Boolean = { true },
    /** How long after start the model is loaded, so the launcher itself starts first. */
    private val preloadDelayMs: Long = PRELOAD_DELAY_MS,
) : AssistantActions {
    private val _state = MutableStateFlow(AssistantUiState())
    val state: StateFlow<AssistantUiState> = _state.asStateFlow()

    private val ids = AtomicLong()
    private var job: Job? = null
    /** Turn currently allowed to write to the UI; callbacks of older turns are ignored. */
    private val activeTurn = AtomicLong(-1)
    private var warmJob: Job? = null

    fun start() {
        scope.launch {
            val low = withContext(io) { model.lowMemory }
            _state.update { it.copy(lowMemory = low) }
        }
        scope.launch {
            var first = true
            model.state.collectLatest { m ->
                _state.update { it.copy(model = m) }
                if (m == ModelState.Ready && keepLoaded()) {
                    // At start the launcher comes first; after a fresh download Tini can load at once.
                    if (first) delay(preloadDelayMs)
                    warmUp()
                }
                first = false
            }
        }
    }

    /**
     * Loads the model in the background and lets it read its instructions, so the next answer
     * starts quickly. The work is done once per model load; calling it again is cheap.
     */
    fun warmUp() {
        if (_state.value.model != ModelState.Ready || warmJob?.isActive == true) return
        warmJob = scope.launch { withContext(io) { engine.warmUp() } }
    }

    fun open(question: String? = null) {
        _state.update { it.copy(open = true, focusTick = it.focusTick + 1) }
        if (!question.isNullOrBlank()) ask(question) else warmUp()
    }

    /** Hides the sheet; the conversation stays for the next time it opens. */
    fun hide() {
        _state.update { it.copy(open = false) }
    }

    override fun close() {
        hide()
        onClose()
    }

    override fun ask(text: String) {
        val question = text.trim()
        if (question.isEmpty() || _state.value.busy) return
        if (!_state.value.ready) {
            _state.update { it.copy(open = true) }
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
            val catalog = apps()
            val reply = withContext(io) {
                engine.send(
                    userText = question,
                    apps = catalog,
                    onText = { partial -> if (activeTurn.get() == replyId) updateMessage(replyId) { m -> m.copy(text = partial) } },
                    openApp = openApp,
                    isActive = { activeTurn.get() == replyId },
                    lockScreen = lockScreen,
                    phone = phone,
                    onStatus = { note -> if (activeTurn.get() == replyId) _state.update { it.copy(status = note) } },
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
                is AiReply.Failure -> updateMessage(replyId) { it.copy(text = reply.message, error = true, streaming = false) }
                AiReply.Cancelled -> removeMessage(replyId)
            }
            _state.update { it.copy(busy = false, status = null, focusTick = it.focusTick + 1) }
            // After a lock screen question the instructions are read again now, not with the next question.
            if (keepLoaded() && engine.promptCacheStale) warmUp()
        }
    }

    /** Stops the current answer; the half-written reply is kept and marked as stopped. */
    override fun stop() {
        val turn = activeTurn.getAndSet(-1)
        if (turn < 0) return
        updateMessage(turn) { it.copy(streaming = false, note = "Durduruldu", text = it.text.ifBlank { "…" }) }
        _state.update { it.copy(busy = false, status = null) }
    }

    override fun newChat() {
        stop()
        scope.launch { withContext(io) { engine.reset() } }
        _state.update { it.copy(messages = emptyList(), focusTick = it.focusTick + 1) }
    }

    override fun downloadModel() = model.download()

    override fun cancelDownload() = model.cancel()

    /** Stops any running turn; called when the owning ViewModel is cleared. */
    fun dispose() {
        activeTurn.set(-1)
    }

    private fun updateMessage(id: Long, transform: (ChatMessage) -> ChatMessage) {
        _state.update { s -> s.copy(messages = s.messages.map { if (it.id == id) transform(it) else it }) }
    }

    private fun removeMessage(id: Long) {
        _state.update { s -> s.copy(messages = s.messages.filterNot { it.id == id }) }
    }

    companion object {
        const val PRELOAD_DELAY_MS = 10_000L
        const val MAX_MESSAGES = 80
    }
}
