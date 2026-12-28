package com.liquidglass.launcher.ai

import com.liquidglass.launcher.model.WebEngine
import com.liquidglass.launcher.data.search.WebSearch
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.SystemClock
import android.provider.AlarmClock
import android.provider.Settings
import android.view.KeyEvent
import com.liquidglass.launcher.lock.TorchController
import com.liquidglass.tini.ControlResult
import com.liquidglass.tini.DeviceCommand
import com.liquidglass.tini.DeviceControls
import com.liquidglass.tini.Level
import com.liquidglass.tini.Offer
import com.liquidglass.tini.Words
import java.time.LocalDateTime
import java.time.format.TextStyle
import kotlin.math.roundToInt

/**
 * What Tini can do on the phone besides opening apps. Everything goes through public Android
 * interfaces: the user's own clock app keeps the alarms, the dialer places the calls. Where
 * Android does not let an app act (Wi-Fi, Bluetooth), the matching system page opens instead.
 */
class PhoneControls(
    context: Context,
    private val torch: TorchController = TorchController(context),
    private val engine: () -> WebEngine = { WebEngine.PHONE },
) : DeviceControls {
    private val app = context.applicationContext
    private val audio = app.getSystemService(AudioManager::class.java)

    override fun run(command: DeviceCommand): ControlResult? = when (command) {
        is DeviceCommand.Alarm -> alarm(command)
        is DeviceCommand.Timer -> timer(command)
        is DeviceCommand.CancelAlarms -> {
            // The clock app owns them; Android lets other apps only show the list.
            val page = if (command.timers) AlarmClock.ACTION_SHOW_TIMERS else AlarmClock.ACTION_SHOW_ALARMS
            val what = if (command.timers) "Zamanlayıcılarını" else "Alarmlarını"
            ControlResult(if (start(Intent(page))) "$what açtım; istediğini oradan kapatabilirsin." else "Saat uygulaması açılamadı.")
        }
        is DeviceCommand.Volume -> volume(command.level)
        is DeviceCommand.Brightness -> brightness(command.level)
        is DeviceCommand.Switch -> switch(command)
        is DeviceCommand.Search -> search(command)
        is DeviceCommand.Call -> call(command.who)
        is DeviceCommand.Media -> media(command.key)
        DeviceCommand.Battery -> battery()
        DeviceCommand.AllowBrightness -> {
            val page = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + app.packageName))
            ControlResult(if (start(page)) "Açılan sayfada izni ver, sonra yeniden iste." else "İzin sayfası açılamadı.")
        }
        // Only the user can lock, restart or turn off an Android phone.
        DeviceCommand.LockScreen, DeviceCommand.Sleep, is DeviceCommand.PowerOff, is DeviceCommand.Restart, is DeviceCommand.UndoLook, DeviceCommand.DownloadModel -> null
    }

    private fun alarm(c: DeviceCommand.Alarm): ControlResult {
        val now = LocalDateTime.now()
        val at = c.next(now)
        val time = "%02d:%02d".format(c.hour, c.minute)
        // A single alarm of the clock app rings at the next such hour. For a later day only a
        // weekday can be passed on, which repeats, so the user gets to see and change it.
        val later = c.every.isEmpty() && at > now.plusDays(1)
        val days = if (later) setOf(at.dayOfWeek) else c.every
        val intent = Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, c.hour)
            .putExtra(AlarmClock.EXTRA_MINUTES, c.minute)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, !later)
        // Calendar counts from Sunday = 1.
        if (days.isNotEmpty()) intent.putIntegerArrayListExtra(AlarmClock.EXTRA_DAYS, ArrayList(days.map { it.value % 7 + 1 }))
        c.label?.let { intent.putExtra(AlarmClock.EXTRA_MESSAGE, it) }
        val day = if (at.toLocalDate() == now.toLocalDate()) "bugün" else if (at.toLocalDate() == now.toLocalDate().plusDays(1)) "yarın" else at.dayOfWeek.getDisplayName(TextStyle.FULL, Words.TR)
        return ControlResult(
            when {
                !start(intent) -> "Telefonunda alarm kurabileceğim bir saat uygulaması yok."
                later -> "$day $time alarmını saat uygulamasında açtım. Her hafta tekrarlar; bir kez çalması için günü oradan kaldır."
                c.every.isNotEmpty() -> "Tekrarlayan alarmı $time için kurdum."
                c.label != null -> "$day $time için hatırlatıcı kurdum: \"${c.label}\"."
                else -> "Alarmı $day $time için kurdum."
            }.replaceFirstChar { it.titlecase(Words.TR) },
        )
    }

    private fun timer(c: DeviceCommand.Timer): ControlResult {
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, c.seconds).putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        c.label?.let { intent.putExtra(AlarmClock.EXTRA_MESSAGE, it) }
        val length = spoken(c.seconds)
        return ControlResult(
            when {
                !start(intent) -> "Telefonunda zamanlayıcı kurabileceğim bir saat uygulaması yok."
                c.label != null -> "$length sonra hatırlatacağım: \"${c.label}\"."
                else -> "$length için zamanlayıcı kurdum."
            },
        )
    }

    private fun volume(level: Level): ControlResult {
        val manager = audio ?: return ControlResult("Telefonun ses ayarına ulaşamadım.")
        val stream = AudioManager.STREAM_MUSIC
        return try {
            if (level is Level.Mute) {
                manager.adjustStreamVolume(stream, if (level.on) AudioManager.ADJUST_MUTE else AudioManager.ADJUST_UNMUTE, 0)
                return ControlResult(if (level.on) "Medya sesini kapattım." else "Medya sesini açtım.")
            }
            val max = manager.getStreamMaxVolume(stream).coerceAtLeast(1)
            val now = manager.getStreamVolume(stream)
            val wanted = level.from((now * 100f / max).roundToInt())
            // A phone has few volume steps: a small change must still move by one.
            var step = (wanted * max / 100f).roundToInt()
            if (level is Level.By && step == now) step = (now + if (level.percent > 0) 1 else -1).coerceIn(0, max)
            manager.setStreamVolume(stream, step, AudioManager.FLAG_SHOW_UI)
            ControlResult("Medya sesi %${(step * 100f / max).roundToInt()}.")
        } catch (e: SecurityException) {
            ControlResult("Rahatsız Etme açıkken Android sesi değiştirmeme izin vermiyor.")
        }
    }

    private fun brightness(level: Level): ControlResult {
        if (!Settings.System.canWrite(app)) {
            return ControlResult(
                "Parlaklığı değiştirebilmem için Android'de \"sistem ayarlarını değiştirme\" iznini vermen gerekiyor.",
                Offer("İzin ver", DeviceCommand.AllowBrightness),
            )
        }
        val resolver = app.contentResolver
        val now = Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS, 128) * 100 / 255
        val wanted = level.from(now).coerceAtLeast(2)
        // Automatic brightness would undo the change at once.
        Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
        Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS, (wanted * 255 / 100).coerceIn(1, 255))
        return ControlResult("Ekran parlaklığı %$wanted. Otomatik parlaklık kapandı.")
    }

    private fun switch(c: DeviceCommand.Switch): ControlResult = when (c.what) {
        DeviceCommand.Radio.TORCH -> ControlResult(
            when {
                !torch.isAvailable -> "Bu telefonda fener yok."
                !torch.set(c.on) -> "Feneri değiştiremedim; kamera başka bir uygulamada açık olabilir."
                c.on -> "Feneri açtım."
                else -> "Feneri kapattım."
            },
        )
        DeviceCommand.Radio.WIFI -> page("Wi-Fi", if (Build.VERSION.SDK_INT >= 29) Settings.Panel.ACTION_WIFI else Settings.ACTION_WIFI_SETTINGS)
        DeviceCommand.Radio.BLUETOOTH -> page("Bluetooth", Settings.ACTION_BLUETOOTH_SETTINGS)
        DeviceCommand.Radio.MOBILE_DATA ->
            page("Mobil veri", if (Build.VERSION.SDK_INT >= 29) Settings.Panel.ACTION_INTERNET_CONNECTIVITY else Settings.ACTION_WIRELESS_SETTINGS)
    }

    private fun page(name: String, action: String): ControlResult = ControlResult(
        if (start(Intent(action))) "Android bunu yalnızca sana bırakıyor; $name ayarını açtım." else "$name ayarı açılamadı.",
    )

    private fun search(c: DeviceCommand.Search): ControlResult {
        val q = Uri.encode(c.query)
        val opened = when (c.where) {
            DeviceCommand.Site.WEB -> WebSearch.intents(engine(), c.query).any(::start)
            DeviceCommand.Site.YOUTUBE -> view("https://www.youtube.com/results?search_query=$q")
            DeviceCommand.Site.MAPS -> view("geo:0,0?q=$q") || view("https://www.google.com/maps/search/?api=1&query=$q")
        }
        return ControlResult(if (opened) "“${c.query}” için aramayı açtım." else "Aramayı açabilecek bir uygulama bulamadım.")
    }

    private fun call(who: String): ControlResult {
        val number = who.takeIf { w -> w.all { it.isDigit() || it == '+' } }
        val dial = Intent(Intent.ACTION_DIAL).apply { if (number != null) data = Uri.fromParts("tel", number, null) }
        return ControlResult(
            when {
                !start(dial) -> "Telefon uygulaması açılamadı."
                number != null -> "$number numarasını çevirdim; aramak için yeşil düğmeye bas."
                else -> "Rehberini göremiyorum; telefonu açtım, \"$who\" kişisini oradan arayabilirsin."
            },
        )
    }

    private fun media(key: DeviceCommand.MediaKey): ControlResult {
        val manager = audio ?: return ControlResult("Müziğe ulaşamadım.")
        val code = when (key) {
            DeviceCommand.MediaKey.PLAY -> KeyEvent.KEYCODE_MEDIA_PLAY
            DeviceCommand.MediaKey.PAUSE -> KeyEvent.KEYCODE_MEDIA_PAUSE
            DeviceCommand.MediaKey.NEXT -> KeyEvent.KEYCODE_MEDIA_NEXT
            DeviceCommand.MediaKey.PREVIOUS -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
        }
        val now = SystemClock.uptimeMillis()
        manager.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0))
        manager.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, code, 0))
        return ControlResult(
            when (key) {
                DeviceCommand.MediaKey.PLAY -> "Son kullandığın müzik uygulamasına çalmasını söyledim."
                DeviceCommand.MediaKey.PAUSE -> "Müziği duraklattım."
                DeviceCommand.MediaKey.NEXT -> "Sonraki şarkıya geçtim."
                DeviceCommand.MediaKey.PREVIOUS -> "Önceki şarkıya döndüm."
            },
        )
    }

    private fun battery(): ControlResult {
        val status = app.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = status?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = status?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        if (level < 0 || scale <= 0) return ControlResult("Pil bilgisini okuyamadım.")
        val charging = (status?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
        val percent = level * 100 / scale
        return ControlResult("Pilin %$percent" + if (charging) ", şarj oluyor." else if (percent <= 20) "; şarja takma zamanı." else ".")
    }

    private fun view(url: String) = start(Intent(Intent.ACTION_VIEW, Uri.parse(url)))

    private fun start(intent: Intent): Boolean = try {
        app.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (e: ActivityNotFoundException) {
        false
    } catch (e: SecurityException) {
        false
    }

    companion object {
        /** 5400 -> "1 saat 30 dakika". */
        fun spoken(seconds: Int): String = listOf(seconds / 3600 to "saat", seconds / 60 % 60 to "dakika", seconds % 60 to "saniye")
            .filter { it.first > 0 }.joinToString(" ") { "${it.first} ${it.second}" }
    }
}
