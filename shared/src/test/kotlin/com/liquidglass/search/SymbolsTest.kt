package com.liquidglass.search

import com.liquidglass.tini.Words
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SymbolsTest {
    private fun find(q: String) = Symbols.search(q, 8).map { it.symbol }

    @Test fun findsByTurkishName() {
        assertEquals("🚀", find("roket").first())
        assertTrue(find("kalp").toString(), "❤" in find("kalp").first() || "♥" in find("kalp").first())
        assertTrue(find("ok").toString(), find("ok").any { it in listOf("→", "←", "↑", "↓", "➡", "⬆", "⬇", "⬅", "➡️") })
    }

    @Test fun findsByEnglishNameAndWithoutTurkishLetters() {
        assertEquals("🚀", find("rocket").first())
        assertEquals(find("güneş"), find("gunes"))
        assertEquals("🚀", find("emoji roket").first())
    }

    @Test fun shortOrUnknownTextFindsNothing() {
        listOf("", "r", "  ", "zzzzqq", "emoji").forEach { assertEquals(it, emptyList<String>(), find(it)) }
    }

    @Test fun listIsFoldedLikeTheQuery() {
        Symbols.all.forEach { s -> assertTrue(s.name, Words.fold(s.name).let { it.isEmpty() || "$it;" in s.names }) }
    }
}
