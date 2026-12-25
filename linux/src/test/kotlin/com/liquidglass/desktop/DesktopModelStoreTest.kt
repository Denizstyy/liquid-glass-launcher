package com.liquidglass.desktop

import com.liquidglass.desktop.ai.DesktopModelStore
import com.liquidglass.desktop.ai.ModelFile
import com.liquidglass.tini.ModelState
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.net.InetSocketAddress
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/** The model's download against a real HTTP server that can break off, refuse or send rubbish. */
class DesktopModelStoreTest {
    private val dir: File = Files.createTempDirectory("model").toFile()
    private val data = Random(7).nextBytes(400_000)
    private val ranges = CopyOnWriteArrayList<String>()
    /** Answers request number n; null serves the file as asked. */
    @Volatile private var special: (Int, HttpExchange) -> Boolean = { _, _ -> false }
    private val pool = Executors.newCachedThreadPool()
    private val http = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        executor = pool
        createContext("/") { ex ->
            val range = ex.requestHeaders.getFirst("Range").orEmpty()
            ranges += range
            if (!special(ranges.size, ex)) serve(ex, range)
        }
        start()
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private fun from(range: String) = range.removePrefix("bytes=").removeSuffix("-").toIntOrNull() ?: 0

    private fun serve(ex: HttpExchange, range: String, upTo: Int = data.size) {
        val start = from(range)
        ex.sendResponseHeaders(if (range.isEmpty()) 200 else 206, (data.size - start).toLong())
        try {
            ex.responseBody.write(data, start, upTo - start)
            if (upTo < data.size) ex.responseBody.flush()
        } catch (e: IOException) {
            // The client went away.
        }
        ex.close()
    }

    private fun store(free: Long = Long.MAX_VALUE / 2) = DesktopModelStore(
        scope, dir,
        ModelFile("http://127.0.0.1:${http.address.port}/m.gguf", "m.gguf", data.size.toLong()) { it.readBytes().contentEquals(data) },
        retryDelaysMs = listOf(10), freeBytes = { free },
    )

    private fun DesktopModelStore.await(what: (ModelState) -> Boolean): ModelState = runBlocking { withTimeout(10_000) { state.first(what) } }
    private fun DesktopModelStore.finish() = await { it == ModelState.Ready || it is ModelState.Failed }

    @After fun tearDown() {
        scope.cancel()
        http.stop(0)
        pool.shutdownNow()
        dir.deleteRecursively()
    }

    @Test fun downloadsOnce() {
        val s = store()
        assertEquals(ModelState.Missing, s.state.value)
        s.download()
        assertEquals(ModelState.Ready, s.finish())
        assertArrayEquals(data, s.file.readBytes())
        assertEquals(listOf("m.gguf"), dir.list()!!.toList())
        // The next start finds it and asks nobody.
        val again = store()
        assertEquals(ModelState.Ready, again.state.value)
        again.start()
        again.download()
        assertEquals(1, ranges.size)
    }

    @Test fun goesOnWhereTheConnectionBroke() {
        special = { n, ex -> if (n == 1) { serve(ex, "", upTo = 150_000); true } else false }
        val s = store()
        s.download()
        assertEquals(ModelState.Ready, s.finish())
        assertEquals(2, ranges.size)
        assertTrue(ranges[1], from(ranges[1]) in 1..150_000)
        assertArrayEquals(data, s.file.readBytes())
    }

    @Test fun goesOnAfterARestart() {
        File(dir, "m.gguf.part").writeBytes(data.copyOf(100_000))
        val s = store()
        s.start()
        assertEquals(ModelState.Ready, s.finish())
        assertEquals("bytes=100000-", ranges.single())
        assertArrayEquals(data, s.file.readBytes())
    }

    @Test fun aServerWithoutRangesStartsOver() {
        File(dir, "m.gguf.part").writeBytes(ByteArray(100_000))
        special = { _, ex -> serve(ex, ""); true }
        val s = store()
        s.start()
        assertEquals(ModelState.Ready, s.finish())
        assertArrayEquals(data, s.file.readBytes())
    }

    @Test fun aDamagedFileIsNotKept() {
        File(dir, "m.gguf.part").writeBytes(ByteArray(100_000))
        val s = store()
        s.start()
        assertTrue((s.finish() as ModelState.Failed).message.contains("bozuk"))
        assertEquals(0, dir.list()!!.size)
        s.download()
        assertEquals(ModelState.Ready, s.await { it == ModelState.Ready })
    }

    @Test fun refusalAndFullDiskAreExplained() {
        special = { _, ex -> ex.sendResponseHeaders(404, -1); ex.close(); true }
        val s = store()
        s.download()
        assertTrue((s.finish() as ModelState.Failed).message.contains("404"))
        assertEquals(1, ranges.size)
        val full = store(free = 1000)
        full.download()
        assertTrue((full.finish() as ModelState.Failed).message.contains("yer yok"))
        assertEquals(1, ranges.size)
    }

    @Test fun cancelStopsAStalledDownloadAtOnce() {
        val release = CountDownLatch(1)
        special = { n, ex ->
            if (n == 1) {
                ex.sendResponseHeaders(200, data.size.toLong())
                ex.responseBody.write(data, 0, 50_000)
                ex.responseBody.flush()
                release.await(20, TimeUnit.SECONDS)
                ex.close()
                true
            } else {
                false
            }
        }
        val s = store()
        s.download()
        s.await { it is ModelState.Downloading && it.done > 0 }
        val t = System.nanoTime()
        s.cancel()
        s.await { it == ModelState.Missing }
        assertTrue(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t) < 3_000)
        assertFalse(File(dir, "m.gguf.part").exists())
        s.download()
        assertEquals(ModelState.Ready, s.finish())
        release.countDown()
    }
}
