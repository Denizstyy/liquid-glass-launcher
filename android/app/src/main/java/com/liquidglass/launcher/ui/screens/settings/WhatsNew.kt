package com.liquidglass.launcher.ui.screens.settings

import androidx.compose.runtime.Composable

/** What each release brought, newest first. A test keeps the first one at the version being built. */
internal val NEWS: List<Pair<String, List<Tip>>> = listOf(
    "1.67.0" to listOf(
        Tip("Kelime Kartları widget'ı", "Her satıra “apple = elma” gibi yaz ya da tablodan yapıştır; ana ekrandan çalış. Bildiklerin 1, 3, 7, 14, 30 gün sonra, bilemediklerin hemen yeniden sorulur."),
        Tip("Tini ekran süreni biliyor", "“Bugün telefona ne kadar baktım”, “en çok hangi uygulamayı kullandım” diye sor ya da “YouTube'a 30 dakika sınır koy” de."),
        Tip("Açmadığın uygulamalar", "Ekran Süresi penceresinden bak: bir aydır açmadığın uygulamalar, ne kadar yer tuttukları ve Kaldır düğmesi bir arada."),
        Tip("Bugün widget'ı daha çok şey biliyor", "Bugün sorulacak kartların ve daha yapmadığın alışkanlıkların da orada yazar."),
        Tip("Büyük yazıda düğmeler", "Yazı boyutu büyükken düğmelerin son sözcüğü kaybolmuyor; sığmayan yazı küçülüyor."),
    ),
    "1.66.0" to listOf(
        Tip("Not Ortalaması widget'ı", "Derslerini ve notlarını yaz; ortalamanı ve geçmek için finalden kaç alman gerektiğini gör. Tini'ye “ortalamam kaç” diye de sorabilirsin."),
        Tip("Ekran Süresi widget'ı", "Bugün ekrana ne kadar baktığını, dünü ve en çok kullandığın uygulamaları gösterir. Kullanım erişimini sen verince çalışır; hiçbir şey telefondan çıkmaz."),
        Tip("Günlük uygulama sınırı", "Ekran Süresi widget'ına dokununca haftan çubuklarla görünür. Bir uygulamaya dokunup sınır koyarsan, süre dolduğunda ana ekrandan açmadan önce sorulur."),
    ),
    "1.65.0" to listOf(
        Tip("Güvenli açılış", "Ana ekran açılırken art arda çökerse, Liquid Glass uygulama widget'ları olmadan ve sade camla açılır; tek dokunuşla geri alırsın."),
        Tip("Çökme raporu", "Son çökmenin raporu telefonda kalır; Ayarlar › Sistem'den istersen paylaşırsın."),
        Tip("Ders hatırlatma", "Ders Programı widget'ına dokun: istersen günün ilk dersinden, istersen her dersten kısa süre önce bildirim gelir."),
        Tip("Paylaşınca ana ekrana", "Başka bir uygulamada Paylaş'a basıp Liquid Glass'ı seç: metin Yapılacaklar listene ya da notuna eklenir."),
        Tip("Listeni paylaş", "Not, Yapılacaklar ve Ders Programı pencerelerindeki Paylaş, içindekileri arkadaşına gönderir."),
    ),
    "1.64.0" to listOf(
        Tip("En büyük yazıda da rahat", "Küçük Yapılacaklar widget'ında ödevin adı yer bulur; günü yaklaşınca adı turuncu, geçince kırmızı olur."),
    ),
    "1.63.0" to listOf(
        Tip("Yan çevirince daha büyük ikonlar", "Telefonu yan tuttuğunda dock incelir, ikonlara ve widget'lara daha çok yer kalır. Döndürmeyi Ayarlar › Ana Ekran'dan açabilirsin."),
    ),
    "1.62.0" to listOf(
        Tip("Ekran okuyucu widget'ları tanır", "Kişiler, dünya saati, geri sayım ve telefon durumu artık adsız okunmaz; düzenlerken her widget kendi adıyla söylenir."),
    ),
    "1.61.0" to listOf(
        Tip("Ayarlar büyük yazıda da okunur", "Seçenekler, widget seçici ve küçük saat, büyük yazı boyutunda kesilmeden sığar."),
    ),
    "1.60.0" to listOf(
        Tip("Büyük yazı daha rahat okunur", "Telefonda yazı boyutunu büyüttüğünde ya da widget'ı küçülttüğünde başlıklar artık kesilmez, adlara da daha çok yer kalır."),
    ),
    "1.59.0" to listOf(
        Tip("Bazı uygulamalar kilit ekranında sussun", "Ayarlar › Kilit Ekranı › İçeriği gizlenecek uygulamalar: seçtiklerinin bildirimi görünür, ne yazdığı görünmez."),
        Tip("Ne kadar çalıştığını gör", "Çalışma widget'ı bugünkü ve son yedi gündeki süreni yazar. Tini'ye “bugün ne kadar çalıştım” diye de sorabilirsin."),
    ),
    "1.58.0" to listOf(
        Tip("Kişiler widget'ı", "Sık aradıklarını ana ekrana koy; dokununca telefon uygulaması numarayla açılır. Adlarını aramaya da yazabilirsin."),
        Tip("Tini alışkanlıklarını bilir", "“Alışkanlıklarım neler” diye sor ya da “su iç alışkanlığını yaptım” de; bugünü işaretler."),
    ),
    "1.57.0" to listOf(
        Tip("Arama motorunu seç", "Web araması Google, DuckDuckGo ya da Yandex'te açılabilir: Ayarlar › Arama."),
        Tip("Her gün başka duvar kağıdı", "Ayarlar › Görünüm › Hazır duvar kağıtları › Her gün başka biri."),
        Tip("Titreşimi kapat", "Ayarlar › Ana Ekran › Titreşim."),
        Tip("Alışkanlıklar widget'ı", "Her gün yapacaklarını yaz, yaptıkça dokun; kaç gündür aksatmadığını görürsün."),
    ),
    "1.56.0" to listOf(
        Tip("Çalışma widget'ı", "25, 45 ya da 60 dakika seç: süre bitene kadar dikkat dağıtan uygulamalar açılmadan önce sorar, sonunda saat uygulaman çalar."),
        Tip("Takvim simgesi günü gösterir", "Takvim uygulaması ya da ikon paketin destekliyorsa simgede bugünün sayısı yazar."),
    ),
    "1.55.0" to listOf(
        Tip("Arama okula yardım eder", "Aramaya yaz: ortalama 70 85 90, ebob 12 18, çarpanlar 360, 3x+5=20, zar at, kura Ali, Ayşe."),
        Tip("Fotoğraf widget'ı", "Galerinden seçtiğin bir resim ana ekranda cam çerçevede durur. Widget ekle, Fotoğraf."),
    ),
    "1.54.0" to listOf(
        Tip("Kilit ekranında ders", "Şimdiki ya da sıradaki ders ve bugünkü iş sayısı: Ayarlar › Kilit Ekranı › Ders ve bugünün işleri."),
        Tip("Klasöre toplu ekleme", "Klasörü aç, Uygulama ekle'ye dokun ve istediklerini seç."),
    ),
    "1.53.0" to listOf(
        Tip("Bugün widget'ı", "Şu anki dersin, yarına kadar bitecek işlerin, alarmın ve geri sayımların tek yerde."),
        Tip("Hazır duvar kağıtları", "Camın güzel göründüğü 12 duvar kağıdı: Ayarlar › Görünüm › Hazır duvar kağıtları."),
    ),
    "1.52.0" to listOf(
        Tip("Yarını hatırlat", "Yapılacaklar'ı aç, \"Yarını hatırlat\"ı aç: günü yarın olan işler akşam 19.00'da bildirilir."),
    ),
    "1.51.0" to listOf(
        Tip("Notların aramada", "Notlar, yapılacaklar ve ders programı da aranır: \"fizik\" yaz, ödevini ve dersin gününü gör."),
    ),
    "1.50.0" to listOf(
        Tip("Ödevlerin günü var", "Yapılacaklar'a \"Fizik ödevi 15 ocak\" yaz: kaç gün kaldığı görünür, en yakını en üste çıkar."),
    ),
    "1.49.0" to listOf(
        Tip("Odak modu", "Ayarlar, Ana Ekran: dikkatini dağıtan uygulamaları seç. Açılmadan önce sorar; istersen yalnızca ders saatlerinde."),
    ),
    "1.48.0" to listOf(
        Tip("Ekran okuyucuyla daha rahat", "TalkBack bir pencere açıkken artık arkadaki simgelere gitmez, pencereyi de doğrudan kapatabilir."),
    ),
    "1.47.0" to listOf(
        Tip("Tini'ye derslerini sor", "\"yarın hangi dersler var\", \"ders ne zaman bitiyor\" de; Ders Programı widget'ından okur."),
        Tip("Listene ekletsene", "\"yapılacaklara süt ekle\" ya da \"yapılacaklarım neler\" de. \"Ekranı kilitle\" de artık çalışır."),
    ),
    "1.46.0" to listOf(
        Tip("Mobil veri korunur", "Tini'nin dil modeli (1,3 GB) mobil veriyle artık sormadan inmez; istersen Wi-Fi'yi bekler."),
    ),
    "1.45.0" to listOf(
        Tip("Tini yeni ayarları öğrendi", "\"simgeleri yuvarlak yap\", \"vurgu rengini mor yap\", \"sayfa geçişi küp olsun\" de; beğenmezsen \"geri al\"."),
    ),
    "1.44.0" to listOf(
        Tip("Zamanlayıcı widget'ı", "Çalışırken 25, çay için 5: dakikaya dokun, saat uygulaması saysın."),
    ),
    "1.43.0" to listOf(
        Tip("Çift dokunma senin", "Boş yere iki kez dokununca ekran kilitlensin, fener yansın ya da Tini açılsın: Ayarlar › Ana Ekran."),
    ),
    "1.42.0" to listOf(
        Tip("Kontroller widget'ı", "Fener, titreşim, Wi-Fi, ses, kamera ve ekranı kilitleme tek dokunuşta."),
    ),
    "1.41.0" to listOf(
        Tip("Tini'yi rahat oku", "Yanıt yazılırken yukarı kaydırınca sohbet artık seni en alta geri götürmez."),
        Tip("Güncelleme kendiliğinden iniyor", "Wi-Fi'dayken yeni sürüm artık gerçekten kendisi iner; sana yalnızca yüklemeyi onaylamak kalır."),
    ),
    "1.40.0" to listOf(
        Tip("Ders programı", "Yeni widget: günün derslerini, şu anki dersi ve bitmesine kalan süreyi gösterir."),
    ),
    "1.39.0" to listOf(
        Tip("Kısayollar aramada", "\"yeni sekme\" ya da bir sohbetin adını yaz: uygulamaların kısayolları da bulunur."),
    ),
    "1.38.0" to listOf(
        Tip("Şarkının neresindesin?", "Müzik kartı geçen süreyi gösterir; çizgiye dokunup ya da sürükleyip şarkıda gezebilirsin."),
        Tip("Renkli klasörler", "Bir klasörü aç, altındaki renklerden birini seç."),
    ),
    "1.37.0" to listOf(
        Tip("Arama ve kütüphane seni tanıyor", "En çok açtığın uygulamalar aramada ve kategorilerde öne geçer."),
    ),
    "1.36.0" to listOf(
        Tip("Yapılacaklar widget'ı", "Her satıra bir iş yaz, bitince üstüne dokun."),
        Tip("Düzeltme", "Başka bir uygulamadan eklediğin widget'tan o uygulamanın da haberi oluyor."),
    ),
    "1.35.0" to listOf(
        Tip("Öneriler widget'ı", "O saatlerde en çok açtığın uygulamaları gösterir. Hepsi telefonunda kalır."),
    ),
    "1.34.0" to listOf(
        Tip("Yenilikler sayfası", "Güncellemeden sonra ana ekrandan, her zaman Ayarlar › Sistem'den açılır."),
        Tip("Düzeltme", "Ana ekrandaki güncelleme kartının yazıları artık ortada duruyor."),
    ),
    "1.33.0" to listOf(
        Tip("Bildirim düğmeleri", "“Okundu”, “Yanıtla” gibi düğmeler kilit ekranında ve uygulama menüsünde. Kilit ekranında kartı okla genişlet."),
    ),
    "1.32.0" to listOf(
        Tip("Vurgu rengi", "Sekiz renk ya da duvar kağıdının rengi: Ayarlar › Görünüm."),
        Tip("Sayfa geçişleri", "Küp, derinlik, solma: Ayarlar › Animasyonlar."),
        Tip("Düzeltme", "Düzenlemeyi bitirdikten sonra da taşıma geri alınabilir."),
    ),
    "1.31.0" to listOf(
        Tip("Zamanlayıcı, alarm, tarih", "Aramaya “10 dk”, “alarm 7.30” ya da “1 haziran” yaz."),
        Tip("Etiketlerin boyutu ve rengi", "Ayarlar › Ana Ekran."),
    ),
    "1.30.0" to listOf(
        Tip("İkinci uygulamalar", "Telefonun klonladığı uygulamalar ve iş uygulamaları mavi 2 işaretiyle görünür."),
        Tip("Sade cam", "Pil tasarrufunda cam sadeleşir, telefon daha az yorulur."),
        Tip("Hatayı affeden arama", "Bir harf yanlış yazılsa da uygulama bulunur."),
    ),
    "1.29.0" to listOf(
        Tip("Uygulama kilidi", "Simgeye uzun bas, Kişiselleştir, Kilitle."),
        Tip("Kategoriye göre klasörle", "Düzenlerken Sayfalar'dan."),
    ),
    "1.28.0" to listOf(Tip("Widget yığını", "Widget'ı aynı boydaki bir widget'ın üstüne bırak; kaydırınca değişirler.")),
    "1.27.0" to listOf(Tip("Düzeltme", "Başka uygulamaların widget'larındaki düğmeler artık çalışıyor.")),
    "1.26.0" to listOf(Tip("Büyük klasör", "İçindekiler ana ekrandan tek dokunuşla açılır.")),
    "1.25.0" to listOf(Tip("İpuçları", "Ayarlar › Sistem › İpuçları.")),
    "1.24.0" to listOf(
        Tip("Kategorini kendin seç", "Kütüphanede yanlış yerde duran uygulamaya uzun bas."),
        Tip("Son Yüklenenler", "Kütüphanenin en başında."),
    ),
    "1.23.0" to listOf(Tip("Numara, e-posta, site", "Aramaya yazınca hemen kullanılır.")),
    "1.22.0" to listOf(Tip("Not, Geri Sayım, Telefon Durumu", "Üç yeni widget.")),
    "1.20.0" to listOf(Tip("Birkaç simge birden", "Düzenlerken simgelere dokunup hepsini taşı.")),
    "1.19.0" to listOf(Tip("Kendi ikonun", "Simgeye uzun bas, Kişiselleştir, İkonu Değiştir.")),
    "1.18.0" to listOf(Tip("İkon görünümleri", "Koyu, saydam ve tonlu: Ayarlar › Ana Ekran.")),
    "1.16.0" to listOf(Tip("Önceki ana ekranlar", "Ana ekranının eski hâllerine Ayarlar › Yedekleme'den dön.")),
    "1.13.0" to listOf(Tip("Gizle ve yeniden adlandır", "Uygulamanın menüsünden.")),
    "1.12.0" to listOf(Tip("Uygulama menüsü", "Simgeye uzun basınca kısayolları açılır.")),
)

@Composable
fun WhatsNewSheet(onDismiss: () -> Unit) = TipList("Yenilikler", NEWS, onDismiss)
