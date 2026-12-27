package com.liquidglass.desktop.state.search

import com.liquidglass.desktop.model.LauncherSettings
import com.liquidglass.desktop.system.Shell
import com.liquidglass.search.CurrencyRates
import com.liquidglass.search.Money
import com.liquidglass.search.Symbols
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import java.io.File

/**
 * The providers that need the disk, another program or the network. Each runs beside the others
 * and hands over its results when it has them; cancelling [search] ends them all, so a new letter
 * never waits for the last one. What they read is kept only while the launcher is open.
 */
class SearchEngine(
    private val scope: CoroutineScope,
    private val home: File = File(System.getProperty("user.home")),
    private val recentList: File = File(System.getenv("XDG_DATA_HOME")?.takeIf { it.startsWith("/") } ?: "$home/.local/share", "recently-used.xbel"),
    private val shell: Shell = Shell.System,
    private val external: ExternalSearch = ExternalSearch(),
    private val rates: CurrencyRates,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private var index: Deferred<FileIndex>? = null
    private var indexesHome = true
    private var recent: Deferred<List<File>>? = null

    /** Calls [found] with a provider's results; runs until every provider answered. */
    suspend fun search(query: String, settings: LauncherSettings, providers: List<SearchProvider>, found: (String, List<SearchHit>) -> Unit) = coroutineScope {
        val on = providers.filter { Providers.isOn(it, settings) }.associateBy { it.id }
        fun provide(id: String, afterMs: Long, block: suspend () -> List<SearchHit>) {
            if (id !in on) return
            launch(io) {
                delay(afterMs)
                val hits = block()
                if (isActive && hits.isNotEmpty()) found(id, hits)
            }
        }
        provide(Providers.EMOJI, SHORT_MS) { Symbols.search(query, MAX_HITS).map { SearchHit.Emoji(it.symbol, it.name) } }
        provide(Providers.CURRENCY, LONG_MS) {
            val question = Money.parse(query) ?: return@provide emptyList()
            // Not tied to this search: a download goes on when the next letter arrives.
            val answer = scope.async(io) { rates.convert(question) }.await()
            listOfNotNull(answer?.let { SearchHit.Result(it, Providers.CURRENCY) })
        }
        if (query.trim().length < 2) return@coroutineScope
        provide(Providers.RECENT, SHORT_MS) { RecentFiles.search(recent().await(), query, MAX_HITS) }
        provide(Providers.FILES, SHORT_MS) { index(settings.searchWholeHome).await().search(query, MAX_HITS) }
        provide(Providers.CONTENT, LONG_MS) {
            if (query.trim().length < 3 || !external.isRunning(ContentSearch.SERVICES)) return@provide emptyList()
            runInterruptible { ContentSearch.search(shell, query, MAX_HITS) }
        }
        for (provider in on.values) provider.external?.let { source -> provide(provider.id, LONG_MS) { external.search(source, query, MAX_FROM_APPS) } }
    }

    suspend fun activate(hit: SearchHit.External, query: String) = external.activate(hit, query)

    suspend fun continueIn(provider: ExternalProvider, query: String): Boolean = external.launch(provider, query)

    @Synchronized
    private fun index(wholeHome: Boolean): Deferred<FileIndex> {
        index?.takeIf { indexesHome == wholeHome }?.let { return it }
        index?.cancel()
        indexesHome = wholeHome
        return scope.async(io) { FileIndex.read(if (wholeHome) listOf(home) else FileIndex.userFolders(home)) { isActive } }.also { index = it }
    }

    @Synchronized
    private fun recent(): Deferred<List<File>> =
        recent ?: scope.async(io) { if (RecentFiles.allowed(shell)) RecentFiles.read(recentList) else emptyList() }.also { recent = it }

    /** The launcher is hidden: frees the lists, so that the next search sees new files. */
    @Synchronized
    fun release() {
        index?.cancel()
        recent?.cancel()
        index = null
        recent = null
    }

    private companion object {
        /** A pause in the typing before work starts; longer where other programs are asked. */
        const val SHORT_MS = 60L
        const val LONG_MS = 180L
        const val MAX_HITS = 8
        const val MAX_FROM_APPS = 5
    }
}
