# Liquid Glass Launcher

Android ve Linux için sıvı cam görünümlü, açık kaynak uygulama başlatıcı; Linux'ta görev çubuklu bir masaüstü oturumu da içerir. Her panel arkasındaki duvar kağıdını bulanıklaştırıp kırar.

## İndir

Hazır dosyalar [`downloads/`](downloads) klasöründe (SHA-256 özetleri `downloads/SHA256SUMS.txt` içinde):

| Platform | Dosya |
| --- | --- |
| Android 8.0+ | [LiquidGlassLauncher.apk](downloads/LiquidGlassLauncher.apk) |
| Ubuntu, Debian, Mint (x86-64) | [liquid-glass-launcher_1.1.0_amd64.deb](downloads/liquid-glass-launcher_1.1.0_amd64.deb) |
| Diğer Linux dağıtımları (x86-64) | [liquid-glass-launcher-1.1.0-linux-x64.tar.gz](downloads/liquid-glass-launcher-1.1.0-linux-x64.tar.gz) |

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
sudo apt install ./liquid-glass-launcher_1.1.0_amd64.deb

# Diğer dağıtımlar (yalnızca kendi kullanıcınız için, sudo gerekmez)
tar xzf liquid-glass-launcher-1.1.0-linux-x64.tar.gz
sh liquid-glass-launcher-1.1.0/install.sh
```

### Masaüstü oturumu

Paket, giriş ekranına **Liquid Glass** adlı bir X11 oturumu ekler (KDE Plasma'ya benzer bir kabuk):

- Altta yüzen cam panel: başlatıcı düğmesi, sabitlenmiş uygulamalar ve uygulamaya göre gruplanmış açık pencereler (tıkla: öne getir / küçült / sırayla geç; orta tık: yeni pencere; sağ tık: pencere listesi, sabitle, tümünü kapat)
- Sanal masaüstü değiştirici, ağ simgesi, pil, saat ve takvim, masaüstünü göster düğmesi
- Hızlı ayarlar: ses, parlaklık, Wi-Fi, çalan müzik; güç menüsü: kilitle, uyku, oturumu kapat, yeniden başlat, kapat
- Masaüstü: duvar kağıdı, cam saat, Masaüstü klasöründeki dosyalar (çift tıkla aç), sağ tık menüsü
- Super tuşu (veya Alt+F1) başlatıcıyı açar

Kullanmak için bir pencere yöneticisi kurun (`sudo apt install openbox`; KWin veya Xfwm4 varsa onlar tercih edilir), oturumu kapatın ve giriş ekranında **Liquid Glass**'ı seçin. Pencere yöneticisini `LIQUID_GLASS_WM` ortam değişkeniyle seçebilirsiniz. Tar arşiviyle kurduysanız `install.sh --session` oturumu giriş ekranına ekler.

Sınırlar: yalnızca X11 (Wayland yok); sistem tepsisi simgeleri (XEmbed/StatusNotifier) henüz gösterilmez; yuvarlak köşeli saydam menüler birleştirici (compositor) içeren bir pencere yöneticisi ister.

Komut satırı: `--toggle`, `--show`, `--hide`, `--search`, `--hidden`, `--quit`, `--shell`, `--version`.
Wayland oturumlarında XWayland üzerinden çalışır.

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
