package com.liquidglass.desktop

import com.liquidglass.desktop.system.AppExit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.TimeUnit

class AppExitTest {
    /** Runs [ExitProbe] in a JVM of its own and returns its exit code and output. */
    private fun probe(mode: String, terminate: Boolean = false): Pair<Int, String> {
        val out = File.createTempFile("probe", ".txt")
        val java = File(System.getProperty("java.home"), "bin/java").path
        val p = ProcessBuilder(java, "-cp", System.getProperty("java.class.path"), "com.liquidglass.desktop.ExitProbe", mode, out.path)
            .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start()
        if (terminate) {
            val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(20)
            while ("ready" !in out.readText() && System.nanoTime() < until) Thread.sleep(20)
            p.destroy()
        }
        assertTrue("still running", p.waitFor(20, TimeUnit.SECONDS).also { if (!it) p.destroyForcibly() })
        return p.exitValue() to out.readText()
    }

    @Test fun cleansUpInReverseAndKeepsTheCode() {
        assertEquals(7 to "ready second first ", probe("exit"))
    }

    @Test fun terminationCleansUpToo() {
        assertEquals(143 to "ready second first ", probe("wait", terminate = true))
    }

    @Test fun aHangingExitHandlerIsSkipped() {
        // A hook that never returns would keep an ordinary exit waiting forever.
        assertEquals(7 to "ready second first ", probe("hang"))
    }
}

object ExitProbe {
    @JvmStatic fun main(args: Array<String>) {
        val out = File(args[1])
        AppExit.endDirectly()
        AppExit.onExit { out.appendText("first ") }
        AppExit.onExit { error("a failing cleanup does not stop the others") }
        AppExit.onExit { out.appendText("second ") }
        if (args[0] == "hang") Runtime.getRuntime().addShutdownHook(Thread { Thread.sleep(Long.MAX_VALUE) })
        out.appendText("ready ")
        if (args[0] == "wait") Thread.sleep(60_000) else AppExit.exit(7)
    }
}
