package com.liquidglass.desktop.ai

import com.liquidglass.desktop.model.LauncherSettings
import com.liquidglass.desktop.system.BatteryReader
import com.liquidglass.desktop.system.BrightnessControl
import com.liquidglass.desktop.system.FileOpener
import com.liquidglass.desktop.system.LockLook
import com.liquidglass.desktop.system.MediaSource
import com.liquidglass.desktop.system.NetworkMonitor
import com.liquidglass.desktop.system.PowerActions
import com.liquidglass.desktop.system.Reminders
import com.liquidglass.desktop.system.Shell
import com.liquidglass.desktop.system.VolumeControl
import com.liquidglass.tini.ControlResult
import com.liquidglass.tini.DeviceCommand
import com.liquidglass.tini.DeviceCommand.MediaKey
import com.liquidglass.tini.DeviceCommand.Radio
import com.liquidglass.tini.DeviceControls
import com.liquidglass.tini.Level
import com.liquidglass.tini.Offer
import com.liquidglass.tini.Words
import java.net.URLEncoder
import java.time.LocalDateTime
import java.time.format.TextStyle

/** What Tini can do on the desktop besides opening apps, through the tools the panel uses too. */
class DesktopControls(
    private val settings: () -> LauncherSettings,
    private val reminders: Reminders,
    private val shell: Shell = Shell.System,
    private val volume: VolumeControl = VolumeControl(shell),
    private val brightness: BrightnessControl = BrightnessControl(shell = shell),
    private val network: NetworkMonitor = NetworkMonitor(shell = shell),
    private val power: PowerActions = PowerActions(shell = shell),
    private val media: MediaSource = MediaSource(shell),
    private val battery: BatteryReader = BatteryReader(),
    private val now: () -> LocalDateTime = LocalDateTime::now,
) : DeviceControls {
    override fun run(command: DeviceCommand): ControlResult? = when (command) {
        is DeviceCommand.Alarm -> alarm(command)
        is DeviceCommand.Timer -> {
            val at = now().plusSeconds(command.seconds.toLong())
            val length = spoken(command.seconds)
            remind(at, if (command.label == null) "Süre doldu" else "Hatırlatma", command.label ?: "$length tamamlandı.") {
                if (command.label == null) "$length için zamanlayıcı kurdum." else "$length sonra hatırlatacağım: \"${command.label}\"."
            }
        }
        is DeviceCommand.CancelAlarms -> {
            val n = reminders.cancelAll()
            ControlResult(if (n == 0) "Kurduğum bir alarm ya da zamanlayıcı yok." else "Kurduğum $n alarm ve zamanlayıcıyı iptal ettim.")
        }
        is DeviceCommand.Volume -> volume(command.level)
        is DeviceCommand.Brightness -> brightness(command.level)
        is DeviceCommand.Switch -> switch(command)
        is DeviceCommand.Search -> search(command)
        is DeviceCommand.Media -> media(command.key)
        DeviceCommand.Battery -> ControlResult(
            battery.read()?.let { b -> "Pil %${b.percent}" + if (b.charging) ", şarj oluyor." else if (b.percent <= 20) "; şarja takma zamanı." else "." }
                ?: "Bu bilgisayarda pil yok, prize bağlı çalışıyor.",
        )
        DeviceCommand.LockScreen -> ControlResult(power.lock(LockLook.from(settings())) ?: "Ekranı kilitledim.")
        DeviceCommand.Sleep -> ControlResult(power.suspend() ?: "Bilgisayarı uyutuyorum.")
        is DeviceCommand.PowerOff ->
            if (command.confirmed) {
                ControlResult(power.powerOff() ?: "Bilgisayar kapanıyor.")
            } else {
                ControlResult("Bilgisayarı kapatayım mı? Kaydetmediğin işler kaybolur.", Offer("Evet, kapat", DeviceCommand.PowerOff(confirmed = true)))
            }
        is DeviceCommand.Restart ->
            if (command.confirmed) {
                ControlResult(power.reboot() ?: "Bilgisayar yeniden başlıyor.")
            } else {
                ControlResult("Bilgisayarı yeniden başlatayım mı? Kaydetmediğin işler kaybolur.", Offer("Evet, yeniden başlat", DeviceCommand.Restart(confirmed = true)))
            }
        is DeviceCommand.Call, is DeviceCommand.UndoLook, DeviceCommand.DownloadModel, DeviceCommand.AllowBrightness -> null
    }

    private fun alarm(c: DeviceCommand.Alarm): ControlResult {
        val today = now()
        val at = c.next(today)
        val time = "%02d:%02d".format(c.hour, c.minute)
        if (c.every.isNotEmpty()) {
            val once = DeviceCommand.Alarm(c.hour, c.minute, c.label)
            return ControlResult("Bilgisayarda tekrarlayan alarm kuramıyorum, yalnızca tek seferlik.", Offer("Bir kez $time için kur", once))
        }
        val day = when (at.toLocalDate()) {
            today.toLocalDate() -> "bugün"
            today.toLocalDate().plusDays(1) -> "yarın"
            else -> at.dayOfWeek.getDisplayName(TextStyle.FULL, Words.TR) + " günü"
        }
        return remind(at, if (c.label == null) "Alarm" else "Hatırlatma", c.label ?: "Saat $time") {
            if (c.label == null) {
                "Alarmı $day $time için kurdum. Bilgisayar açık ve oturumun sürüyor olmalı."
            } else {
                "${day.replaceFirstChar { it.titlecase(Words.TR) }} $time için hatırlatıcı kurdum: \"${c.label}\". Bilgisayar açık olmalı."
            }
        }
    }

    private fun remind(at: LocalDateTime, title: String, text: String, said: () -> String): ControlResult = ControlResult(
        when {
            !reminders.canShow() -> "Hatırlatma gösterecek bir araç yok. Terminalde şunu kurup yeniden dene: sudo apt install libnotify-bin"
            reminders.schedule(at, title, text) -> said()
            else -> "Hatırlatıcıyı kuramadım."
        },
    )

    private fun volume(level: Level): ControlResult {
        val now = volume.read() ?: return ControlResult("Bilgisayarın ses sistemine ulaşamadım (wpctl ya da pactl gerekiyor).")
        if (level is Level.Mute) {
            volume.setMuted(level.on)
            return ControlResult(if (level.on) "Sesi kapattım." else "Sesi açtım.")
        }
        val wanted = level.from(now.percent.coerceAtMost(100))
        volume.set(wanted)
        if (now.muted && wanted > 0) volume.setMuted(false)
        return ControlResult("Ses %$wanted.")
    }

    private fun brightness(level: Level): ControlResult {
        val now = brightness.read() ?: return ControlResult("Bu ekranın parlaklığı bilgisayardan ayarlanamıyor; monitörün kendi düğmelerini kullan.")
        if (!brightness.canSet()) return ControlResult("Parlaklığı değiştirmek için brightnessctl gerekiyor: sudo apt install brightnessctl")
        val wanted = level.from(now).coerceAtLeast(2)
        brightness.set(wanted)
        return ControlResult("Ekran parlaklığı %$wanted.")
    }

    private fun switch(c: DeviceCommand.Switch): ControlResult? {
        val (name, command) = when (c.what) {
            // Computers have no torch.
            Radio.TORCH -> return null
            Radio.WIFI -> {
                if (!network.canToggleWifi()) return ControlResult("Wi-Fi'ı yönetmek için NetworkManager (nmcli) gerekiyor.")
                network.setWifi(c.on)
                return ControlResult(if (c.on) "Wi-Fi'ı açtım." else "Wi-Fi'ı kapattım.")
            }
            Radio.BLUETOOTH -> "Bluetooth" to when {
                shell.has("bluetoothctl") -> listOf("bluetoothctl", "power", if (c.on) "on" else "off")
                shell.has("rfkill") -> listOf("rfkill", if (c.on) "unblock" else "block", "bluetooth")
                else -> null
            }
            Radio.MOBILE_DATA -> "Mobil veri" to if (shell.has("nmcli")) listOf("nmcli", "radio", "wwan", if (c.on) "on" else "off") else null
        }
        return ControlResult(
            when {
                command == null -> "$name için gereken araç bu bilgisayarda yok."
                shell.run(command, 5_000) == null -> "$name ayarını değiştiremedim."
                c.on -> "$name açıldı."
                else -> "$name kapandı."
            },
        )
    }

    private fun search(c: DeviceCommand.Search): ControlResult {
        val q = URLEncoder.encode(c.query, Charsets.UTF_8)
        val url = when (c.where) {
            DeviceCommand.Site.WEB -> "https://www.google.com/search?q=$q"
            DeviceCommand.Site.YOUTUBE -> "https://www.youtube.com/results?search_query=$q"
            DeviceCommand.Site.MAPS -> "https://www.google.com/maps/search/?api=1&query=$q"
        }
        val opened = FileOpener.openUrl(url, shell)
        return ControlResult(if (opened) "“${c.query}” için aramayı tarayıcıda açtım." else "Tarayıcıyı açamadım (xdg-open bulunamadı).")
    }

    private fun media(key: MediaKey): ControlResult {
        if (!media.isAvailable()) return ControlResult("Müziği yönetmek için playerctl gerekiyor: sudo apt install playerctl")
        val playing = media.read() ?: return ControlResult("Şu an çalan bir müzik bulamadım.")
        return when (key) {
            MediaKey.PLAY, MediaKey.PAUSE -> {
                // Already as asked: the toggle would undo it.
                if (playing.playing == (key == MediaKey.PLAY)) return ControlResult(if (playing.playing) "${playing.title} zaten çalıyor." else "${playing.title} zaten duruyor.")
                media.playPause()
                ControlResult(if (playing.playing) "${playing.title} duraklatıldı." else "${playing.title} devam ediyor.")
            }
            MediaKey.NEXT -> ControlResult("Sonraki şarkıya geçtim.").also { media.next() }
            MediaKey.PREVIOUS -> ControlResult("Önceki şarkıya döndüm.").also { media.previous() }
        }
    }

    companion object {
        /** 5400 -> "1 saat 30 dakika". */
        fun spoken(seconds: Int): String = listOf(seconds / 3600 to "saat", seconds / 60 % 60 to "dakika", seconds % 60 to "saniye")
            .filter { it.first > 0 }.joinToString(" ") { "${it.first} ${it.second}" }
    }
}
