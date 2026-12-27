package com.liquidglass.desktop.state

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Writes a value the user drags, one write at a time and always the newest: a slider sends dozens
 * of values a second, and one tool process for each would run side by side and finish in any order.
 * Everything here is called on the dispatcher of [scope].
 */
internal class LatestValue<T : Any>(scope: CoroutineScope, private val io: CoroutineDispatcher, write: (T) -> Unit) {
    private val requests = Channel<Pair<Int, T>>(Channel.CONFLATED)
    private var newest = 0
    private var written = 0

    init {
        scope.launch {
            for ((number, value) in requests) {
                withContext(io) { write(value) }
                written = number
            }
        }
    }

    fun set(value: T) {
        newest++
        requests.trySend(newest to value)
    }

    /** Hands [read]'s answer to [use], unless the user changed the value meanwhile: it would be an old one. */
    suspend fun <R> refresh(read: () -> R, use: (R) -> Unit) {
        if (written != newest) return
        val before = newest
        val answer = withContext(io) { read() }
        if (newest == before) use(answer)
    }
}
