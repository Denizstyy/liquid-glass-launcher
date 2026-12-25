package com.liquidglass.tini

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CalculatorTest {
    @Test fun sumsAreExact() {
        mapOf(
            "12*7" to "12 × 7 = 84",
            "144 bölü 12 kaç eder?" to "144 ÷ 12 = 12",
            "125 x 4 kac eder" to "125 × 4 = 500",
            "20 carpi 3 bolu 4 kactir" to "20 × 3 ÷ 4 = 15",
            "1.250 + 750" to "1250 + 750 = 2.000",
            "3,5 x 2" to "3,5 × 2 = 7",
            "0,1 + 0,2" to "0,1 + 0,2 = 0,3",
            "250'nin yüzde 18'i kaç?" to "250 × 18 ÷ 100 = 45",
            "(2+3)*4" to "(2 + 3) × 4 = 20",
            "2^10" to "2^10 = 1.024",
            "10 / 3" to "10 ÷ 3 = 3,333333",
            "5 eksi 8" to "5 − 8 = -3",
            "15 çarpı 15 hesapla" to "15 × 15 = 225",
        ).forEach { (q, a) -> assertEquals(q, a, Calculator.answer(q)) }
    }

    @Test fun otherTextIsNotASum() {
        listOf(
            "merhaba", "saat 7", "24-12-2026", "24/12/2026", "0555-123-45-67", "10 dakika sonra", "5/0", "3 elma", "Ses 50", "2026", "((2+3", "9^99999",
            "3 kere söyledim", "7/24 açık mı?",
        ).forEach { assertNull(it, Calculator.answer(it)) }
    }
}
