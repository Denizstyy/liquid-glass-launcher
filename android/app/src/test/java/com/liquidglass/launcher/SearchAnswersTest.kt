package com.liquidglass.launcher

import com.liquidglass.launcher.data.search.PhoneSetting
import com.liquidglass.launcher.data.search.SearchAnswers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchAnswersTest {

    private fun value(query: String) = SearchAnswers.answer(query)?.value

    @Test fun sums() {
        assertEquals("84", value("12*7"))
        assertEquals("12 × 7", SearchAnswers.answer("12*7")?.question)
        assertEquals("45", value("250'nin yüzde 18'i"))
        assertNull(value("5/0"))
    }

    @Test fun functions() {
        assertEquals("12", value("karekök 144"))
        assertEquals("12", value("144'ün karekökü"))
        assertEquals("√144", SearchAnswers.answer("sqrt 144")?.question)
        assertEquals("√(9 + 16)", SearchAnswers.answer("√(9+16)")?.question)
        assertEquals("5", value("√(9+16)"))
        assertEquals("13", value("karekök 16 + 9"))
        assertEquals("0,5", value("sin 30"))
        assertEquals("0,5", value("SIN(30)"))
        assertEquals("0", value("sin(180)"))
        assertEquals("0,5", value("cos 60"))
        assertEquals("1", value("tan(45)"))
        assertNull(value("tan 90"))
        assertEquals("3", value("log 1000"))
        assertEquals("6,283185", value("2pi"))
        assertEquals("6,283185", value("2*pi"))
        assertEquals("8", value("2 karekök 16"))
        assertNull(value("karekök -4"))
        assertNull(value("log 0"))
        assertNull(value("3 cos"))
    }

    @Test fun units() {
        assertEquals("3,106856 mil", value("5 km kaç mil"))
        assertEquals("8,04672 km", value("5 mil"))
        assertEquals("25,4 cm", value("10 inç"))
        assertEquals("25,4 cm", value("10 in to cm"))
        assertEquals("3,937008 inç", value("10 cm in"))
        assertEquals("37,77778 °C", value("100 f"))
        assertEquals("212 °F", value("100 c to f"))
        assertEquals("-40 °F", value("-40 c f"))
        assertEquals("1.500 g", value("1,5 KG = gram"))
        assertEquals("1,5 kg", value("1.500 g kaç kg"))
        assertEquals("120 dakika", value("2 saat kaç dakika eder?"))
        assertEquals("5.000 m²", value("5 dönüm m2"))
        assertEquals("90 km/sa", value("25 m/s km/h"))
        assertEquals("5 mil", SearchAnswers.answer("5 mil")?.question)
    }

    @Test fun numberBases() {
        assertEquals("255", value("0xFF"))
        assertEquals("10", value("0b1010"))
        assertEquals("0xFF", value("255 hex"))
        assertEquals("0b101", value("5 ikilik"))
    }

    @Test fun ordinarySearchesGetNoAnswer() {
        for (query in listOf("", "5", "5 km", "saat", "2048", "5 kg km", "1/2/2026", "0532 123 45 67", "mil", "7 zip", "in 5", "9gag", "3 in 1", "f 5", "1 in 5")) {
            assertNull(query, value(query))
        }
    }

    @Test fun findsPagesOfTheSettings() {
        assertEquals(PhoneSetting.WIFI, PhoneSetting.search("wifi").first())
        assertEquals(PhoneSetting.WIFI, PhoneSetting.search("Wİ-Fİ ayarları").first())
        assertEquals(PhoneSetting.DISPLAY, PhoneSetting.search("parlak").first())
        assertEquals(PhoneSetting.BATTERY, PhoneSetting.search("sarj").first())
        assertEquals(PhoneSetting.ACCESSIBILITY, PhoneSetting.search("erişil").first())
        assertTrue(PhoneSetting.ALL in PhoneSetting.search("ayarlar"))
        assertTrue(PhoneSetting.LAUNCHER in PhoneSetting.search("ayarlar"))
        assertEquals(emptyList<PhoneSetting>(), PhoneSetting.search("w"))
        assertEquals(emptyList<PhoneSetting>(), PhoneSetting.search("trendyol"))
    }

    @Test fun anythingCanBeTyped() {
        val parts = listOf("1", "0", "9999999999", "12,5", ".", ",", "+", "-", "*", "/", "^", "%", "(", ")", "!", " ", "mil", "km", "kg", "°", "c", "sin", "log", "kök", "sqrt", "pi", "=", "ş", "😀", "@", "a.com", "x", "in", "\u0000")
        repeat(30_000) { seed ->
            val random = kotlin.random.Random(seed)
            val query = (0..random.nextInt(9)).joinToString("") { parts.random(random) }
            try {
                com.liquidglass.launcher.data.search.SearchAnswers.answer(query)
                com.liquidglass.launcher.data.search.DirectAction.of(query)
                com.liquidglass.launcher.data.search.PhoneSetting.search(query)
                com.liquidglass.launcher.data.search.LauncherSetting.search(query)
            } catch (e: Throwable) {
                throw AssertionError("“$query”: $e", e)
            }
        }
    }
}
