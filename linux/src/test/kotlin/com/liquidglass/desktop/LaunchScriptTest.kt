package com.liquidglass.desktop

import com.liquidglass.desktop.ipc.Command
import com.liquidglass.desktop.ipc.SingleInstance
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** packaging/launch.sh with a stand-in for the program: who answers a shortcut, script or JVM. */
class LaunchScriptTest {
    private lateinit var dir: File
    private val received = LinkedBlockingQueue<Command>()
    private var running: SingleInstance? = null
    private val started get() = File(dir, "started").takeIf { it.isFile }?.readText()?.trim()

    @Before fun setUp() {
        dir = Files.createTempDirectory("lg-launch").toFile()
        File("packaging/launch.sh").copyTo(File(dir, "bin/liquid-glass-launcher")).setExecutable(true)
        File(dir, "bin/liquid-glass-launcher-app").apply { writeText("#!/bin/sh\necho \"app $*\" >'$dir/started'\n") }.setExecutable(true)
    }

    @After fun tearDown() {
        running?.close()
        dir.deleteRecursively()
    }

    private fun listen() {
        assumeTrue("perl is needed", listOf("/usr/bin/perl", "/bin/perl").any { File(it).canExecute() })
        running = SingleInstance(File(dir, "liquid-glass-launcher.sock")).also { assertTrue(it.listen(received::add)) }
    }

    private fun run(vararg args: String) {
        // Through a link, as /usr/bin/liquid-glass-launcher is one.
        val link = File(dir, "link").toPath()
        if (!Files.isSymbolicLink(link)) Files.createSymbolicLink(link, File(dir, "bin/liquid-glass-launcher").toPath())
        val p = ProcessBuilder(listOf(link.toString()) + args).apply { environment()["XDG_RUNTIME_DIR"] = dir.path }.start()
        assertTrue(p.waitFor(10, TimeUnit.SECONDS))
        assertEquals(0, p.exitValue())
    }

    @Test fun aRunningCopyGetsTheCommandWithoutASecondJvm() {
        listen()
        val expected = mapOf("--toggle" to Command.TOGGLE, "--search" to Command.SEARCH, "--assistant" to Command.ASSISTANT, "--hide" to Command.HIDE, "--show" to Command.SHOW)
        for ((flag, command) in expected) {
            run(flag)
            assertEquals(command, received.poll(5, TimeUnit.SECONDS))
        }
        run()
        assertEquals(Command.SHOW, received.poll(5, TimeUnit.SECONDS))
        assertNull(started)
    }

    @Test fun everythingElseGoesToTheProgram() {
        listen()
        run("--shell")
        assertEquals("app --shell", started)
        run("--quit")
        assertEquals("app --quit", started)
        assertNull(received.poll())
    }

    @Test fun theProgramStartsWhenNoCopyRuns() {
        run("--toggle")
        assertEquals("app --toggle", started)
        // A crashed copy leaves its socket behind.
        java.nio.channels.ServerSocketChannel.open(java.net.StandardProtocolFamily.UNIX).use {
            it.bind(java.net.UnixDomainSocketAddress.of(File(dir, "liquid-glass-launcher.sock").path))
        }
        run()
        assertEquals("app", started)
    }
}
