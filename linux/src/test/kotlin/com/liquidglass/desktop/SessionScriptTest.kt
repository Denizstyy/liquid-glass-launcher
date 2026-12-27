package com.liquidglass.desktop

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit

/** Runs the Wayland session script's inner half with a stand-in launcher and compositor. */
class SessionScriptTest {
    private lateinit var dir: File
    private var old: Process? = null

    @Before fun setUp() {
        dir = Files.createTempDirectory("lg-session").toFile()
        File("packaging/liquid-glass-wayland-session").copyTo(File(dir, "liquid-glass-wayland-session")).setExecutable(true)
        script("labwc", "exit 0")
        // "--shell" fails while an old copy lives, as the real one does; "--quit" is not obeyed.
        script(
            "liquid-glass-launcher",
            """
            case "${'$'}1" in
                --shell) echo shell >>"$dir/calls"; kill -0 "${'$'}(cat "$dir/old")" 2>/dev/null && exit 1; exit 0 ;;
                --old) trap '' TERM; echo ${'$'}${'$'} >"$dir/old"; while :; do sleep 0.1; done ;;
            esac
            """.trimIndent(),
        )
    }

    @After fun tearDown() {
        old?.destroyForcibly()?.waitFor()
        dir.deleteRecursively()
    }

    private fun script(name: String, body: String) =
        File(dir, name).apply { writeText("#!/bin/sh\n$body\n") }.setExecutable(true)

    private fun start(name: String, arg: String, runtime: File, labwcPid: Long = ProcessHandle.current().pid()): Process =
        ProcessBuilder(File(dir, name).path, arg).apply {
            environment() += mapOf(
                "PATH" to "${dir.path}:/usr/bin:/bin",
                "XDG_RUNTIME_DIR" to runtime.path,
                "XDG_CACHE_HOME" to File(dir, "cache").path,
                "LABWC_PID" to labwcPid.toString(),
                "DBUS_SESSION_BUS_ADDRESS" to "unix:path=/dev/null",
            )
            redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD)
        }.start()

    private fun startOldCopy(runtime: File) {
        old = start("liquid-glass-launcher", "--old", runtime)
        val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (File(dir, "old").let { !it.exists() || it.length() == 0L } && System.nanoTime() < until) Thread.sleep(20)
    }

    @Test fun aCopyThatNoLongerRespondsIsEndedBeforeTheShellStarts() {
        startOldCopy(runtime = dir)
        val session = start("liquid-glass-wayland-session", "--inside", runtime = dir)
        assertTrue(session.waitFor(30, TimeUnit.SECONDS).also { if (!it) session.destroyForcibly() })
        assertFalse("old copy still runs", old!!.isAlive)
        assertEquals("the shell starts at the first try", "shell\n", File(dir, "calls").readText())
    }

    @Test fun aCopyInAnotherLoginIsLeftAlone() {
        startOldCopy(runtime = File(dir, "other"))
        val session = start("liquid-glass-wayland-session", "--inside", runtime = dir)
        assertTrue(session.waitFor(30, TimeUnit.SECONDS).also { if (!it) session.destroyForcibly() })
        assertTrue(old!!.isAlive)
    }

    @Test fun theShellIsNotRestartedOnceItsCompositorIsGone() {
        script("liquid-glass-launcher", "[ \"\$1\" = --shell ] && echo shell >>'$dir/calls'; exit 1")
        val gone = ProcessBuilder("true").start().also { it.waitFor() }.pid()
        val session = start("liquid-glass-wayland-session", "--inside", runtime = dir, labwcPid = gone)
        assertTrue(session.waitFor(30, TimeUnit.SECONDS).also { if (!it) session.destroyForcibly() })
        assertEquals("shell\n", File(dir, "calls").readText())
    }

    @Test fun altF2OpensTheCommandBox() {
        val session = ProcessBuilder(File(dir, "liquid-glass-wayland-session").path).apply {
            environment() += mapOf("PATH" to "${dir.path}:/usr/bin:/bin", "XDG_CONFIG_HOME" to File(dir, "config").path, "DBUS_SESSION_BUS_ADDRESS" to "unix:path=/dev/null")
            redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD)
        }.start()
        assertTrue(session.waitFor(30, TimeUnit.SECONDS).also { if (!it) session.destroyForcibly() })
        val key = File(dir, "config/liquid-glass/labwc/rc.xml").readLines().single { "\"A-F2\"" in it }
        assertTrue(key, key.contains("'$dir/liquid-glass-launcher' --run"))
    }
}
