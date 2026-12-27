package com.liquidglass.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.file.Files

class CurrencyTest {
    private val xml = """<gesmes:Envelope><Cube><Cube time='2026-12-24'><Cube currency='USD' rate='1.1000'/><Cube currency='TRY' rate='55.0000'/><Cube currency='GBP' rate='0.8800'/></Cube></Cube></gesmes:Envelope>"""
    private val dir: File = Files.createTempDirectory("rates").toFile()
    private var now = 1_000_000_000_000L
    private var fetches = 0
    private var online = true
    private fun rates() = CurrencyRates(File(dir, "rates.xml"), clock = { now }) {
        fetches++
        if (online) xml else throw IOException("yok")
    }

    @Test fun recognisesMoneyQuestions() {
        mapOf(
            "100 usd to try" to Money.Question(100.0, "USD", "TRY"),
            "100 dolar kaç tl eder?" to Money.Question(100.0, "USD", "TRY"),
            "1.250,50 € kaç lira" to Money.Question(1250.5, "EUR", "TRY"),
            "\$20" to Money.Question(20.0, "USD", "TRY"),
            "50 sterlin" to Money.Question(50.0, "GBP", "TRY"),
            "100 tl" to Money.Question(100.0, "TRY", "USD"),
            "10 chf in eur" to Money.Question(10.0, "CHF", "EUR"),
        ).forEach { (text, question) -> assertEquals(text, question, Money.parse(text)) }
        listOf("10 kg in lbs", "usd", "100", "firefox", "10 usd to kg", "10 try to try").forEach { assertNull(it, Money.parse(it)) }
    }

    @Test fun convertsThroughEuro() {
        val answer = rates().convert(Money.Question(100.0, "USD", "TRY"))!!
        assertEquals("5.000 TRY", answer.text)
        assertEquals("5000", answer.copy)
        assertEquals("100 USD · Avrupa Merkez Bankası kuru, 24.12.2026", answer.detail)
        assertNull(rates().convert(Money.Question(1.0, "XXX", "TRY")))
    }

    @Test fun downloadsOnceAndKeepsWorkingOffline() {
        rates().convert(Money.Question(1.0, "USD", "TRY"))
        assertNotNull(rates().convert(Money.Question(1.0, "EUR", "TRY")))
        assertEquals(1, fetches)
        now += 24 * 3_600_000L
        online = false
        val later = rates()
        assertNotNull(later.convert(Money.Question(1.0, "USD", "TRY")))
        assertNotNull(later.convert(Money.Question(2.0, "USD", "TRY")))
        assertEquals("a failed download is not repeated at every key", 2, fetches)
    }

    @Test fun offlineWithoutRatesGivesNothing() {
        online = false
        assertNull(rates().convert(Money.Question(1.0, "USD", "TRY")))
    }

    @Test fun answersThatAreNotRatesAreNotKept() {
        val portal = CurrencyRates(File(dir, "p.xml"), clock = { now }) { "<html>Giriş yap</html>" }
        assertNull(portal.convert(Money.Question(1.0, "USD", "TRY")))
        assertEquals(false, File(dir, "p.xml").exists())
    }
}
