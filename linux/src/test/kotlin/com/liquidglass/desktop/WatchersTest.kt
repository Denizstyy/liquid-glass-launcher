package com.liquidglass.desktop

import com.liquidglass.desktop.system.DirWatcher
import com.liquidglass.desktop.system.LineWatcher
import com.liquidglass.desktop.system.VolumeControl
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WatchersTest {

    @Test
    fun lineWatcherReportsLinesWhileRunning() {
        val lines = CopyOnWriteArrayList<String>()
        val got = CountDownLatch(2)
        val w = LineWatcher(listOf("sh", "-c", "echo \"Event 'change' on sink #5\"; echo two; sleep 5"))
        assertTrue(w.start { lines += it; got.countDown() })
        assertTrue(got.await(3, TimeUnit.SECONDS))
        assertTrue(w.isAlive)
        assertEquals(listOf("Event 'change' on sink #5", "two"), lines)
        w.close()
        Thread.sleep(200)
        assertFalse(w.isAlive)
    }

    @Test
    fun lineWatcherIsNotAWatcherWhenTheCommandFailsAtOnce() {
        assertFalse(LineWatcher(listOf("liquid-glass-no-such-tool")).start { })
        // e.g. `pactl subscribe` with no sound server exits immediately.
        assertFalse(LineWatcher(listOf("sh", "-c", "exit 1")).start { })
    }

    @Test
    fun volumeEventsIgnorePlaybackStreams() {
        val v = VolumeControl()
        assertTrue(v.isVolumeEvent("Event 'change' on sink #56"))
        assertTrue(v.isVolumeEvent("Event 'change' on server #-1"))
        assertFalse(v.isVolumeEvent("Event 'change' on sink-input #120"))
        assertFalse(v.isVolumeEvent("Event 'new' on client #9"))
    }

    @Test
    fun dirWatcherSeesNewFiles() {
        val dir = Files.createTempDirectory("lg-watch").toFile()
        val changed = CountDownLatch(1)
        val w = DirWatcher(listOf(dir, File(dir, "missing")))
        assertTrue(w.start { changed.countDown() })
        File(dir, "new-app.desktop").writeText("[Desktop Entry]\n")
        assertTrue(changed.await(10, TimeUnit.SECONDS), "no change reported")
        w.close()
        dir.deleteRecursively()
    }

    @Test
    fun dirWatcherWithNothingToWatchFallsBackToPolling() {
        assertFalse(DirWatcher(listOf(File("/nonexistent-lg-dir"))).start { })
    }
}
