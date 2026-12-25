package com.liquidglass.tini

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WordsTest {
    @Test fun numberWordsBecomeDigits() {
        assertEquals("25 dakika", Words.digits("yirmi bes dakika"))
        assertEquals("7 bucuga", Words.digits("yedi bucuga"))
        assertEquals("8 ceyrek kala", Words.digits("sekize ceyrek kala"))
        assertEquals("bir alarm kur", Words.digits("bir alarm kur"))
        assertEquals("1 saat sonra", Words.digits("bir saat sonra"))
    }

    @Test fun coloursAreRead() {
        assertEquals(listOf("#7B3FD1", "#FF8A1F"), Words.colors("mordan turuncuya geçsin"))
        assertEquals(2, Words.colors("koyu mavi ve mavi").size)
        assertTrue(Words.isColor("mavi"))
        assertEquals("#FFFFFF", Words.readable("#ffffff"))
    }

    @Test fun scenesAreRead() {
        assertEquals("#FF7A3D", Words.scene("gün batımı renklerine boya")!!.bottom)
        assertEquals("#FFC38A", Words.scene("Gün doğumu olsun")!!.main)
        assertEquals("gibi yap", Words.withoutScenes(Words.fold("Deniz gibi yap")))
        // Neither "geçen" nor "geçir" is a night.
        for (s in listOf("mordan turuncuya geçen bir renk", "maviye geçir", "bugünü göster", "çok güzel olsun")) assertEquals(s, null, Words.scene(s))
    }

    @Test fun lettersAreFolded() {
        assertEquals("isigi ac", Words.fold("Işığı AÇ!"))
        assertEquals("wi fi i", Words.fold("Wi-Fi'ı"))
    }
}
