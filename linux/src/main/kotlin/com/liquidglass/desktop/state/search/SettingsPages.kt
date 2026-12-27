package com.liquidglass.desktop.state.search

import androidx.compose.runtime.Immutable
import com.liquidglass.desktop.system.Shell
import com.liquidglass.tini.Words

/** A page of the system's settings; [command] opens it. The launcher's own settings have none. */
@Immutable
data class SettingsPage(val id: String, val title: String, val words: String, val icon: String, val command: List<String>)

/** Finds the settings page for "wifi" or "ses" and the program that shows it. */
object SettingsPages {
    const val OWN = "liquid-glass"

    /**
     * [gnome] are the arguments of gnome-control-center. Pages with [shellOnly] change GNOME Shell
     * itself, so elsewhere only [tools] can do their job.
     */
    private class Source(val id: String, val title: String, val words: String, val icon: String, val gnome: String, val shellOnly: Boolean, vararg val tools: String)

    private val SOURCES = listOf(
        Source("wifi", "Wi-Fi", "wifi kablosuz ağ internet wireless", "network-wireless", "wifi", false, "nm-connection-editor"),
        Source("network", "Ağ", "internet ethernet vpn proxy vekil kablolu network", "network-wired", "network", false, "nm-connection-editor"),
        Source("bluetooth", "Bluetooth", "kulaklık cihaz eşleştir kablosuz", "bluetooth", "bluetooth", false, "blueman-manager"),
        Source("display", "Ekranlar", "monitör çözünürlük ölçek gece ışığı parlaklık display screen", "video-display", "display", true, "wdisplays", "xfce4-display-settings", "arandr"),
        Source("sound", "Ses", "hoparlör mikrofon ses çıkışı kulaklık sound volume audio", "audio-volume-high", "sound", false, "pavucontrol"),
        Source("power", "Güç", "pil batarya uyku enerji tasarruf power battery", "battery", "power", false, "xfce4-power-manager-settings"),
        Source("keyboard", "Klavye", "kısayol düzen dil giriş kaynağı tuş keyboard shortcut", "input-keyboard", "keyboard", true, "xfce4-keyboard-settings"),
        Source("mouse", "Fare ve Dokunmatik Yüzey", "touchpad imleç kaydırma mouse", "input-mouse", "mouse", true, "xfce4-mouse-settings"),
        Source("printers", "Yazıcılar", "yazdırma tarayıcı printer", "printer", "printers", false, "system-config-printer"),
        Source("background", "Görünüm ve Arka Plan", "duvar kağıdı tema koyu wallpaper appearance", "preferences-desktop-wallpaper", "background", true),
        Source("notifications", "Bildirimler", "rahatsız etme notification", "preferences-system-notifications", "notifications", true, "xfce4-notifyd-config"),
        Source("multitasking", "Çoklu Görev", "çalışma alanı sıcak köşe workspace multitasking", "preferences-system", "multitasking", true),
        Source("ubuntu", "Ubuntu Masaüstü", "dock masaüstü simgeleri", "preferences-desktop", "ubuntu", true),
        Source("applications", "Uygulama İzinleri", "varsayılan uygulama izin default apps", "preferences-desktop-apps", "applications", false),
        Source("privacy", "Gizlilik ve Güvenlik", "ekran kilidi konum kamera dosya geçmişi privacy security", "preferences-system-privacy", "privacy", false),
        Source("online-accounts", "Çevrim İçi Hesaplar", "google nextcloud microsoft hesap account", "goa-panel", "online-accounts", false),
        Source("sharing", "Paylaşım", "uzak masaüstü dosya paylaşımı sharing remote", "preferences-system-sharing", "sharing", false),
        Source("accessibility", "Erişilebilirlik", "büyük metin ekran okuyucu yüksek kontrast accessibility", "preferences-desktop-accessibility", "universal-access", true),
        Source("color", "Renk", "profil icc color", "preferences-color", "color", true),
        Source("users", "Kullanıcılar", "parola hesap parmak izi user password", "system-users", "system users", false, "users-admin"),
        Source("datetime", "Tarih ve Saat", "saat dilimi zaman date time timezone", "preferences-system-time", "system datetime", false),
        Source("region", "Bölge ve Dil", "sistem dili biçim language region", "preferences-desktop-locale", "system region", false),
        Source("about", "Sistem Hakkında", "bilgisayar adı donanım sürüm işlemci bellek about", "help-about", "system about", false),
    )

    private val OWN_PAGE = SettingsPage(OWN, "Liquid Glass Ayarları", "ayarlar başlatıcı tema cam dock kilit güncelleme yedekleme arama settings", "liquid-glass-launcher", emptyList())

    /** The pages that something installed here can open. */
    fun available(shell: Shell = Shell.System, desktops: String = System.getenv("XDG_CURRENT_DESKTOP").orEmpty()): List<SettingsPage> {
        val inGnome = desktops.split(':').any { it.equals("GNOME", true) || it.equals("Unity", true) }
        val control = shell.has("gnome-control-center")
        // Outside GNOME the program refuses to start unless it is told otherwise.
        val prefix = if (inGnome) listOf("gnome-control-center") else listOf("env", "XDG_CURRENT_DESKTOP=GNOME", "gnome-control-center")
        return listOf(OWN_PAGE) + SOURCES.mapNotNull { s ->
            val gnome = if (control && (inGnome || !s.shellOnly)) prefix + s.gnome.split(' ') else null
            val tool = s.tools.firstOrNull(shell::has)?.let(::listOf)
            (gnome ?: tool)?.let { SettingsPage(s.id, s.title, s.words, s.icon, it) }
        }
    }

    /** Every word of [query] has to begin a word of the page; pages named so come first. */
    fun search(pages: List<SettingsPage>, query: String): List<SettingsPage> {
        val parts = Words.fold(query).split(' ').filter { it.isNotEmpty() }
        if (parts.isEmpty() || parts.joinToString("").length < 2) return emptyList()
        return pages.mapNotNull { page ->
            val title = Words.fold(page.title).split(' ')
            val words = Words.fold(page.words).split(' ')
            val whole = Words.fold(page.title) == parts.joinToString(" ") || words.firstOrNull() == parts.singleOrNull()
            when {
                whole -> page to 3
                parts.all { p -> title.any { it.startsWith(p) } } -> page to 2
                parts.all { p -> p.length > 2 && (title + words).any { it.startsWith(p) } } -> page to 1
                else -> null
            }
        }.sortedByDescending { it.second }.map { it.first }
    }
}
