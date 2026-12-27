package com.liquidglass.launcher

import com.liquidglass.launcher.data.search.PhoneHit
import com.liquidglass.launcher.data.search.PhoneSearch
import com.liquidglass.launcher.model.LauncherSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneSearchTest {
    private val settings = LauncherSettings()
    private fun pages(query: String) = PhoneSearch.quick(query, settings).filterIsInstance<PhoneHit.Page>().map { it.title }

    @Test fun sumsUnitsAndBasesAreWorkedOut() {
        fun copy(query: String) = (PhoneSearch.quick(query, settings).first() as PhoneHit.Result).answer.copy
        assertEquals("1200", copy("25*48"))
        assertEquals("1024", copy("2^10"))
        assertEquals("255", copy("0xFF"))
        assertTrue(copy("50 km in miles").startsWith("31,06"))
    }

    @Test fun settingsPagesAreFoundByNameAndByWord() {
        assertEquals("Wi-Fi", pages("wifi").first())
        assertEquals("Pil", pages("batarya").first())
        assertEquals("Ekran", pages("PARLAKLIK").first())
        assertEquals("Liquid Glass Ayarları", pages("liquid").single())
        assertTrue(pages("w").isEmpty())
        assertTrue(pages("wifi karpuz").isEmpty())
    }

    @Test fun symbolsAreFound() {
        assertTrue(PhoneHit.Emoji("🚀", "roket") in PhoneSearch.quick("roket", settings))
    }

    @Test fun symbolsThePhoneCannotDrawAreLeftOut() {
        assertFalse(PhoneSearch.quick("roket", settings) { it != "🚀" }.any { it is PhoneHit.Emoji && it.symbol == "🚀" })
    }

    @Test fun exchangeRatesAreOfferedButOff() {
        assertFalse(settings.searchCurrency)
        assertTrue(PhoneHit.TurnOnCurrency in PhoneSearch.quick("100 usd to try", settings))
        assertFalse(PhoneHit.TurnOnCurrency in PhoneSearch.quick("100 usd to try", settings.copy(searchCurrency = true)))
        assertFalse(PhoneHit.TurnOnCurrency in PhoneSearch.quick("takvim", settings))
    }

    @Test fun switchedOffSourcesStayQuiet() {
        val off = LauncherSettings(searchAnswers = false, searchPages = false, searchEmoji = false)
        for (query in listOf("25*48", "wifi", "roket", " ")) assertEquals(query, emptyList<PhoneHit>(), PhoneSearch.quick(query, off))
    }
}
