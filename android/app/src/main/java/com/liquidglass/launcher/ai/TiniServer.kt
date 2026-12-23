package com.liquidglass.launcher.ai

import android.content.Context
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.ServerSocket
import java.net.URL
import java.security.SecureRandom
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/** Where a running model answers: an OpenAI-style chat API on this phone only. */
data class TiniEndpoint(val baseUrl: String, val apiKey: String)

class TiniServerException(message: String) : Exception(message)

/**
 * Runs llama.cpp's server (shipped in the APK as libllama-server.so) as a child process with the
 * downloaded model. It listens on 127.0.0.1 with a random key, so other apps on the phone cannot
 * use it. The process holds the model in memory: it is stopped after [IDLE_MINUTES] without use,
 * and the next question starts it again.
 */
class TiniServer(
    context: Context,
    private val libDir: File = File(context.applicationInfo.nativeLibraryDir.orEmpty()),
    private val binary: File = File(libDir, "libllama-server.so"),
    private val logFile: File = File(context.cacheDir, "tini-server.log"),
    private val threads: Int = defaultThreads(),
) {
    private var process: Process? = null
    private var endpoint: TiniEndpoint? = null
    private var model: File? = null
    private val timer = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "tini-idle").apply { isDaemon = true } }
    private var idleStop: ScheduledFuture<*>? = null
    /** A turn is using the server; it is never stopped for being idle or for memory meanwhile. */
    private var inUse = false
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
            inUse = true
            return current
        }
        stopLocked()
        if (!binary.isFile) throw TiniServerException("Tini'nin motoru bu telefonun işlemcisine uygun değil (yalnızca 64 bit ARM destekleniyor).")
        if (!modelFile.isFile) throw TiniServerException("Model dosyası bulunamadı. Modeli yeniden indirin.")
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
                throw TiniServerException("Model zamanında yüklenemedi. Diğer uygulamaları kapatıp yeniden deneyin.")
            }
            Thread.sleep(250)
        }
        endpoint = ep
        inUse = true
        return ep
    }

    /** The turn that called [ensureRunning] is over: the idle countdown starts. */
    @Synchronized
    fun done() {
        inUse = false
        if (process?.isAlive == true) scheduleIdleStop()
        memoryShort = false
    }

    /**
     * Android is short of memory, or the launcher went to the background: stop soon, but let a
     * running turn finish (opening an app also sends the launcher to the background). Returns at
     * once, so it is safe on the main thread.
     */
    fun onMemoryShort() {
        timer.execute {
            synchronized(this) {
                if (process?.isAlive == true) {
                    memoryShort = true
                    if (!inUse) {
                        scheduleIdleStop()
                        memoryShort = false
                    }
                }
            }
        }
    }

    @Synchronized
    fun stop() = stopLocked()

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
        inUse = false
    }

    private fun scheduleIdleStop() {
        idleStop?.cancel(false)
        val seconds = if (memoryShort) MEMORY_SHORT_S else TimeUnit.MINUTES.toSeconds(IDLE_MINUTES)
        idleStop = timer.schedule({ stopIfIdle() }, seconds, TimeUnit.SECONDS)
    }

    @Synchronized
    private fun stopIfIdle() {
        if (!inUse) stopLocked()
    }

    private fun healthy(ep: TiniEndpoint): Boolean = try {
        val c = URL(ep.baseUrl + "/health").openConnection() as HttpURLConnection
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
                "Telefonda model için yeterli bellek yok. Diğer uygulamaları kapatıp yeniden deneyin."
            "failed to load model" in tail || "gguf" in tail.lowercase() && "error" in tail.lowercase() ->
                "Model dosyası okunamadı. Ayarlardan modeli silip yeniden indirin."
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
