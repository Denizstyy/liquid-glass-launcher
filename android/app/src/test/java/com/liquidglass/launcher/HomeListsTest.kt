package com.liquidglass.launcher

import com.liquidglass.launcher.model.FocusMode
import com.liquidglass.launcher.ai.HomeLists
import com.liquidglass.launcher.model.BuiltInWidgetType
import com.liquidglass.launcher.model.HomeItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZonedDateTime

/** What Tini reads from the widgets on the home screen, and writes there. */
class HomeListsTest {
    private val todo = HomeItem.BuiltInWidget(id = "yap", x = 0, y = 0, spanX = 4, spanY = 2, type = BuiltInWidgetType.TODO, text = "Ekmek al\n✓ Ödev\nAnneyi ara")
    private val table = HomeItem.BuiltInWidget(id = "ders", x = 0, y = 2, spanX = 4, spanY = 2, type = BuiltInWidgetType.TIMETABLE, text = "#1\n08.30-09.10 Matematik\n09.20 Fizik\n#2\n10.00 Tarih")
    // A Monday.
    private val now = ZonedDateTime.parse("2026-12-28T08:50:00+03:00[Europe/Istanbul]")

    private fun ask(text: String, vararg widgets: HomeItem = arrayOf(todo, table)) = HomeLists.answer(text, widgets.toList(), now)

    @Test fun addsToTheList() {
        mapOf(
            "yapılacaklara süt ekle" to "süt",
            "Yapılacaklar listesine Ali'yi ara ekle" to "Ali'yi ara",
            "Yapilacaklarima kitap al ekler misin" to "kitap al",
            "yapılacaklara ekle: Fizik ödevi" to "Fizik ödevi",
            "Süt almayı yapılacaklara ekle." to "Süt almayı",
            "listeme çorap yaz" to "çorap",
            "yapılacaklara duvar kağıdı al ekle" to "duvar kağıdı al",
        ).forEach { (said, item) -> assertEquals(said, HomeLists.Answer("Yapılacaklara ekledim: $item.", "yap", item), ask(said)) }
    }

    @Test fun readsTheList() {
        listOf("yapılacaklarım neler?", "Yapılacaklar", "bugün ne yapmam lazım", "yapılacaklar listemi oku").forEach {
            assertEquals(it, "Yapılacakların: Ekmek al, Anneyi ara.", ask(it)?.text)
        }
        assertEquals("Hepsi bitmiş, listende bir şey kalmadı.", ask("yapılacaklarım neler", todo.copy(text = "✓ Ödev"))?.text)
        assertTrue(ask("yapılacaklara süt ekle", table)!!.text.startsWith("Ana ekranında Yapılacaklar widget'ı yok"))
    }

    @Test fun readsTheLessons() {
        val monday = "08.30 Matematik, 09.20 Fizik."
        listOf("bugün hangi dersler var", "derslerim neler", "bugün derslerim ne?", "ders programım", "Bugün ne ders var").forEach { assertEquals(it, "Bugün: $monday", ask(it)?.text) }
        assertEquals("Yarın: 10.00 Tarih.", ask("yarın hangi dersler var?")?.text)
        assertEquals("Yarın: 10.00 Tarih.", ask("yarın ders var mı")?.text)
        assertEquals("Salı: 10.00 Tarih.", ask("salı günü derslerim neler")?.text)
        assertEquals("Çarşamba ders yok.", ask("çarşamba ne ders var")?.text)
        listOf("ders ne zaman bitiyor", "şu an hangi ders var", "sıradaki ders ne", "bitmesine ne kadar kaldı").forEach {
            assertEquals(it, "Şu an Matematik, bitmesine 20 dakika var. Sıradaki: 09.20 Fizik.", ask(it)?.text)
        }
        assertTrue(ask("yarın hangi dersler var", todo)!!.text.startsWith("Derslerini bilmiyorum"))
    }

    @Test fun leavesTheRestAlone() {
        listOf("ders çalışmam lazım ne yapayım", "matematik dersinden kaldım", "ders çalışırken müzik aç", "notlara ekle", "yapılacak bir şey bulamıyorum", "merhaba", "bana bir ders ver", "ne yapıyorsun", "takvime ekle")
            .forEach { assertNull(it, ask(it)) }
    }

    @Test fun focusModeByWord() {
        mapOf("odak modunu aç" to FocusMode.ON, "Tini, ders moduna geç" to FocusMode.ON, "odak modunu kapatır mısın" to FocusMode.OFF, "derste odak modunu aç" to FocusMode.LESSONS)
            .forEach { (said, mode) -> assertEquals(said, mode, HomeLists.focusAsked(said)) }
        listOf("odaklanamıyorum", "yazılım modunu aç", "odak modu nedir").forEach { assertNull(it, HomeLists.focusAsked(it)) }
    }

    @Test fun habitsAreToldAndMarked() {
        val today = now.toLocalDate().toEpochDay()
        val habits = HomeItem.BuiltInWidget(id = "h", x = 0, y = 0, spanX = 4, spanY = 2, type = BuiltInWidgetType.HABITS, text = "Su iç\t${today - 1},${today - 2}\nKitap oku\t$today")
        assertEquals("Alışkanlıkların: Su iç (bugün daha yapılmadı, 2 gün üst üste), Kitap oku (bugün tamam).", ask("Alışkanlıklarım neler?", habits)?.text)
        assertEquals(0, ask("su iç alışkanlığını yaptım", habits)?.habit)
        assertEquals("Su iç", com.liquidglass.launcher.model.Habits.parse(com.liquidglass.launcher.model.Habits.done(habits.text, 0, today)).first { it.streak(today) == 3 }.name)
        assertNull(ask("kitap oku alışkanlığını işaretle", habits)?.habit)
        assertNull(ask("kitap okudum", habits))
        assertTrue("widget'ını ekleyip" in ask("alışkanlıklarım", todo)!!.text)
    }

    @Test fun peopleOfTheHomeScreenAreCalledByName() {
        val people = HomeItem.BuiltInWidget(id = "k", x = 0, y = 0, spanX = 4, spanY = 2, type = BuiltInWidgetType.PEOPLE, text = "Anne\t1\nAli Kaya\t2\nAliye\t3\nAyşe Işık\t4\nAyşe Demir\t5")
        fun called(who: String) = com.liquidglass.launcher.data.search.HomeNote.called(who, listOf(people)).map { it.number }
        assertEquals(listOf("1"), called("annemi"))
        assertEquals(listOf("2"), called("Ali'yi"))
        assertEquals(listOf("3"), called("aliyeyi"))
        assertEquals(listOf("4", "5"), called("Ayşe"))
        assertEquals(listOf("4"), called("ayse isik"))
        assertEquals(emptyList<String>(), called("Mehmet"))
    }
}
