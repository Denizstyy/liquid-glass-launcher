package com.liquidglass.tini

import com.liquidglass.tini.DeviceCommand.Alarm
import com.liquidglass.tini.DeviceCommand.Battery
import com.liquidglass.tini.DeviceCommand.Brightness
import com.liquidglass.tini.DeviceCommand.Call
import com.liquidglass.tini.DeviceCommand.LockScreen
import com.liquidglass.tini.DeviceCommand.Media
import com.liquidglass.tini.DeviceCommand.MediaKey
import com.liquidglass.tini.DeviceCommand.PowerOff
import com.liquidglass.tini.DeviceCommand.Radio
import com.liquidglass.tini.DeviceCommand.Restart
import com.liquidglass.tini.DeviceCommand.Search
import com.liquidglass.tini.DeviceCommand.Site
import com.liquidglass.tini.DeviceCommand.Sleep
import com.liquidglass.tini.DeviceCommand.Switch
import com.liquidglass.tini.DeviceCommand.Timer
import com.liquidglass.tini.DeviceCommand.Volume
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDateTime

/** What people type to a phone or a computer, and what must be left to the model. */
class CommandsTest {
    /** A Wednesday. */
    private val noon = LocalDateTime.of(2026, 7, 15, 12, 30)

    private fun check(vararg cases: Pair<String, DeviceCommand>) {
        val wrong = cases.mapNotNull { (text, wanted) ->
            val got = Commands.parse(text, noon)
            if (got == Commands.Parsed.Run(wanted)) null else "$text\n    wanted $wanted\n    got    $got"
        }
        assertTrue(wrong.joinToString("\n", "\n"), wrong.isEmpty())
    }

    /** What the README and the site tell people to say. */
    @Test fun documentedExamplesAreUnderstood() {
        for (
            said in listOf(
                "Yarın 7 buçuğa alarm kur", "hafta içi her gün 8'e alarm kur", "10 dakika sonra çayı hatırlat", "alarmları iptal et", "Sesi 40 yap",
                "parlaklığı azalt", "Wi-Fi'ı kapat", "Sonraki şarkı", "YouTube'da lo-fi ara", "yarın 7'ye alarm kur", "feneri yak",
            )
        ) assertTrue(said, Commands.parse(said) is Commands.Parsed.Run)
        assertNotNull(Commands.directions("eve yol tarifi"))
        for (said in listOf("144 bölü 12 kaç eder", "250'nin yüzde 18'i")) assertNotNull(said, Calculator.answer(said))
    }

    @Test fun alarms() = check(
        "Yarın 7'ye alarm kurar mısın?" to Alarm(7, 0, inDays = 1),
        "Sabah yedi buçuğa alarm kur" to Alarm(7, 30),
        "yarın 7 buçuğa alarm kur" to Alarm(7, 30, inDays = 1),
        "06:45 için alarm kur" to Alarm(6, 45),
        "Alarmı 6.15'e ayarla" to Alarm(6, 15),
        "akşam 8'e alarm kur" to Alarm(20, 0),
        "gece 11'e alarm kur" to Alarm(23, 0),
        "gece 12'ye alarm kur" to Alarm(0, 0),
        "8'i 10 geçeye alarm kur" to Alarm(8, 10),
        "sekize çeyrek kala alarm kur" to Alarm(7, 45),
        "beni sabah altıda uyandır" to Alarm(6, 0),
        "bir alarm kur saat 9'a" to Alarm(9, 0),
        "saat 17:30'da toplantıyı hatırlat" to Alarm(17, 30, "Toplantıyı"),
        "bana saat 5'te ilacı hatırlat" to Alarm(17, 0, "İlacı"),
        "7'yi çeyrek geçe alarm kur" to Alarm(7, 15),
        "öğlen 12'ye alarm kur" to Alarm(12, 0),
        "yirmi iki otuza alarm kur" to Alarm(22, 30),
    )

    @Test fun alarmDays() = check(
        "yarın 14'e alarm kur" to Alarm(14, 0, inDays = 1),
        "cuma sabah 9'a alarm kur" to Alarm(9, 0, inDays = 2),
        "çarşamba 10'a alarm kur" to Alarm(10, 0, inDays = 7),
        "çarşamba 15'e alarm kur" to Alarm(15, 0, inDays = 0),
        "öbür gün 8'e alarm kur" to Alarm(8, 0, inDays = 2),
        "cumartesi günü 10'a alarm kur" to Alarm(10, 0, inDays = 3),
        "pazar 11'de annemi aramayı hatırlat" to Alarm(11, 0, "Annemi aramayı", inDays = 4),
        "hafta içi her gün 7'ye alarm kur" to Alarm(7, 0, every = (1..5).map { DayOfWeek.of(it) }.toSet()),
        "her gün 8'e alarm kur" to Alarm(8, 0, every = DayOfWeek.entries.toSet()),
        "her pazartesi 6'ya alarm kur" to Alarm(6, 0, every = setOf(DayOfWeek.MONDAY)),
    )

    @Test fun afterMidnightTomorrowIsTheComingMorning() {
        val night = LocalDateTime.of(2026, 7, 15, 1, 10)
        val c = (Commands.parse("yarın 7'ye alarm kur", night) as Commands.Parsed.Run).command as Alarm
        assertEquals(LocalDateTime.of(2026, 7, 15, 7, 0), c.next(night))
        assertEquals(LocalDateTime.of(2026, 7, 16, 9, 0), Alarm(9, 0).next(noon))
        assertEquals(LocalDateTime.of(2026, 7, 15, 13, 0), Alarm(13, 0).next(noon))
    }

    @Test fun alarmsAreCancelled() = check(
        "alarmı iptal et" to DeviceCommand.CancelAlarms(timers = false),
        "zamanlayıcıyı durdur" to DeviceCommand.CancelAlarms(timers = true),
        "tüm alarmları kapat" to DeviceCommand.CancelAlarms(timers = false),
    )

    @Test fun timers() = check(
        "10 dakikalık zamanlayıcı kur" to Timer(600),
        "on dakika sonra çayı hatırlat" to Timer(600, "Çayı"),
        "10 dakika sonra çayı hatırlat" to Timer(600, "Çayı"),
        "yarım saat sonra beni uyandır" to Timer(1800),
        "1 saat 20 dakika zamanlayıcı kur" to Timer(4800),
        "bir buçuk saat sonra haber ver" to Timer(5400),
        "30 saniye geri say" to Timer(30),
        "yirmi beş dakikalık sayaç başlat" to Timer(1500),
    )

    @Test fun levels() = check(
        "Sesi aç" to Volume(Level.By(20)),
        "sesi kıs" to Volume(Level.By(-20)),
        "sesi biraz azalt" to Volume(Level.By(-20)),
        "sesi %40 yap" to Volume(Level.To(40)),
        "sesi yüzde elliye getir" to Volume(Level.To(50)),
        "sesi sonuna kadar aç" to Volume(Level.To(100)),
        "sesi kapat" to Volume(Level.Mute(true)),
        "sessize al" to Volume(Level.Mute(true)),
        "Parlaklığı artır" to Brightness(Level.By(20)),
        "parlaklığı 30 yap" to Brightness(Level.To(30)),
        "ekran parlaklığını kıs" to Brightness(Level.By(-20)),
        "parlaklığı sonuna kadar aç" to Brightness(Level.To(100)),
        "parlaklığı 10 azalt" to Brightness(Level.By(-10)),
    )

    @Test fun switches() = check(
        "Feneri aç" to Switch(Radio.TORCH, true),
        "el fenerini kapat" to Switch(Radio.TORCH, false),
        "feneri yak" to Switch(Radio.TORCH, true),
        "Wi-Fi'ı aç" to Switch(Radio.WIFI, true),
        "wifi kapat" to Switch(Radio.WIFI, false),
        "Bluetooth'u kapatır mısın" to Switch(Radio.BLUETOOTH, false),
        "mobil veriyi aç" to Switch(Radio.MOBILE_DATA, true),
    )

    @Test fun searches() = check(
        "YouTube'da kedi videosu aç" to Search(Site.YOUTUBE, "kedi videosu"),
        "youtube'da Barış Manço ara" to Search(Site.YOUTUBE, "Barış Manço"),
        "internette mantı tarifi ara" to Search(Site.WEB, "mantı tarifi"),
        "Google'da en yakın eczane ara" to Search(Site.WEB, "en yakın eczane"),
        "İnternette İstanbul müzeleri ara" to Search(Site.WEB, "İstanbul müzeleri"),
        "YOUTUBE'DA IŞIK HIZI ARA" to Search(Site.YOUTUBE, "IŞIK HIZI"),
        "Göbeklitepe'yi google'la" to Search(Site.WEB, "Göbeklitepe"),
        "haritada Kızılay göster" to Search(Site.MAPS, "Kızılay"),
    )

    @Test fun device() = check(
        "Pilim ne kadar?" to Battery,
        "şarjım yüzde kaç" to Battery,
        "bilgisayarı kapat" to PowerOff(),
        "telefonu yeniden başlat" to Restart(),
        "bilgisayarı uyut" to Sleep,
        "ekranı kilitle" to LockScreen,
        "bilgisayarı kilitle" to LockScreen,
        "müziği durdur" to Media(MediaKey.PAUSE),
        "şarkıyı durdurur musun" to Media(MediaKey.PAUSE),
        "müzik çal" to Media(MediaKey.PLAY),
        "Şarkı çalar mısın?" to Media(MediaKey.PLAY),
        "müziğe devam et" to Media(MediaKey.PLAY),
        "çalan şarkıyı duraklat" to Media(MediaKey.PAUSE),
        "sonraki şarkı" to Media(MediaKey.NEXT),
        "önceki şarkıya geç" to Media(MediaKey.PREVIOUS),
        "0555 123 45 67'yi ara" to Call("05551234567"),
        "112'yi ara" to Call("112"),
        "annemi ara" to Call("annemi"),
        "Ayşe'yi ara" to Call("Ayşe"),
    )

    @Test fun missingDetailsAreAsked() {
        assertTrue(Commands.parse("alarm kur", noon) is Commands.Parsed.Ask)
        assertTrue(Commands.parse("bir zamanlayıcı kur", noon) is Commands.Parsed.Ask)
    }

    @Test fun talkIsLeftToTheModel() {
        val wrong = listOf(
            "Merhaba, nasılsın?", "Bana bir hikâye anlat", "Alarm nasıl kurulur?", "Bu şarkının adı ne?", "Sesin çok güzel",
            "Sen kimsin?", "Bugün çok yorgunum, sesim kısıldı", "Teşekkürler!", "Kamerayı aç", "Saat uygulamasını aç", "Ses kaydediciyi aç",
            "Fenerbahçe maçı kaç kaç?", "Duvar kağıdımı mavi yap", "Koyu temaya geç", "Bilgisayar nasıl çalışır?", "İlham verici bir söz söyle",
            "Sesi açma", "Müziği aç", "Şarkı çalma", "Müzik ruhun gıdasıdır", "Pil neden çabuk biter?", "Bana yemek öner", "Arayı kapatmak için ne yapmalıyım?", "Hatırlıyor musun beni",
            "Kilit ekranını mor yap", "İşi bırakıp kendi işimi kurmak istiyorum", "Annem beni aramadı", "Hayatımı yeniden başlatmak istiyorum",
        ).mapNotNull { t -> Commands.parse(t, noon)?.let { "$t -> $it" } }
        assertTrue(wrong.joinToString("\n", "\n"), wrong.isEmpty())
    }

    @Test fun directions() {
        assertEquals(Search(Site.MAPS, "Kadıköy"), Commands.directions("Kadıköy'e nasıl giderim?"))
        assertNull(Commands.directions("Bu işin üstesinden nasıl gelirim?"))
    }

    @Test fun levelsStayInRange() {
        assertEquals(100, Level.By(20).from(95))
        assertEquals(0, Level.By(-20).from(5))
        assertEquals(37, Level.Mute(true).from(37))
    }
}
