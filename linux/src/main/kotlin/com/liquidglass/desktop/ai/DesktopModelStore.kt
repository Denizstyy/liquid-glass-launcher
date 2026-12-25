package com.liquidglass.desktop.ai

import com.liquidglass.tini.ModelSource
import com.liquidglass.tini.ModelState
import com.liquidglass.tini.TiniModelInfo
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Duration
import kotlin.coroutines.coroutineContext

/** Where the model comes from and how to know it is whole; tests use a small one. */
class ModelFile(val url: String, val name: String, val size: Long, val matches: (File) -> Boolean) {
    companion object {
        val TINI = ModelFile(TiniModelInfo.URL, TiniModelInfo.FILE, TiniModelInfo.SIZE, TiniModelInfo::matches)
    }
}

/**
 * Tini's language model on this computer. It is downloaded once into [dir]; a download that was
 * cut off, even by closing the launcher, goes on from where it stopped. The file becomes the model
 * only after its checksum was right.
 */
class DesktopModelStore(
    private val scope: CoroutineScope,
    private val dir: File,
    private val source: ModelFile = ModelFile.TINI,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    /** Waits between attempts while the connection is down. */
    private val retryDelaysMs: List<Long> = listOf(2_000, 5_000, 10_000, 20_000, 30_000),
    private val memInfo: File = File("/proc/meminfo"),
    private val freeBytes: (File) -> Long = File::getUsableSpace,
) : ModelSource {
    val file = File(dir, source.name)
    private val part = File(dir, source.name + ".part")
    private val _state = MutableStateFlow<ModelState>(if (complete()) ModelState.Ready else ModelState.Missing)
    override val state: StateFlow<ModelState> = _state.asStateFlow()
    private var job: Job? = null
    private val client by lazy {
        HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(Duration.ofSeconds(15)).build()
    }

    override val lowMemory: Boolean get() = (memory("MemTotal") ?: Long.MAX_VALUE) < COMFORTABLE_RAM

    /** Memory programs can still take without swapping; null when the kernel does not say. */
    fun availableMemory(): Long? = memory("MemAvailable")

    /** Goes on with a download the last run left unfinished. */
    fun start() {
        if (_state.value == ModelState.Missing && part.isFile) download()
    }

    @Synchronized
    override fun download() {
        val now = _state.value
        if (now is ModelState.Downloading || now == ModelState.Verifying || now == ModelState.Ready) return
        val last = job
        _state.value = ModelState.Downloading(part.length(), source.size)
        job = scope.launch(io) {
            last?.join()
            fetch()
        }
    }

    /** Stops the download and drops what was fetched. */
    @Synchronized
    override fun cancel() {
        val running = job?.takeIf { it.isActive } ?: return
        running.cancel()
        // Kept as the current job, so a new download starts only after the clean-up.
        job = scope.launch(io) {
            running.join()
            part.delete()
            _state.value = if (complete()) ModelState.Ready else ModelState.Missing
        }
    }

    /** Frees the disk space; the engine must not be running. */
    fun delete() {
        file.delete()
        part.delete()
        _state.value = ModelState.Missing
    }

    private fun complete() = file.isFile && file.length() == source.size

    private suspend fun fetch() {
        try {
            dir.mkdirs()
            if (part.length() > source.size) part.delete()
            val needed = source.size - part.length() + TiniModelInfo.SPARE_BYTES
            val free = freeBytes(dir)
            if (free < needed) {
                fail("Diskte yer yok: ${TiniModelInfo.gb(needed)} gerekiyor, ${TiniModelInfo.gb(free)} boş.")
                return
            }
            var failures = 0
            while (part.length() < source.size) {
                val before = part.length()
                val problem = try {
                    transfer()
                    null
                } catch (e: IOException) {
                    e
                }
                coroutineContext.ensureActive()
                if (problem is Refused) {
                    if (part.length() > source.size) part.delete()
                    fail(problem.message!!)
                    return
                }
                if (part.length() > before) failures = 0
                if (part.length() >= source.size) break
                if (freeBytes(dir) < TiniModelInfo.SPARE_BYTES / 4) {
                    fail("İndirirken disk doldu. Yer açıp yeniden dene; kaldığı yerden sürer.")
                    return
                }
                if (failures >= MAX_FAILURES) {
                    fail("Bağlantı kurulamadı. Yeniden denersen kaldığı yerden sürer.")
                    return
                }
                _state.value = ModelState.Downloading(part.length(), source.size, paused = true)
                delay(retryDelaysMs[failures.coerceAtMost(retryDelaysMs.size - 1)])
                failures++
            }
            _state.value = ModelState.Verifying
            if (!runInterruptible { source.matches(part) }) {
                part.delete()
                fail("İndirilen dosya bozuk çıktı. Yeniden dene.")
                return
            }
            Files.move(part.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            _state.value = ModelState.Ready
        } catch (e: IOException) {
            fail("Model kaydedilemedi: ${dir.path} klasörüne yazılamıyor.")
        }
    }

    private suspend fun fail(message: String) {
        coroutineContext.ensureActive()
        _state.value = ModelState.Failed(message)
    }

    private class Refused(message: String) : IOException(message)

    /** Appends to [part] until the connection ends. Every wait for the network can be cancelled. */
    private suspend fun transfer() {
        val from = part.length()
        val request = HttpRequest.newBuilder(URI(source.url)).timeout(ANSWER_TIMEOUT)
            .header("User-Agent", "LiquidGlassLauncher")
            .apply { if (from > 0) header("Range", "bytes=$from-") }
            .build()
        val answer = runInterruptible { client.send(request, HttpResponse.BodyHandlers.ofInputStream()) }
        answer.body().use { input ->
            val code = answer.statusCode()
            when {
                code == 200 || code == 206 -> Unit
                // What is there does not fit the file on the server: begin again.
                code == 416 -> {
                    part.delete()
                    return
                }
                code in 400..499 && code != 408 && code != 429 -> throw Refused("Model sunucusu indirmeye izin vermedi (hata $code). Daha sonra yeniden dene.")
                else -> throw IOException("HTTP $code")
            }
            val append = code == 206
            var done = if (append) from else 0L
            _state.value = ModelState.Downloading(done, source.size)
            FileOutputStream(part, append).use { out ->
                val buf = ByteArray(1 shl 16)
                var shown = done
                while (true) {
                    val n = withTimeoutOrNull(STALL_MS) { runInterruptible { input.read(buf) } } ?: throw IOException("stalled")
                    if (n < 0) break
                    out.write(buf, 0, n)
                    done += n
                    if (done > source.size) throw Refused("Model sunucusu beklenmedik bir dosya gönderdi.")
                    if (done - shown >= source.size / 500) {
                        shown = done
                        _state.value = ModelState.Downloading(done, source.size)
                    }
                }
            }
        }
    }

    private fun memory(field: String): Long? = try {
        memInfo.useLines { lines -> lines.firstOrNull { it.startsWith("$field:") } }
            ?.filter { it.isDigit() }?.toLongOrNull()?.times(1024)
    } catch (e: IOException) {
        null
    }

    private companion object {
        const val MAX_FAILURES = 20
        const val STALL_MS = 30_000L
        val ANSWER_TIMEOUT: Duration = Duration.ofSeconds(30)
        const val COMFORTABLE_RAM = 5L * 1024 * 1024 * 1024
    }
}
