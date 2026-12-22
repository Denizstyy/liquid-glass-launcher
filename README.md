# Liquid Glass Launcher

Android ve Linux için sıvı cam görünümlü, açık kaynak uygulama başlatıcı; Linux'ta görev çubuklu bir masaüstü oturumu da içerir. Her panel arkasındaki duvar kağıdını bulanıklaştırıp kırar. 1.3.0 ile iki platformda da Claude tabanlı bir yapay zeka asistanı ve daha zengin animasyonlar geldi. 1.4.0'dan itibaren ana ekran sade başlar: yalnızca beş sistem uygulaması; diğerlerini istediğiniz zaman eklersiniz. 1.5.0 ile kilit ekranı özelleştirilebilir oldu; görünümünü ayarlardan ya da Claude'a tarif ederek değiştirirsiniz. 1.5.1 asistanı sağlamlaştırır: bazı hesaplarda yanıt vermeme sorunu giderildi ve hatalar artık sebebiyle gösteriliyor. 1.6.0 ile uygulama kendini güncelliyor; Android'de asistanın adı artık Tını AI ve ana ekranda bir dokunuş uzağınızda.

## İndir

Hazır dosyalar [`downloads/`](downloads) klasöründe (SHA-256 özetleri `downloads/SHA256SUMS.txt` içinde):

| Platform | Dosya |
| --- | --- |
| Android 8.0+ | [LiquidGlassLauncher.apk](downloads/LiquidGlassLauncher.apk) |
| Ubuntu, Debian, Mint (x86-64) | [liquid-glass-launcher_1.6.0_amd64.deb](downloads/liquid-glass-launcher_1.6.0_amd64.deb) |
| Diğer Linux dağıtımları (x86-64) | [liquid-glass-launcher-1.6.0-linux-x64.tar.gz](downloads/liquid-glass-launcher-1.6.0-linux-x64.tar.gz) |

## Sade ana ekran

Ana ekran yalnızca **beş sistem uygulamasıyla** başlar; diğer her şey Kütüphane'de ve aramada durur. Yeni yüklediğiniz uygulamalar da ana ekrana kendiliğinden eklenmez.

- **Android:** Telefon, Mesajlar, Tarayıcı, Kamera ve Ayarlar (biri yoksa ya da varsayılanınız indirilmiş bir uygulamaysa yerine Galeri, Saat gibi başka bir sistem uygulaması). Dördü dock'ta, Ayarlar saatin altında durur. Başka bir uygulama eklemek için Kütüphane'de veya aramada simgesine **uzun basın › Ana Ekrana Ekle**.
- **Linux:** Web tarayıcı, Dosyalar, Terminal, Ayarlar ve Metin Düzenleyici (dağıtımın kendi paketlerinden; Flatpak, Snap ve kullanıcı uygulamaları seçilmez). Kütüphane'de veya aramada bir uygulamaya **sağ tıklayın › Ana ekrana ekle**; kaldırmak için ana ekranda sağ tıklayın › Ana ekrandan kaldır.

Önceki sürümden güncelleyenlerde ana ekran bir kez bu sade düzene geçer; Android'de eklediğiniz widget'lar korunur. Android'de Ayarlar › Düzeni Sıfırla da aynı düzene döndürür. Uygulamalar silinmez.

## Özelleştirilebilir kilit ekranı

Kilit ekranını ayarlardan tek tek ya da asistana tarif ederek değiştirebilirsiniz: "kilit ekranımı gün batımı renklerine boya", "saati büyük ve alt alta yap, tarihi gizle", "altına 'Bulursanız lütfen arayın' yaz", "eski haline döndür". Asistan ayarları sizin yerinize değiştirir ve yanıtın altında neyin değiştiğini gösterir.

- **Android** (Ayarlar › Kilit Ekranı): saatin kalınlığı, yazı tipi (Sistem, Klasik, Dijital, El yazısı), boyutu ve düzeni (yan yana ya da alt alta), saat rengi, duvar kağıdına sürülen renk tonu, karartma, saatin altındaki yazı; tarih, şarj ve alarm bilgisi, bildirimler, çalan müzik, fener ve kamera düğmeleri tek tek açılıp kapanır.
- **Linux** (Ayarlar › Ekran Kilidi): masaüstü oturumundaki Kilitle düğmesi swaylock ya da i3lock'u sizin seçtiğiniz arka plan rengiyle veya duvar kağıdınızla açar; yazarken parlayan halkanın rengi, halkanın kendisi, hatalı deneme sayısı ve boş parolayı yok sayma ayarlanır. light-locker ve xscreensaver kendi görünümlerini kullanır.

Asistan kilit ekranında yalnızca görünümü değiştirebilir; kilidi kapatamaz, parolaya ya da izinlere dokunamaz.

## Hız ve pil

- Asistanın altyapısı ancak ilk kullanıldığında yüklenir: başlatıcının açılışında yarım saniyelik bir yük kalktı (ölçüm: 512 ms yerine 6 ms).
- Linux masaüstü oturumu ses, ağ ve uygulama klasörlerini sürekli yoklamak yerine değişiklikleri dinler (`pactl subscribe`, `nmcli monitor`, dosya sistemi bildirimleri). Boşta 75 saniyede çalıştırılan komut sayısı 59'dan 10'a indi. Bu araçlar yoksa eski yoklama yöntemi kullanılır.

## Yapay zeka asistanı

İki platformda da Anthropic'in Claude modeliyle çalışan bir asistan var. Soru sorun ya da "hesap makinesini aç" deyin: yanıt yazılırken akarak gelir ve asistan telefonda veya bilgisayarda kurulu uygulamaları sizin yerinize açabilir.

- **Android:** asistanın adı **Tını AI**. Ana ekranda sayfa noktalarının yanındaki **Tını AI** düğmesine dokunun. Aramada ✦ düğmesi ve **Tını AI'a sor** kartı da onu açar.
- **Linux:** Ctrl+Boşluk, aramada Tab, sağ üstteki ✦ düğmesi, paneldeki ✦ düğmesi, `liquid-glass-launcher --assistant` ya da Wayland oturumunda Super+A.

Asistan kendi Anthropic API anahtarınızla çalışır: [console.anthropic.com](https://console.anthropic.com) › API Keys'ten bir anahtar oluşturup asistan ekranına yapıştırın. Linux'ta anahtar yerine `ant auth login` ile giriş yapabilir ya da `ANTHROPIC_API_KEY` ortam değişkenini ayarlayabilirsiniz.

Asistan yanıt vermiyorsa ekrandaki hata mesajına bakın; 1.5.1'den itibaren sebebi açıkça yazar:

- **"API anahtarı gerekiyor" / "API anahtarı geçersiz":** anahtarı yeniden oluşturup yapıştırın. Claude.ai aboneliği API anahtarı yerine geçmez.
- **"Anthropic hesabınızda kredi yok":** console.anthropic.com › Plans & Billing'den kredi yükleyin.
- **"Claude'a bağlanılamadı":** internet bağlantısını kontrol edin.

Hesabınız bir özelliği ya da modeli desteklemiyorsa asistan bunu kendisi fark eder ve isteği uygun biçimde yeniden gönderir.

Gizlilik ve ücret: sorularınız, kurulu uygulamalarınızın adları ve kilit ekranı ayarlarınız yanıt üretmek için Anthropic'e gönderilir; kullanım API hesabınızdan ücretlendirilir. Anahtar Android'de Android Keystore ile şifrelenir, Linux'ta yalnızca sizin okuyabildiğiniz `~/.config/liquid-glass-launcher/anthropic-api-key` dosyasında durur. Asistanı Ayarlar › Yapay Zeka Asistanı'ndan kapatabilirsiniz.

Animasyonların miktarını Ayarlar › Hareket'ten seçin (**Az**, **Normal**, **Bol**): dalga gibi beliren simgeler, yaylı basma, derinlikli sayfa geçişi, Linux'ta dock büyütmesi. Sistemde animasyonlar kapalıysa Android her zaman **Az**'ı kullanır.

## Otomatik güncelleme

1.6.0'dan itibaren iki platformda da uygulama yeni sürümü GitHub'dan kendisi bulur. İndirilen dosya, depodaki `downloads/latest.json` içinde yazan SHA-256 özetiyle karşılaştırılır; tutmazsa kurulmaz. Ayarlar › Güncellemeler'den otomatik güncellemeyi kapatabilir ya da elle denetleyebilirsiniz.

- **Android:** yeni sürüm Wi-Fi'da kendiliğinden indirilir, ana ekranda "Yükle" kartı çıkar. İlk seferde Android "bu kaynaktan uygulama yükleme" izni ister; her kurulumda da onayınızı alır. Güncelleme yalnızca aynı imzayla imzalanmışsa kurulur.
- **Linux:** `.deb` ile kurduysanız güncelleme paket yöneticisiyle kurulur ve sistem parolanızı sorar. `install.sh` ile kurduysanız parola gerekmez. Kurulumdan sonra Ayarlar › Güncellemeler › **Yeniden başlat**. Masaüstü oturumunda kabuk kendini yeniden açar.

Otomatik güncelleme 1.6.0 ile geldi; daha eski bir sürümdeyseniz 1.6.0'ı bir kez elle kurun.

## Android

- Ana ekran: sayfalar, dock, klasörler, sürükle-bırak düzenleme, widget'lar, arama ve Kütüphane
- Kilit ekranı: ince cam saat, bildirimler, çalan müzik, fener ve kamera; yukarı kaydırınca sistemin kendi kilidi açılır
- Bildirim rozetleri, simge paketi desteği

Kurulumdan sonra ana ekran tuşuna basıp **Liquid Glass**'ı varsayılan başlatıcı seçin. Kilit ekranı için Ayarlar › Kilit Ekranı'ndan "Diğer uygulamaların üzerinde göster" ve bildirim erişimini açın. Android 13+ sürümlerinde bildirim erişimi gri görünürse: Ayarlar › Uygulamalar › Liquid Glass › ⋮ › *Kısıtlanmış ayarlara izin ver*.

## Linux

- Tam ekran, sayfalı uygulama ızgarası; GNOME, KDE, XFCE, Cinnamon, MATE menüsündeki tüm uygulamalar (Flatpak ve Snap dahil)
- Hemen yazıp arama, ↑ ↓ ve Enter ile açma; Türkçe harfler katlanır ("cozum" → "Disk Çözümleyici")
- Sistem simge teması, dock ve sık kullanılanlar, saat/pil/çalan müzik widget'ları, Kütüphane görünümü
- Tek örnek: `liquid-glass-launcher --toggle` komutunu bir klavye kısayoluna (ör. Super+Boşluk) atayın

```sh
# Ubuntu / Debian
sudo apt install ./liquid-glass-launcher_1.6.0_amd64.deb

# Diğer dağıtımlar (yalnızca kendi kullanıcınız için, sudo gerekmez)
tar xzf liquid-glass-launcher-1.6.0-linux-x64.tar.gz
sh liquid-glass-launcher-1.6.0/install.sh
```

### Masaüstü oturumu

Paket, giriş ekranına KDE Plasma'ya benzer bir kabukla iki oturum ekler: **Liquid Glass (X11)** ve **Liquid Glass (Wayland)**.

- Altta yüzen cam panel: başlatıcı düğmesi, sabitlenmiş uygulamalar ve uygulamaya göre gruplanmış açık pencereler (tıkla: öne getir / küçült / sırayla geç; orta tık: yeni pencere; sağ tık: pencere listesi, sabitle, tümünü kapat)
- Sanal masaüstü değiştirici, ağ simgesi, pil, saat ve takvim, masaüstünü göster düğmesi
- Hızlı ayarlar: ses, parlaklık, Wi-Fi, çalan müzik; güç menüsü: kilitle, uyku, oturumu kapat, yeniden başlat, kapat
- Masaüstü: duvar kağıdı, cam saat, Masaüstü klasöründeki dosyalar (çift tıkla aç), sağ tık menüsü
- Super tuşu (veya Alt+F1) başlatıcıyı açar

**X11:** bir pencere yöneticisi kurun (`sudo apt install openbox`; KWin veya Xfwm4 varsa onlar tercih edilir), oturumu kapatın ve giriş ekranında **Liquid Glass (X11)**'i seçin. Pencere yöneticisini `LIQUID_GLASS_WM` ortam değişkeniyle seçebilirsiniz. Tar arşiviyle kurduysanız `install.sh --session` iki oturumu da giriş ekranına ekler.

**Wayland:** `sudo apt install labwc xwayland swaylock` (.deb paketi labwc ve xwayland'i zaten önerir), oturumu kapatın ve **Liquid Glass (Wayland)**'i seçin. Bu oturum [labwc](https://labwc.github.io) birleştiricisini kendi ayarlarıyla başlatır; görev çubuğu hem yerel Wayland hem XWayland pencerelerini `wlr-foreign-toplevel` protokolüyle gösterir ve yönetir. Super+Boşluk veya Alt+F1 başlatıcıyı açar (yalnız Super tuşu labwc 0.7.2 ve üstünde). Kilitleme `swaylock` ile yapılır. Oturum ayarları `~/.config/liquid-glass/labwc/` altında üretilir; içinde `liquid-glass: generated` satırı olmayan dosyaları kendiniz düzenleyebilirsiniz. Günlük: `~/.cache/liquid-glass/wayland-session.log`.

Sınırlar: Wayland oturumunda sanal masaüstü değiştirici ve pencere simgeleri yoktur (uygulama simgesi gösterilir), kabuğun kendisi XWayland üzerinden çalışır; GNOME ve KDE'nin Wayland oturumları bu protokolü sunmadığı için orada görev çubuğu yalnızca XWayland pencerelerini görebilir; sistem tepsisi simgeleri (XEmbed/StatusNotifier) henüz gösterilmez; yuvarlak köşeli saydam menüler birleştirici (compositor) içeren bir pencere yöneticisi ister.

Komut satırı: `--toggle`, `--show`, `--hide`, `--search`, `--assistant`, `--hidden`, `--quit`, `--shell`, `--version`.
Başlatıcı tek başına her Wayland masaüstünde XWayland üzerinden çalışır.

## Derleme

| | Komut | Çıktı |
| --- | --- | --- |
| Android (JDK 21, Android SDK) | `cd android && ./gradlew :app:assembleRelease` | `android/app/build/outputs/apk/release/` |
| Android testleri | `cd android && ./gradlew :app:testDebugUnitTest` | |
| Linux (JDK 21) | `cd linux && ./gradlew dist` | `linux/build/dist/` |
| Linux testleri | `cd linux && ./gradlew test` | |
| Linux'u çalıştır | `cd linux && ./gradlew run` | |

`website/` klasörü proje sitesidir (statik HTML, Vercel'de yayınlanır).

## Lisans

MIT. Apple veya Google ile bağlantısı yoktur.
