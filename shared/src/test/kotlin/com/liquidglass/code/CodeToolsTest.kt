package com.liquidglass.code

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CodeToolsTest {

    private fun phone(id: String, name: String, game: Boolean = false) = CodeTools.groupOf(CodeApp(id, name, isGame = game))
    private fun desktop(id: String, name: String, vararg categories: String) = CodeTools.groupOf(CodeApp("$id.desktop", name, categories.toList()))

    @Test
    fun knownAppsAreRecognisedByIdWhateverTheyAreCalled() {
        assertEquals(CodeGroup.TERMINAL, phone("com.termux", "Termux"))
        assertEquals(CodeGroup.TERMINAL, phone("com.termux.api", "Termux:API"))
        assertEquals(CodeGroup.CODE, phone("com.github.android", "GitHub"))
        assertEquals(CodeGroup.SECURITY, phone("com.azure.authenticator", "Kimlik Doğrulayıcı"))
        assertEquals(CodeGroup.NETWORK, phone("com.emanuelef.remote_capture", "PCAPdroid"))
        assertEquals(CodeGroup.NETWORK, desktop("org.wireshark.Wireshark", "Wireshark"))
        assertEquals(CodeGroup.CODE, desktop("code", "Visual Studio Code"))
        assertEquals(CodeGroup.SECURITY, desktop("kali-burpsuite", "burpsuite", "03-webapp-analysis"))
    }

    @Test
    fun freedesktopCategoriesDecideOnLinux() {
        assertEquals(CodeGroup.SECURITY, desktop("x", "Bir Şey", "System", "Security"))
        assertEquals(CodeGroup.TERMINAL, desktop("x", "Uçbirim", "System", "TerminalEmulator"))
        assertEquals(CodeGroup.TERMINAL, desktop("x", "Sistem İzleyici", "GNOME", "System", "Monitor"))
        assertEquals(CodeGroup.NETWORK, desktop("x", "Ağ İzleyici", "Network", "Monitor"))
        assertEquals(CodeGroup.CODE, desktop("x", "Kod Düzenleyici", "IDE"))
        assertEquals(CodeGroup.CODE, desktop("x", "Qt Designer", "Development", "GUIDesigner"))
        assertNull(desktop("firefox", "Firefox", "Network", "WebBrowser"))
        assertNull(desktop("transmission", "Transmission", "Network", "FileTransfer", "P2P"))
        assertNull(desktop("libreoffice-base", "LibreOffice Base", "Office", "Database"))
        assertNull(desktop("x", "Hacker Oyunu", "Game", "Development"))
    }

    @Test
    fun namesMatchOnWholeWordsOnly() {
        assertEquals(CodeGroup.NETWORK, phone("a.b", "Hızlı VPN"))
        assertEquals(CodeGroup.NETWORK, phone("a.b", "WiFi Analizörü"))
        assertEquals(CodeGroup.CODE, phone("a.b", "Python öğren"))
        assertEquals(CodeGroup.CODE, phone("a.b", "Kod Düzenleyici"))
        assertEquals(CodeGroup.CODE, phone("a.b", "Code Editor"))
        assertEquals(CodeGroup.CODE, phone("a.b", "Mobil IDE"))
        for (name in listOf("QR Code Okuyucu", "Karekod Okuyucu", "Cartoon Network", "Otobüs Terminali", "Digital Saat", "Shell", "WiFi Şifrem", "")) {
            assertNull(name, phone("a.b", name))
        }
        assertNull(phone("a.b", "Cyber Hunter", game = true))
    }

    @Test
    fun toolboxGroupsSortsAndOffersOnlyWhatIsMissing() {
        val apps = listOf(
            CodeApp("com.whatsapp", "WhatsApp"),
            CodeApp("org.connectbot", "ConnectBot"),
            CodeApp("com.termux", "Termux"),
            CodeApp("com.sonelli.juicessh", "çok iyi SSH"),
            CodeApp("com.foxdebug.acode", "Acode"),
        )
        val box = CodeTools.build(apps, CodeSuggestions.android) { it }
        assertEquals(listOf(CodeGroup.TERMINAL, CodeGroup.CODE), box.sections.map { it.group })
        assertEquals(listOf("çok iyi SSH", "ConnectBot", "Termux"), box.sections.first().apps.map { it.name })
        assertEquals(4, box.count)
        assertEquals("4 kurulu araç", box.summary)
        val offered = box.suggestions.map { it.name }
        assertFalse("Termux is installed", "Termux" in offered)
        assertFalse("The paid Acode counts as Acode", "Acode" in offered)
        assertTrue("Aegis" in offered)

        val empty = CodeTools.build(emptyList<CodeApp>(), CodeSuggestions.linux) { it }
        assertEquals(CodeSuggestions.linux, empty.suggestions)
        assertTrue(empty.summary.startsWith("Kurulu araç bulunamadı"))
    }

    @Test
    fun everySuggestionLandsOnItsOwnShelfAndOpensAStorePage() {
        for (s in CodeSuggestions.android + CodeSuggestions.linux) {
            assertEquals(s.name, s.group, CodeTools.groupOf(CodeApp(s.id, s.name)))
            assertTrue(s.url, s.url.startsWith("https://") && s.id in s.url)
            assertTrue(s.about, s.about.length <= 48)
        }
        for (list in listOf(CodeSuggestions.android, CodeSuggestions.linux)) {
            assertEquals("a tool for every shelf", CodeGroup.entries.toSet(), list.map { it.group }.toSet())
        }
    }

    @Test
    fun highlightingKeepsEveryCharacter() {
        val line = """    if (name == "a \" b") return 0x40 // son"""
        assertEquals(line, CodeSheet.highlight(line).joinToString("") { it.text })
        assertEquals(
            listOf(CodeInk.KEYWORD, CodeInk.TEXT, CodeInk.KEYWORD, CodeInk.NUMBER, CodeInk.COMMENT),
            CodeSheet.highlight(line).filter { it.ink != CodeInk.PLAIN }.map { it.ink },
        )
        assertEquals(CodeToken("Tool", CodeInk.TYPE), CodeSheet.highlight("Tool(1)").first())
        assertEquals(CodeToken("hold", CodeInk.CALL), CodeSheet.highlight("hold()").first())
        assertTrue(CodeSheet.lines.size > 50)
        assertTrue(CodeSheet.lines.all { line2 -> line2.none { it.text.isEmpty() } })
        assertEquals("an unclosed string must not run past the line", "\"abc\\", CodeSheet.highlight("\"abc\\").joinToString("") { it.text })
    }

    @Test
    fun buttonsStayReadable() {
        fun channel(v: Int): Double = (v / 255.0).let { if (it <= 0.03928) it / 12.92 else Math.pow((it + 0.055) / 1.055, 2.4) }
        fun luminance(c: Int) = 0.2126 * channel(c shr 16 and 0xFF) + 0.7152 * channel(c shr 8 and 0xFF) + 0.0722 * channel(c and 0xFF)
        fun contrast(a: Int, b: Int) = (maxOf(luminance(a), luminance(b)) + 0.05) / (minOf(luminance(a), luminance(b)) + 0.05)
        assertTrue(contrast(CodeTheme.ACCENT, -1) >= 4.5)
        for (page in listOf(CodeTheme.PAGE_TOP, CodeTheme.PAGE_BOTTOM)) {
            for (group in CodeGroup.entries) assertTrue(contrast(CodeTheme.shelf(group), page) >= 4.5)
        }
    }
}
