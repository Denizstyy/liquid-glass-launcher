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

/** Runs install.sh from a stand-in archive, with a sudo that only writes down what it was asked. */
class InstallScriptTest {
    private lateinit var dir: File
    private val dest get() = File(dir, "home/.local/share/liquid-glass-launcher")
    private val sudoCalls get() = File(dir, "sudo-calls").takeIf { it.exists() }?.readText().orEmpty()

    @Before fun setUp() {
        dir = Files.createTempDirectory("lg-install").toFile()
        val archive = File(dir, "archive")
        for (name in listOf("install.sh", "liquid-glass-wayland-session", "liquid-glass-wayland.session.desktop", "liquid-glass-launcher.desktop", "liquid-glass-launcher.png")) {
            File("packaging/$name").copyTo(File(archive, name))
        }
        File(archive, "liquid-glass-launcher/bin").mkdirs()
        File(dir, "bin").mkdirs()
        File(dir, "bin/sudo").apply { writeText("#!/bin/sh\necho \"\$*\" >>'$dir/sudo-calls'\n") }.setExecutable(true)
    }

    @After fun tearDown() {
        dir.deleteRecursively()
    }

    private fun install(vararg args: String) {
        val process = ProcessBuilder("sh", File(dir, "archive/install.sh").path, *args).apply {
            environment() += mapOf("HOME" to File(dir, "home").path, "PATH" to "${dir.path}/bin:/usr/bin:/bin")
            environment() -= "XDG_DATA_HOME"
            redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD)
        }.start()
        assertTrue(process.waitFor(30, TimeUnit.SECONDS).also { if (!it) process.destroyForcibly() })
        assertEquals(0, process.exitValue())
    }

    @Test fun anUpdateTakesTheX11SessionOffTheLoginScreenWithoutRoot() {
        val old = File(dest, "liquid-glass-session").apply { parentFile.mkdirs(); writeText("#!/bin/sh\n") }
        install()
        assertFalse("its entry names this file in TryExec", old.exists())
        assertTrue(File(dest, "liquid-glass-wayland-session").canExecute())
        assertEquals("", sudoCalls)
    }

    @Test fun onlyTheWaylandSessionIsAddedToTheLoginScreen() {
        install("--session")
        assertTrue(sudoCalls, sudoCalls.trim().endsWith("/usr/share/wayland-sessions/liquid-glass-wayland.desktop"))
        assertEquals(1, sudoCalls.trim().lines().size)
    }
}
