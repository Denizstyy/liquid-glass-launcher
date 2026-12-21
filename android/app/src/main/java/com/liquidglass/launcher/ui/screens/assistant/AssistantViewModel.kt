package com.liquidglass.launcher.ui.screens.assistant

import androidx.compose.runtime.Immutable
import com.liquidglass.launcher.ai.AiApp
import com.liquidglass.launcher.ai.AiEngine
import com.liquidglass.launcher.ai.AiKeySource
import com.liquidglass.launcher.ai.AiKeyStore
import com.liquidglass.launcher.ai.AiLockScreen
import com.liquidglass.launcher.ai.AiReply
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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

interface AssistantActions {
    fun ask(text: String)
    fun stop()
    fun newChat()
    fun close()
    fun showKeyForm(show: Boolean)
    fun saveKey(key: String)
    fun removeKey()
    fun openKeyPage()
}

/**
 * Chat with Claude from the launcher (UDF): the sheet renders [state] and calls the actions; the
 * engine runs on [io] and reports back through state updates only. App launches requested by the
 * model go through [openApp], which must be safe to call from a background thread.
 */
class AssistantViewModel(
    private val scope: CoroutineScope,
    private val keyStore: AiKeyStore,
    private val apps: () -> List<AiApp>,
    private val openApp: (String) -> String?,
    private val onClose: () -> Unit,
    private val onOpenKeyPage: () -> Unit,
    private val engine: AiEngine = AiEngine(platform = "Android telefon"),
    private val io: CoroutineDispatcher = Dispatchers.IO,
    /** Lock screen options the assistant may change; null where there are none. */
    private val lockScreen: AiLockScreen? = null,
) : AssistantActions {
    private val _state = MutableStateFlow(AssistantUiState())
    val state: StateFlow<AssistantUiState> = _state.asStateFlow()

    private val ids = AtomicLong()
    private var job: Job? = null
    /** Turn currently allowed to write to the UI; callbacks of older turns are ignored. */
    private val activeTurn = AtomicLong(-1)

    fun start() {
        scope.launch {
            val source = withContext(io) { keyStore.source() }
            _state.update { it.copy(keySource = source) }
        }
    }

    fun open(question: String? = null) {
        _state.update { it.copy(open = true, focusTick = it.focusTick + 1, keyFormOpen = it.keyFormOpen || !it.ready) }
        if (!question.isNullOrBlank()) ask(question)
    }

    /** Hides the sheet; the conversation stays for the next time it opens. */
    fun hide() {
        _state.update { it.copy(open = false, keyFormOpen = false, keyError = null) }
    }

    override fun close() {
        hide()
        onClose()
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
            val key = withContext(io) { keyStore.load() }
            val catalog = apps()
            val reply = withContext(io) {
                engine.send(
                    apiKey = key,
                    userText = question,
                    apps = catalog,
                    onText = { partial -> if (activeTurn.get() == replyId) updateMessage(replyId) { m -> m.copy(text = partial) } },
                    openApp = openApp,
                    isActive = { activeTurn.get() == replyId },
                    lockScreen = lockScreen,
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
                        val source = withContext(io) { keyStore.source() }
                        _state.update { it.copy(keyFormOpen = true, keySource = source) }
                    }
                }
                AiReply.Cancelled -> removeMessage(replyId)
            }
            _state.update { it.copy(busy = false, focusTick = it.focusTick + 1) }
        }
    }

    /** Stops the current answer; the half-written reply is kept and marked as stopped. */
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
            withContext(io) { engine.close() }
            val source = withContext(io) { keyStore.source() }
            _state.update { it.copy(keySource = source, keyFormOpen = false, keyError = null, focusTick = it.focusTick + 1) }
        }
    }

    override fun removeKey() {
        stop()
        scope.launch {
            withContext(io) {
                keyStore.clear()
                engine.close()
            }
            _state.update { it.copy(keySource = AiKeySource.NONE, keyFormOpen = it.open) }
        }
    }

    override fun openKeyPage() = onOpenKeyPage()

    /** Releases the HTTP client; called when the owning ViewModel is cleared. */
    fun dispose() {
        activeTurn.set(-1)
        // close() waits for a running turn to notice it was stopped; never block the caller for it.
        Thread({ engine.close() }, "assistant-close").start()
    }

    private fun updateMessage(id: Long, transform: (ChatMessage) -> ChatMessage) {
        _state.update { s -> s.copy(messages = s.messages.map { if (it.id == id) transform(it) else it }) }
    }

    private fun removeMessage(id: Long) {
        _state.update { s -> s.copy(messages = s.messages.filterNot { it.id == id }) }
    }

    companion object {
        const val MAX_MESSAGES = 80
    }
}
