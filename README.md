# Liquid Glass Launcher

Android ve Linux için sıvı cam görünümlü, açık kaynak uygulama başlatıcı. Her panel arkasındaki duvar kağıdını bulanıklaştırıp kırar.

## İndir

Hazır dosyalar [`downloads/`](downloads) klasöründe (SHA-256 özetleri `downloads/SHA256SUMS.txt` içinde):

| Platform | Dosya |
| --- | --- |
| Android 8.0+ | [LiquidGlassLauncher.apk](downloads/LiquidGlassLauncher.apk) |
| Ubuntu, Debian, Mint (x86-64) | [liquid-glass-launcher_1.0.0_amd64.deb](downloads/liquid-glass-launcher_1.0.0_amd64.deb) |
| Diğer Linux dağıtımları (x86-64) | [liquid-glass-launcher-1.0.0-linux-x64.tar.gz](downloads/liquid-glass-launcher-1.0.0-linux-x64.tar.gz) |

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
sudo apt install ./liquid-glass-launcher_1.0.0_amd64.deb

# Diğer dağıtımlar (yalnızca kendi kullanıcınız için, sudo gerekmez)
tar xzf liquid-glass-launcher-1.0.0-linux-x64.tar.gz
sh liquid-glass-launcher-1.0.0/install.sh
```

Komut satırı: `--toggle`, `--show`, `--hide`, `--search`, `--hidden`, `--quit`, `--version`.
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
