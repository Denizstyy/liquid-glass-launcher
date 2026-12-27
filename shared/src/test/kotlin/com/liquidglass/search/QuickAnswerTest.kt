package com.liquidglass.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QuickAnswerTest {
    private fun results(vararg cases: Pair<String, String>) =
        cases.forEach { (query, result) -> assertEquals(query, result, QuickAnswer.of(query)?.text) }

    @Test fun sums() = results("25 * 48" to "1.200", "12 bölü 5" to "2,4", "2^10" to "1.024", "250'nin yüzde 18'i" to "45")

    @Test fun functionsInDegrees() = results(
        "sin(45)" to "0,707107", "sqrt(256)" to "16", "log(100)" to "2", "karekök 81" to "9", "ln(e)" to "1", "cos(90)" to "0",
        "5!" to "120", "abs(-3)" to "3", "2*sin(30)+1" to "2", "atan(1)" to "45",
    )

    @Test fun constants() = results("pi" to "3,141593", "2pi" to "6,283185", "2*e" to "5,436564", "π*2" to "6,283185")

    @Test fun numberBases() = results(
        "0xFF" to "255", "0b1010" to "10", "255 hex" to "0xFF", "10 ikilik" to "0b1010", "0xFF ikilik" to "0b11111111", "0xFF + 1" to "256", "0o17" to "15",
    )

    @Test fun units() = results(
        "50 km in miles" to "31,06856 mil", "10 kg in lbs" to "22,046226 lb", "10 kilo kaç pound" to "22,046226 lb",
        "100 f to c" to "37,777778 °C", "0 °C kaç °F" to "32 °F", "5 mil kaç km eder?" to "8,04672 km", "1.000 m to km" to "1 km",
        "10 in in cm" to "25,4 cm", "12 inch cm" to "30,48 cm", "2,5 saat kaç dakikadır" to "150 dk", "90 km/h to m/s" to "25 m/sn",
        "1 gb kaç mb" to "1.000 MB", "1 gib to mib" to "1.024 MiB", "3 dönüm kaç m²" to "3.000 m²", "-40 c f" to "-40 °F",
    )

    @Test fun copiesWithoutGrouping() {
        assertEquals("1200", QuickAnswer.of("25*48")?.copy)
        assertEquals("2,4", QuickAnswer.of("12/5")?.copy)
        assertEquals("31,0685596119", QuickAnswer.of("50 km in miles")?.copy)
        assertEquals("0xFF", QuickAnswer.of("255 hex")?.copy)
    }

    @Test fun ordinaryWordsAreNotAnswered() = listOf(
        "firefox", "e", "e-posta", "log", "sin", "7", "10 kg", "10 kg to km", "10 elma to kg", "tan(90)", "sqrt(-1)", "1/0", "0x", "pie", "",
        "24-12-2026", "2026", "999!", "mail", "c f", "((((", "0xFFFFFFFFFFFFFFFFFFFF", "5 in",
    ).forEach { assertNull(it, QuickAnswer.of(it)) }

    @Test fun hostileNestingDoesNotOverflow() {
        assertNull(QuickAnswer.of("(".repeat(5_000) + "1"))
        assertNull(QuickAnswer.of("-".repeat(119) + "x"))
    }
}
