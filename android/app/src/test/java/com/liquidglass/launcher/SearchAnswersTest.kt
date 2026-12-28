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
        for (query in listOf("", "5", "5 km", "saat", "2048", "5 kg km", "0532 123 45 67", "mil", "7 zip", "in 5", "9gag", "3 in 1", "f 5", "1 in 5")) {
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

    @Test fun daysAreCounted() {
        val today = java.time.LocalDate.of(2026, 12, 28)
        fun of(query: String) = com.liquidglass.launcher.data.search.DateAnswers.answer(query, today)?.value
        assertEquals("155 gün kaldı", of("1 Haziran"))
        assertEquals("155 gün kaldı", of("1 haziran'a kaç gün var?"))
        assertEquals("142 gün kaldı", of("19 Mayıs ne zaman"))
        assertEquals("Bugün", of("28 aralık"))
        assertEquals("Yarın", of("29 Aralık"))
        assertEquals("the next leap year", "428 gün kaldı", of("29 şubat"))
        assertEquals("Dün", of("27.12.2026"))
        assertEquals("a date, not a division", "330 gün oldu", of("1/2/2026"))
        assertEquals("a year that is named is kept", "365 gün oldu", of("28 aralık 2025"))
        assertEquals("7 Nisan 2027 Çarşamba", of("100 gün sonra"))
        assertEquals("14 Aralık 2026 Pazartesi", of("2 hafta önce"))
        for (query in listOf("31 şubat", "45 mart", "mart", "3 ay", "12.5.7", "99999 yıl sonra", "1.13.2026", "", "7 cüceler")) assertEquals(query, null, of(query))
    }

    @Test fun timersAndAlarmsAreOffered() {
        fun of(query: String) = com.liquidglass.launcher.data.search.DirectAction.ofTime(query)?.title
        assertEquals("Zamanlayıcı başlat: 10 dk", of("10 dk"))
        assertEquals("Zamanlayıcı başlat: 10 dk", of("Zamanlayıcı 10 dakika"))
        assertEquals("Zamanlayıcı başlat: 1 sa 30 dk", of("1 saat 30 dk"))
        assertEquals("Zamanlayıcı başlat: 1 dk 30 sn", of("90sn sayaç"))
        assertEquals("Alarm kur: 07.30", of("alarm 7.30"))
        assertEquals("Alarm kur: 07.30", of("07:30"))
        assertEquals("Alarm kur: 06.00", of("6 alarm"))
        for (query in listOf("7.30", "7", "25:00", "alarm", "alarm 7.75", "0 dk", "30 sa", "saat", "10 dk km", "112")) assertEquals(query, null, of(query))
    }

    @Test fun schoolSumsAreWorkedOut() {
        fun of(query: String) = com.liquidglass.launcher.data.search.SearchAnswers.answer(query)?.value
        assertEquals("81,67", of("ortalama 70 85 90"))
        assertEquals("81,67", of("70, 85, 90 ortalaması"))
        assertEquals("79", of("not ortalaması 70x2 85x3"))
        assertEquals("72,75", of("ortalama 70,5 75"))
        assertEquals("6", of("ebob 12 18"))
        assertEquals("36", of("12 ve 18 ekok"))
        assertEquals("2³ × 3² × 5", of("çarpanlar 360"))
        assertEquals("2³ × 3² × 5", of("360 asal çarpanları"))
        assertEquals("Evet, asal", of("97 asal mı?"))
        assertEquals("Hayır, 7 ile bölünür", of("91 asal mı"))
        assertEquals("x = 5", of("3x + 5 = 20"))
        assertEquals("x = −1,5", of("2x=-3"))
        assertEquals("x = 5", of("5x-3=2x+12"))
        assertEquals("x = 2 veya x = 3", of("x²-5x+6=0"))
        assertEquals("x = 2", of("x^2 - 4x + 4 = 0"))
        assertEquals("x ≈ −1,4142 veya x ≈ 1,4142", of("x²=2"))
        assertEquals("Gerçek kökü yok", of("x²+1=0"))
        for (query in listOf("ortalama", "ortalama 5", "ebob", "ebob 12", "ebob 0 5", "çarpanlar", "x=x", "3x=", "=3x", "x+=3", "2x3=6", "xbox", "x", "rastgele 9-3", "kura Ali", "zarf", "ekok 999999999999 999999999998 999999999997")) {
            assertEquals(query, null, com.liquidglass.launcher.data.search.SchoolAnswers.answer(query))
        }
    }

    @Test fun chanceIsFair() {
        fun of(query: String, seed: Int) = com.liquidglass.launcher.data.search.SchoolAnswers.answer(query, kotlin.random.Random(seed))?.value
        assertEquals((1..6).map { "$it" }.toSet(), (1..200).map { of("zar at", it) }.toSet())
        assertEquals(setOf("Yazı", "Tura"), (1..50).map { of("yazı tura", it) }.toSet())
        assertEquals(setOf("3", "4", "5"), (1..100).map { of("rastgele 3-5", it) }.toSet())
        assertEquals(setOf("Ali", "Ayşe", "İpek"), (1..100).map { of("kura Ali, Ayşe, İpek", it) }.toSet())
    }
}
