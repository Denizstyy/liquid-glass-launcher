package com.liquidglass.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** The labwc settings that packaging/liquid-glass-wayland-session writes for each labwc version. */
class WaylandSessionTest {
    @get:Rule val tmp = TemporaryFolder()

    private class Settings(val desktops: String?, val everywhere: Set<String>, val rules: Set<String>)

    private fun settingsFor(version: String): Settings {
        val root = tmp.newFolder()
        val bin = File(root, "bin").apply { mkdir() }
        fun program(name: String, body: String) = File(bin, name).apply { writeText("#!/bin/sh\n$body\n"); setExecutable(true) }
        program("labwc", "[ \"\$1\" = --version ] && echo '$version'; exit 0")
        program("liquid-glass-launcher", "exit 0")
        val process = ProcessBuilder("sh", File("packaging/liquid-glass-wayland-session").absolutePath).redirectErrorStream(true).apply {
            environment()["PATH"] = bin.path + ":" + System.getenv("PATH")
            environment()["XDG_CONFIG_HOME"] = root.path
            environment()["LG_SESSION_DBUS"] = "1"
        }.start()
        val output = process.inputStream.bufferedReader().readText()
        assertEquals(output, 0, process.waitFor())
        val xml = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File(root, "liquid-glass/labwc/rc.xml"))
        val rules = xml.getElementsByTagName("windowRule").let { l -> (0 until l.length).map { l.item(it) as org.w3c.dom.Element } }
        fun org.w3c.dom.Element.actions() = getElementsByTagName("action").let { l -> (0 until l.length).map { (l.item(it) as org.w3c.dom.Element).getAttribute("name") } }
        return Settings(
            desktops = (xml.getElementsByTagName("desktops").item(0) as org.w3c.dom.Element?)?.getAttribute("number"),
            everywhere = rules.filter { "ToggleOmnipresent" in it.actions() }.map { it.getAttribute("title") }.toSet(),
            rules = rules.map { it.getAttribute("title") }.toSet(),
        )
    }

    @Test fun fourDesktopsOnceTheSwitcherCanShowThem() {
        for (v in listOf("labwc 0.8.3 (+xwayland +nls +rsvg +libsfdo)", "labwc 0.8.4", "labwc 0.9.0", "labwc 0.20.1", "labwc 1.0.0")) {
            assertEquals(v, "4", settingsFor(v).desktops)
        }
    }

    @Test fun oneDesktopWithoutTheSwitcher() {
        for (v in listOf("labwc 0.6.6", "labwc 0.7.1", "labwc 0.8.2", "unknown")) assertEquals(v, null, settingsFor(v).desktops)
    }

    /**
     * From 0.9.4 on, windows kept on top or at the bottom belong to one desktop, so the shell must
     * ask to be on all of them. Before that they are on all of them already, and asking would move
     * the panel among the ordinary windows at the first switch.
     */
    @Test fun shellIsOnEveryDesktop() {
        for (v in listOf("labwc 0.9.4", "labwc 0.9.10", "labwc 0.20.1", "labwc 1.0.0")) {
            val s = settingsFor(v)
            assertTrue(v, s.rules.size >= 4)
            assertEquals(v, s.rules, s.everywhere)
        }
        for (v in listOf("labwc 0.7.1", "labwc 0.8.3", "labwc 0.9.3", "unknown")) assertEquals(v, emptySet<String>(), settingsFor(v).everywhere)
    }
}
