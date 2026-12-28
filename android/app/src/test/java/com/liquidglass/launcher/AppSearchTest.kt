package com.liquidglass.launcher

import com.liquidglass.launcher.data.apps.AppSearchEngine
import com.liquidglass.launcher.model.AppCategory
import com.liquidglass.launcher.model.AppInfo
import org.junit.Assert.assertEquals
import org.junit.Test

class AppSearchTest {

    private fun app(label: String, pkg: String = "com.example.app") = AppInfo(
        key = "$pkg/$label", packageName = pkg, className = label, label = label, category = AppCategory.entries.first(),
        isSystemApp = false, firstInstallTime = 0, lastUpdateTime = 0,
    )

    @Test fun normalizingIgnoresCaseAccentsAndTurkishLetters() {
        assertEquals("isik", AppSearchEngine.normalize(" IŞIK "))
        assertEquals("istanbul", AppSearchEngine.normalize("İstanbul"))
        assertEquals("cografya", AppSearchEngine.normalize("Coğrafya"))
        assertEquals("cafe resume", AppSearchEngine.normalize("Café Résumé"))
        assertEquals("cafe", AppSearchEngine.normalize("Cafe\u0301"))
        assertEquals("kamera 2", AppSearchEngine.normalize("Kamera 2\t"))
        assertEquals("фото", AppSearchEngine.normalize("Фото"))
        assertEquals("", AppSearchEngine.normalize("  "))
    }

    @Test fun namesRankBeforePackages() {
        val apps = listOf(app("Notlar", "com.kamera.notes"), app("Fotoğraf Kamerası"), app("Kamera"))
        val found = AppSearchEngine.search("kam", apps)
        assertEquals(listOf("Kamera", "Fotoğraf Kamerası", "Notlar"), listOfNotNull(found.bestMatch).plus(found.others).map { it.label })
    }

    @Test
    fun libraryOrdersLettersTheTurkishWay() {
        val apps = listOf("Zil", "Çizim", "Cüzdan", "Şarkı", "Saat", "İşler", "Izgara", "Ödeme", "Oyun", "Übersicht", "1Password")
            .map { app(it, "com.example." + it.hashCode()) }
        val letters = com.liquidglass.launcher.data.apps.AppLibraryBuilder.build(apps).alphabetical.map { it.letter }
        assertEquals(listOf("C", "Ç", "I", "İ", "O", "Ö", "S", "Ş", "Ü", "Z", "#"), letters)
    }

    @Test fun oneWrongLetterIsForgiven() {
        val apps = listOf("WhatsApp", "Notlar", "Hesap Makinesi", "Harita").map { app(it) }
        fun best(query: String) = AppSearchEngine.search(query, apps).bestMatch?.label
        for (typed in listOf("whatsaap", "watsapp", "whaatsapp", "whtasapp", "whatzapp", "whatsappp")) assertEquals(typed, "WhatsApp", best(typed))
        assertEquals("Hesap Makinesi", best("hesao"))
        assertEquals("Hesap Makinesi", best("makinw"))
        assertEquals("what is typed right comes first", "Harita", best("hari"))
        for (typed in listOf("telefon", "xyz", "no7", "mzzz", "kamera")) assertEquals(typed, null, best(typed))
    }
}
