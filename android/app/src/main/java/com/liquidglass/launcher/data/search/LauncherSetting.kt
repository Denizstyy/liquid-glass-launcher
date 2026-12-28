package com.liquidglass.launcher.data.search

import com.liquidglass.launcher.data.apps.AppSearchEngine

/** The parts of the launcher's settings, in the order they are shown. */
enum class SettingsSection(val title: String) {
    GLASS("Cam Efekti"),
    LOOK("Görünüm"),
    HOME("Ana Ekran"),
    DOCK("Dock"),
    SEARCH("Arama"),
    LOCK("Kilit Ekranı"),
    ICON_PACK("İkon Paketi"),
    MOTION("Hareket"),
    TINI("Tini AI"),
    UPDATES("Güncellemeler"),
    SYSTEM("Sistem"),
    BACKUP("Yedekleme"),
    RESET("Sıfırlama"),
}

/** The launcher's own settings as search finds them; [words] are further names people use. */
enum class LauncherSetting(val title: String, val section: SettingsSection, words: String) {
    BLUR("Bulanıklık ve cam yoğunluğu", SettingsSection.GLASS, "cam,saydamlık,kırılma,kenar parlaklığı,gürültü"),
    THEME("Koyu ve açık cam", SettingsSection.LOOK, "tema,karanlık mod,koyu tema,açık tema,görünüm"),
    ACCENT("Vurgu rengi", SettingsSection.LOOK, "renk,düğme rengi,mavi,mor,yeşil,material you"),
    WALLPAPER("Duvar kağıdı", SettingsSection.LOOK, "arka plan,aurora,hazır duvar kağıtları,gradyan,her gün duvar kağıdı"),
    GRID("Izgara", SettingsSection.HOME, "sütun,satır,ana ekran düzeni,simge sayısı"),
    ICON_SIZE("İkon boyutu", SettingsSection.HOME, "simge boyutu,büyük ikon,küçük ikon"),
    ICON_LOOK("İkon görünümü", SettingsSection.HOME, "simge rengi,koyu ikon,saydam ikon,tonlu ikon,renkli ikon"),
    PLAIN_GLASS("Sade cam", SettingsSection.GLASS, "hızlandır,kasma,pil,performans,saydamlığı azalt"),
    ICON_SHAPE("İkon şekli", SettingsSection.HOME, "simge şekli,yuvarlak,kare,damla"),
    LABELS("Uygulama etiketleri", SettingsSection.HOME, "uygulama adları,yazıları gizle,isimler,etiket boyutu,yazı rengi"),
    BADGES("Bildirim rozetleri", SettingsSection.HOME, "bildirim sayısı,okunmamış,bildirim noktası"),
    DOUBLE_TAP("Çift dokununca", SettingsSection.HOME, "iki kez dokun,ekranı kapat,çift dokunup kilitle,fener,tini aç"),
    SWIPES("Kaydırma hareketleri", SettingsSection.HOME, "aşağı kaydırınca,yukarı kaydırınca"),
    HAPTICS("Titreşim", SettingsSection.HOME, "haptik,dokunma titreşimi"),
    LOCK_LAYOUT("Düzeni kilitle", SettingsSection.HOME, "simgeleri kilitle,taşımayı engelle"),
    ROTATE("Ekranı döndür", SettingsSection.HOME, "yan ekran,yatay"),
    LOCKED_APPS("Kilitli uygulamalar", SettingsSection.HOME, "uygulama kilidi,parmak izi iste"),
    FOCUS("Odak modu", SettingsSection.HOME, "ders modu,çalışma modu,dikkat dağıtan uygulamalar,ders saatinde engelle"),
    HIDDEN("Gizli uygulamalar", SettingsSection.HOME, "uygulama gizle"),
    WIDGETS("Widget ekle", SettingsSection.HOME, "araç ekle"),
    DOCK("Dock", SettingsSection.DOCK, "alt çubuk,dock ikon boyutu"),
    SEARCH("Arama ayarları", SettingsSection.SEARCH, "hesap,birim çevirme,son kullanılanlar,web araması,arama motoru,google,duckduckgo,yandex"),
    LOCK_SCREEN("Kilit ekranı", SettingsSection.LOCK, "saat yazı tipi,kilit mesajı,kilit bildirimleri,bildirim içeriğini gizle,içerik gizli"),
    ICON_PACK("İkon paketi", SettingsSection.ICON_PACK, "simge paketi"),
    MOTION("Animasyonlar", SettingsSection.MOTION, "hareket,geçişler,sayfa geçişi,küp"),
    TINI("Tini AI", SettingsSection.TINI, "asistan,yapay zeka,model"),
    UPDATES("Güncellemeler", SettingsSection.UPDATES, "yeni sürüm,sürüm"),
    DEFAULT_HOME("Varsayılan başlatıcı", SettingsSection.SYSTEM, "launcher,ana ekran uygulaması"),
    NEWS("Yenilikler", SettingsSection.SYSTEM, "sürüm notları,ne değişti,neler yeni"),
    TIPS("İpuçları", SettingsSection.SYSTEM, "nasıl yapılır,yardım,hareketler,özellikler"),
    CRASH("Çökme raporu", SettingsSection.SYSTEM, "hata raporu,kapanıyor,çöküyor,güvenli açılış"),
    BACKUP("Yedekle ve geri yükle", SettingsSection.BACKUP, "yedekleme,önceki ana ekranlar,eski düzen"),
    RESET("Sıfırla", SettingsSection.RESET, "varsayılana dön,ayarları sıfırla"),
    ;

    private val names = (listOf(title) + words.split(',')).map(AppSearchEngine::normalize)

    companion object {
        private const val MAX_RESULTS = 3

        fun search(query: String): List<LauncherSetting> = searchNames(entries, query, MAX_RESULTS) { it.names }
    }
}
