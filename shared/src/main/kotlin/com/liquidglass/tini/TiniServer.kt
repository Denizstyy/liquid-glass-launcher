package com.liquidglass.tini

import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.ServerSocket
import java.net.URL
import java.security.SecureRandom
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/** Where a running model answers: an OpenAI-style chat API on this device only. */
data class TiniEndpoint(val baseUrl: String, val apiKey: String)

class TiniServerException(message: String) : Exception(message)

/**
 * Runs llama.cpp's server ([binary], shipped with the app) as a child process with the downloaded
 * model. It listens on 127.0.0.1 with a random key, so other programs on the device cannot use it.
 * The process holds the model in memory. While [keepLoaded] is true (the default) it stays loaded
 * for as long as the launcher runs, so the model is read from storage only once; it is stopped
 * only when the system is about to run out of memory ([onMemoryShort]). Otherwise it is stopped
 * after [IDLE_MINUTES] without use and the next question starts it again.
 */
class TiniServer(
    /** Holds the engine's libraries; it is searched for them, and for the CPU variants. */
    private val libDir: File,
    private val binary: File,
    private val logFile: File,
    private val threads: Int = defaultThreads(),
    /** The "keep Tini loaded" setting, read whenever a turn ends. */
    private val keepLoaded: () -> Boolean = { true },
    /** Said when the engine is not there for this processor. */
    private val unsupported: String = "Tini'nin motoru bu işlemciye uygun değil.",
    /** Told about every engine process started, so the platform can clean up after a crash. */
    private val onStarted: (Process) -> Unit = {},
) {
    @Volatile private var process: Process? = null
    private var endpoint: TiniEndpoint? = null
    private var model: File? = null
    private val timer = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "tini-idle").apply { isDaemon = true } }
    private var idleStop: ScheduledFuture<*>? = null
    /** Turns (and warm-ups) using the server; it is never stopped while one runs. */
    private var inUse = 0
    private var memoryShort = false

    val running: Boolean @Synchronized get() = process?.isAlive == true

    /**
     * Starts the server if needed and waits until the model is loaded (several seconds the first
     * time). Blocking: call it off the main thread. [isActive] returning false gives up early.
     * The caller reports the end of its turn with [done].
     */
    @Synchronized
    fun ensureRunning(modelFile: File, isActive: () -> Boolean = { true }): TiniEndpoint {
        idleStop?.cancel(false)
        val current = endpoint
        if (current != null && process?.isAlive == true && model == modelFile) {
            inUse++
            return current
        }
        stopLocked()
        if (!binary.isFile) throw TiniServerException(unsupported)
        if (!modelFile.isFile) throw TiniServerException("Model dosyası bulunamadı. Modeli yeniden indir.")
        val port = ServerSocket(0).use { it.localPort }
        val key = randomKey()
        val command = listOf(
            binary.path,
            "--model", modelFile.path,
            "--host", "127.0.0.1",
            "--port", port.toString(),
            "--api-key", key,
            "--ctx-size", CONTEXT.toString(),
            "--parallel", "1",
            "--threads", threads.toString(),
            "--jinja",
            "--reasoning", "off",
            "--cache-ram", "0",
            "--no-webui",
        )
        logFile.parentFile?.mkdirs()
        val builder = ProcessBuilder(command)
            .redirectErrorStream(true)
            .redirectOutput(logFile)
        builder.environment()["LD_LIBRARY_PATH"] = libDir.path
        val p = try {
            builder.start()
        } catch (e: IOException) {
            throw TiniServerException("Tini'nin motoru başlatılamadı.")
        }
        process = p
        model = modelFile
        onStarted(p)
        val ep = TiniEndpoint("http://127.0.0.1:$port", key)
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(START_TIMEOUT_S)
        while (true) {
            if (!p.isAlive) {
                stopLocked()
                throw TiniServerException(crashMessage())
            }
            if (!isActive()) {
                stopLocked()
                throw TiniServerException("Durduruldu.")
            }
            if (healthy(ep)) break
            if (System.nanoTime() > deadline) {
                stopLocked()
                throw TiniServerException("Model zamanında yüklenemedi. Diğer uygulamaları kapatıp yeniden dene.")
            }
            Thread.sleep(250)
        }
        endpoint = ep
        inUse++
        return ep
    }

    /** The turn that called [ensureRunning] is over: the idle countdown starts. */
    @Synchronized
    fun done() {
        inUse = (inUse - 1).coerceAtLeast(0)
        if (inUse > 0 || process?.isAlive != true) return
        if (memoryShort || !keepLoaded()) scheduleIdleStop()
        memoryShort = false
    }

    /** The setting changed: a model kept for nothing starts its idle countdown, a kept one stops it. */
    @Synchronized
    fun onKeepLoadedChanged() {
        if (process?.isAlive != true || inUse > 0) return
        if (keepLoaded()) {
            idleStop?.cancel(false)
            idleStop = null
        } else {
            scheduleIdleStop()
        }
    }

    /**
     * The system is short of memory: stop soon, but let a running turn finish. Returns at once, so
     * it is safe on the main thread.
     */
    fun onMemoryShort() {
        timer.execute {
            synchronized(this) {
                if (process?.isAlive == true) {
                    memoryShort = true
                    if (inUse == 0) {
                        scheduleIdleStop()
                        memoryShort = false
                    }
                }
            }
        }
    }

    @Synchronized
    fun stop() = stopLocked()

    /** The launcher itself is ending: no waiting, not even for a model that is still loading. */
    fun kill() {
        process?.destroyForcibly()
    }

    private fun stopLocked() {
        idleStop?.cancel(false)
        idleStop = null
        process?.let { p ->
            p.destroy()
            if (!p.waitFor(2, TimeUnit.SECONDS)) p.destroyForcibly()
        }
        process = null
        endpoint = null
        model = null
        inUse = 0
    }

    private fun scheduleIdleStop() {
        idleStop?.cancel(false)
        val seconds = if (memoryShort) MEMORY_SHORT_S else TimeUnit.MINUTES.toSeconds(IDLE_MINUTES)
        idleStop = timer.schedule({ stopIfIdle() }, seconds, TimeUnit.SECONDS)
    }

    @Synchronized
    private fun stopIfIdle() {
        if (inUse == 0) stopLocked()
    }

    private fun healthy(ep: TiniEndpoint): Boolean = try {
        val c = URL(ep.baseUrl + "/health").openConnection(Proxy.NO_PROXY) as HttpURLConnection
        c.connectTimeout = 500
        c.readTimeout = 1000
        c.setRequestProperty("Authorization", "Bearer ${ep.apiKey}")
        try {
            c.responseCode == 200
        } finally {
            c.disconnect()
        }
    } catch (e: IOException) {
        false
    }

    private fun crashMessage(): String {
        val tail = try {
            logFile.readLines().takeLast(40).joinToString("\n")
        } catch (e: IOException) {
            ""
        }
        return when {
            "failed to allocate" in tail || "out of memory" in tail.lowercase() || "bad_alloc" in tail ->
                "Model için yeterli bellek yok. Diğer uygulamaları kapatıp yeniden dene."
            "failed to load model" in tail || "gguf" in tail.lowercase() && "error" in tail.lowercase() ->
                "Model dosyası okunamadı. Ayarlardan modeli silip yeniden indir."
            else -> "Tini'nin motoru beklenmedik biçimde kapandı."
        }
    }

    companion object {
        const val CONTEXT = 4096
        private const val START_TIMEOUT_S = 180L
        private const val IDLE_MINUTES = 5L
        private const val MEMORY_SHORT_S = 20L

        /** Big cores only on most phones: 4 threads beats 8 that include the small cores. */
        fun defaultThreads(): Int = Runtime.getRuntime().availableProcessors().let { (it / 2).coerceIn(2, 4) }

        private fun randomKey(): String {
            val bytes = ByteArray(24).also { SecureRandom().nextBytes(it) }
            return bytes.joinToString("") { "%02x".format(it) }
        }
    }
}
