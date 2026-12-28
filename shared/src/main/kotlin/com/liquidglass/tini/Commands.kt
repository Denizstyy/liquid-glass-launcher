package com.liquidglass.tini

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** Something the device itself does when asked, at once and without the language model. */
sealed interface DeviceCommand {
    /**
     * [inDays] counts from today when a day was named; null means the next time the clock shows
     * this hour. [every] lists the days of a repeating alarm and is empty for a single one.
     */
    data class Alarm(
        val hour: Int,
        val minute: Int,
        val label: String? = null,
        val inDays: Int? = null,
        val every: Set<DayOfWeek> = emptySet(),
    ) : DeviceCommand {
        fun next(now: LocalDateTime): LocalDateTime {
            val today = now.toLocalDate().atTime(hour, minute)
            return when {
                inDays != null -> today.plusDays(inDays.toLong())
                today > now -> today
                else -> today.plusDays(1)
            }
        }
    }
    /** Every alarm and timer Tini set, or the clock app's lists where only the user may change them. */
    data class CancelAlarms(val timers: Boolean) : DeviceCommand
    data class Timer(val seconds: Int, val label: String? = null) : DeviceCommand
    data class Volume(val level: Level) : DeviceCommand
    data class Brightness(val level: Level) : DeviceCommand
    data class Switch(val what: Radio, val on: Boolean) : DeviceCommand
    data class Search(val where: Site, val query: String) : DeviceCommand
    data class Call(val who: String) : DeviceCommand
    data class Media(val key: MediaKey) : DeviceCommand
    data object Battery : DeviceCommand
    data object LockScreen : DeviceCommand
    data object Sleep : DeviceCommand
    /** Puts back a look Tini changed: the one numbered [change], or the last one. Done by the engine itself. */
    data class UndoLook(val change: Int? = null) : DeviceCommand
    /** Fetches Tini's language model; done by the chat itself. */
    data object DownloadModel : DeviceCommand
    /** Unsaved work is lost, so these are asked about first; [confirmed] once the user agreed. */
    data class PowerOff(val confirmed: Boolean = false) : DeviceCommand
    data class Restart(val confirmed: Boolean = false) : DeviceCommand
    /** Opens the page where the user allows something; offered after a command that needed it. */
    data object AllowBrightness : DeviceCommand

    enum class Radio { TORCH, WIFI, BLUETOOTH, MOBILE_DATA }
    enum class Site { WEB, YOUTUBE, MAPS }
    enum class MediaKey { PLAY, PAUSE, NEXT, PREVIOUS }
}

/** A new volume or brightness, in percent. */
sealed interface Level {
    data class To(val percent: Int) : Level
    data class By(val percent: Int) : Level
    /** Volume only. */
    data class Mute(val on: Boolean) : Level

    /** What [now] becomes; a mute leaves the number alone. */
    fun from(now: Int): Int = when (this) {
        is To -> percent
        is By -> now + percent
        is Mute -> now
    }.coerceIn(0, 100)
}

/** Something the user can tap under an answer: [label] on the button, [command] when tapped. */
data class Offer(val label: String, val command: DeviceCommand)

data class ControlResult(val text: String, val offer: Offer? = null)

/** Carries out [DeviceCommand]s. Called on a background thread. */
fun interface DeviceControls {
    /** What to say afterwards; null when this device cannot do it at all. */
    fun run(command: DeviceCommand): ControlResult?

    /** An answer to what only this device knows, such as its own lists; null for anything else. */
    fun answer(text: String): ControlResult? = null
}

/** Finds a [DeviceCommand] in what the user typed. */
object Commands {
    sealed interface Parsed {
        data class Run(val command: DeviceCommand) : Parsed
        /** Clearly a command, but a detail is missing. */
        data class Ask(val question: String) : Parsed
    }

    /** Null when [text] is not a plain request to the device. [now] settles which "5'te" and which day are meant. */
    fun parse(text: String, now: LocalDateTime = LocalDateTime.now()): Parsed? {
        val folded = Words.fold(text)
        if (folded.isEmpty() || folded.split(' ').size > MAX_WORDS) return null
        val t = Words.digits(folded)
        if (NEGATIVE.containsMatchIn(t) || QUESTION.containsMatchIn(t)) return if (BATTERY.containsMatchIn(t)) run(DeviceCommand.Battery) else null
        if (CANCEL.containsMatchIn(t)) return run(DeviceCommand.CancelAlarms(timers = Regex("\\b(zamanlayici|sayac)").containsMatchIn(t)))
        timer(text, t)?.let { return it }
        alarm(text, t, now)?.let { return it }
        search(text)?.let { return run(it) }
        if (BATTERY.containsMatchIn(t)) return run(DeviceCommand.Battery)
        level(t, VOLUME, volume = true)?.let { return run(DeviceCommand.Volume(it)) }
        if (SILENT.containsMatchIn(t)) return run(DeviceCommand.Volume(Level.Mute(true)))
        level(t, BRIGHTNESS, volume = false)?.let { return run(DeviceCommand.Brightness(it)) }
        switch(t)?.let { return run(it) }
        media(t)?.let { return run(DeviceCommand.Media(it)) }
        if (LOCK.containsMatchIn(t)) return run(DeviceCommand.LockScreen)
        if (SLEEP.containsMatchIn(t)) return run(DeviceCommand.Sleep)
        if (RESTART.containsMatchIn(t)) return run(DeviceCommand.Restart())
        if (POWER_OFF.containsMatchIn(t)) return run(DeviceCommand.PowerOff())
        return call(text)?.let { run(it) }
    }

    fun isCommand(text: String): Boolean = parse(text) != null

    /** "YouTube'da kedi ara": a search inside an app, not a wish to open the app. */
    fun isSearch(text: String): Boolean = search(text) != null

    private fun run(command: DeviceCommand) = Parsed.Run(command)

    private const val MAX_WORDS = 14

    /** "sesi açma", "alarm kurma" ask for the opposite; those are left to the model. */
    private val NEGATIVE = Regex("\\b(acma|kapatma|kurma|artirma|azaltma|arama|durdurma|kilitleme)(yin|sana)?\\b")
    private val QUESTION = Regex("\\b(nasil|neden|niye|nerede|nedir|kac|kacta|hangi|ne zaman)\\b")

    // ---------------------------------------------------------------- alarm

    private val ALARM = Regex("\\balarm.*\\b(kur|kurar|kursana|kurabilir|ayarla\\w*|ekle\\w*|koy\\w*)\\b|\\b(kur|ayarla)\\b.*\\balarm|\\buyandir|\\bhatirlat")
    private val PERIOD = Regex("\\b(sabah|oglen|ogle|ogleden sonra|ikindi|aksam|gece)\\w*")
    private val HALF_PAST = Regex("\\b(\\d{1,2})( \\p{L}{1,3})? bucu[kg]")
    private val HOUR_MINUTE = Regex("\\b([01]?\\d|2[0-3]) ([0-5]\\d)\\b(?! (dakika|dk|saniye|sn|saat))")
    private val PAST = Regex("\\b(\\d{1,2})( [yn]?[iu])? (ceyrek|\\d{1,2}) (gece(ye|de)?|geciyor)\\b")
    private val TO = Regex("\\b(\\d{1,2})( [yn]?[ea])? (ceyrek|\\d{1,2}) (kala|var)\\b")
    private val CANCEL = Regex("\\b(alarm|zamanlayici|sayac|hatirlatici)\\w* .*\\b(iptal|kapat|sil|durdur|kaldir)|\\biptal .*\\b(alarm|zamanlayici|sayac|hatirlatici)")
    private val WEEKDAYS = linkedMapOf(
        "pazartesi" to DayOfWeek.MONDAY, "sali" to DayOfWeek.TUESDAY, "carsamba" to DayOfWeek.WEDNESDAY, "persembe" to DayOfWeek.THURSDAY,
        "cumartesi" to DayOfWeek.SATURDAY, "cuma" to DayOfWeek.FRIDAY, "pazar" to DayOfWeek.SUNDAY,
    )
    private const val DAY_ENDING = "(?:ye|ya|a|e|yi|i|si|den|dan)?"
    private val WEEKDAY = Regex("\\b(" + WEEKDAYS.keys.joinToString("|") + ")(leri|lari)?$DAY_ENDING\\b")
    private val WORK_DAYS = Regex("\\bhafta ici")
    private val WEEKEND = Regex("\\bhafta sonu")
    private val HOUR = Regex("\\b([01]?\\d|2[0-3])\\b")

    private fun alarm(raw: String, t: String, now: LocalDateTime): Parsed? {
        if (!ALARM.containsMatchIn(t)) return null
        fun minutes(s: String) = if (s == "ceyrek") 15 else s.toInt()
        val time: Pair<Int, Int>? = PAST.find(t)?.let { it.groupValues[1].toInt() to minutes(it.groupValues[3]) }
            ?: TO.find(t)?.let { (it.groupValues[1].toInt() + 23) % 24 to 60 - minutes(it.groupValues[3]) }
            ?: HALF_PAST.find(t)?.let { it.groupValues[1].toInt() to 30 }
            ?: HOUR_MINUTE.find(t)?.let { it.groupValues[1].toInt() to it.groupValues[2].toInt() }
            ?: HOUR.find(t)?.let { it.groupValues[1].toInt() to 0 }
        val reminder = "hatirlat" in t
        if (time == null || time.first > 23 || time.second !in 0..59) {
            return if (reminder && "bana" !in t && "beni" !in t && "alarm" !in t && t.split(' ').size > 6) {
                null
            } else {
                Parsed.Ask("Saat kaça kurayım? Örneğin \"yarın 7 buçuğa alarm kur\" ya da \"10 dakika sonra hatırlat\" de.")
            }
        }
        var (hour, minute) = time
        val period = PERIOD.find(t)?.value.orEmpty()
        if (hour in 1..12) {
            hour = when {
                // "geçe" of "5'i 10 geçe" is not the night.
                period.startsWith("gece") && PAST.containsMatchIn(t) -> hour
                period.startsWith("sabah") -> hour % 12
                period.startsWith("gece") -> if (hour == 12) 0 else if (hour >= 8) hour + 12 else hour
                period.startsWith("ogle") -> if (hour >= 10) hour else hour + 12
                period.startsWith("ikindi") || period.startsWith("aksam") -> if (hour == 12) 12 else hour + 12
                // "5'te toplantıyı hatırlat" is about the afternoon.
                reminder && hour in 1..6 -> hour + 12
                reminder && day(t, now.toLocalDate()) == null && hour < 12 && LocalTime.of(hour, minute) <= now.toLocalTime() && LocalTime.of(hour + 12, minute) > now.toLocalTime() -> hour + 12
                else -> hour
            }
        }
        val every = repeats(t)
        var inDays = if (every.isEmpty()) day(t, now.toLocalDate()) else null
        // Today is the named weekday and the hour is over: next week. Past midnight "yarın" is still the morning to come.
        if (inDays == 0 && LocalTime.of(hour, minute) <= now.toLocalTime()) inDays = 7
        if (inDays == 1 && "yarin" in t && now.hour < 4 && hour >= 4) inDays = 0
        return Parsed.Run(DeviceCommand.Alarm(hour, minute, if (reminder) label(raw) else null, inDays, every))
    }

    private fun repeats(t: String): Set<DayOfWeek> {
        if (WORK_DAYS.containsMatchIn(t)) return (1..5).map { DayOfWeek.of(it) }.toSet()
        if (WEEKEND.containsMatchIn(t)) return setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)
        val always = Regex("\\bher\\b").containsMatchIn(t)
        val named = WEEKDAY.findAll(t).filter { always || it.groupValues[2].isNotEmpty() }.map { WEEKDAYS.getValue(it.groupValues[1]) }.toSet()
        if (named.isNotEmpty()) return named
        return if (Regex("\\bher (gun|sabah|aksam|gece|ogle|oglen)\\b").containsMatchIn(t)) DayOfWeek.entries.toSet() else emptySet()
    }

    /** Days from [today] to the day [t] names; null when it names none. */
    private fun day(t: String, today: LocalDate): Int? = when {
        Regex("\\b(obur|ertesi) gun").containsMatchIn(t) -> 2
        "yarin" in t -> 1
        else -> WEEKDAY.find(t)?.let { m ->
            val days = (WEEKDAYS.getValue(m.groupValues[1]).value - today.dayOfWeek.value + 7) % 7
            if (Regex("\\bhaftaya\\b").containsMatchIn(t) && days < 7) days + 7 else days
        }
    }

    // ---------------------------------------------------------------- timer

    private val DURATION = Regex("\\b(?:(\\d{1,3}) (bucuk )?|(yarim) )(saat|dakika|dk|saniye|sn)\\w*")
    private val TIMER = Regex("\\b(zamanlayici|sayac|geri say|kronometre|sonra|sonraya|hatirlat|haber ver|uyandir|say\\b)")

    private fun timer(raw: String, t: String): Parsed? {
        val wantsTimer = Regex("\\b(zamanlayici|sayac|geri say)").containsMatchIn(t)
        val parts = DURATION.findAll(t).toList()
        val later = Regex("\\bsonra(ya|sina)?\\b").containsMatchIn(t) && Regex("\\b(alarm|hatirlat|haber ver|uyandir|cal)").containsMatchIn(t)
        if (!wantsTimer && !later) return null
        val seconds = parts.sumOf { m ->
            val unit = when (m.groupValues[4]) {
                "saat" -> 3600
                "dakika", "dk" -> 60
                else -> 1
            }
            val n = m.groupValues[1].toIntOrNull()
            if (n == null) unit / 2 else n * unit + if (m.groupValues[2].isNotEmpty()) unit / 2 else 0
        }
        if (seconds <= 0) {
            return if (wantsTimer && Regex("\\b(kur|baslat|ayarla|ac)").containsMatchIn(t)) {
                Parsed.Ask("Kaç dakikalık olsun? Örneğin \"10 dakikalık zamanlayıcı kur\" de.")
            } else {
                null
            }
        }
        if (seconds > MAX_TIMER || !TIMER.containsMatchIn(t)) return null
        return Parsed.Run(DeviceCommand.Timer(seconds, if ("hatirlat" in t) label(raw) else null))
    }

    private const val MAX_TIMER = 24 * 3600

    private val NOT_LABEL = Regex(
        "\\d+\\w*|(bana|beni|lutfen|tini|bugun|yarin|sabah\\w*|ogle\\w*|sonra|aksam\\w*|gece|geceleyin|ikindi\\w*|saat\\w*|dakika\\w*|dk|saniye\\w*|sn|" +
            "bucuk\\w*|yarim|ceyrek|kala|var|hatirlat\\w*|gun\\w*|her|hafta\\w*|ici|sonu|obur|pazar\\w*|sali\\w*|carsamba\\w*|persembe\\w*|cuma\\w*|misin|musun|icin|de|da|te|ta|e|a|ye|ya|i|yi|u|yu|alarm|kur|diye)",
    )

    /** What to be reminded of: the words left when the time and the request are taken out. */
    internal fun label(raw: String): String? = raw.trim().split(Regex("\\s+"))
        .filter { w ->
            val f = Words.digits(Words.fold(w))
            f.isNotEmpty() && f.split(' ').any { !NOT_LABEL.matches(it) }
        }
        .joinToString(" ").trim(' ', ',', '.', '!', '?', '"').take(80).ifEmpty { null }?.replaceFirstChar { it.titlecase(Words.TR) }

    // --------------------------------------------------------------- levels

    private val VOLUME = Regex("\\bses(i|ini|in|ler|leri)?\\b(?! (kaydi|kayit|kaydedici))")
    private val BRIGHTNESS = Regex("\\bparlakli\\w*|\\bekran(i|in|imi)? (isig\\w*|karart|aydinlat|kis)")
    private val SILENT = Regex("\\bsessize? (al|yap|mod)|\\bsustur")
    private val UP = Regex("\\b(ac|artir|yukselt|cikar|aydinlat|cogalt)")
    private val DOWN = Regex("\\b(kis|azalt|dusur|indir|alcalt|karart)")
    private val OFF = Regex("\\b(kapat|kes)")
    private val FULL = Regex("\\b(sonuna kadar|en yuksek|tam|full|fulle|maksimum)\\b")
    private val LOWEST = Regex("\\b(en dusuk|minimum|en az)\\b")
    private val HALF = Regex("\\byari(ya|sina)?\\b")
    private val PERCENT = Regex("\\b(\\d{1,3})\\b")
    private val SET = Regex("\\b(yap|ayarla|getir|olsun|cikar|indir|ac|kis|dusur|al|cek)")

    private fun level(t: String, subject: Regex, volume: Boolean): Level? {
        if (!subject.containsMatchIn(t) || "uygulama" in t) return null
        val number = PERCENT.find(t)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it in 0..100 }
        return when {
            FULL.containsMatchIn(t) && SET.containsMatchIn(t) -> Level.To(100)
            LOWEST.containsMatchIn(t) && SET.containsMatchIn(t) -> Level.To(if (volume) 0 else 5)
            HALF.containsMatchIn(t) && SET.containsMatchIn(t) -> Level.To(50)
            number != null && Regex("\\b\\d+ (artir|yukselt|azalt|dusur|kis)").containsMatchIn(t) && "yuzde" !in t -> Level.By(if (DOWN.containsMatchIn(t)) -number else number)
            number != null && SET.containsMatchIn(t) -> Level.To(number)
            volume && OFF.containsMatchIn(t) -> Level.Mute(true)
            DOWN.containsMatchIn(t) -> Level.By(-STEP)
            UP.containsMatchIn(t) -> Level.By(STEP)
            else -> null
        }
    }

    private const val STEP = 20

    // ------------------------------------------------------------- switches

    private val ON_WORD = Regex("\\b(ac|acar|acsana|acabilir|yak|yakar|baglan|etkinlestir)\\b")
    private val OFF_WORD = Regex("\\b(kapat|kapatir|kapatsana|sondur|kes|devre disi)\\b")
    private val RADIOS = listOf(
        DeviceCommand.Radio.TORCH to Regex("\\b(el )?(fener|flas)\\w*"),
        DeviceCommand.Radio.WIFI to Regex("\\b(wifi|wi fi|kablosuz)\\w*"),
        DeviceCommand.Radio.BLUETOOTH to Regex("\\b(bluetooth|blutut|bluetut)\\w*"),
        DeviceCommand.Radio.MOBILE_DATA to Regex("\\b(mobil|hucresel) veri\\w*"),
    )

    private fun switch(t: String): DeviceCommand.Switch? {
        if ("uygulama" in t || "ayar" in t) return null
        val what = RADIOS.firstOrNull { it.second.containsMatchIn(t) }?.first ?: return null
        return when {
            OFF_WORD.containsMatchIn(t) -> DeviceCommand.Switch(what, false)
            ON_WORD.containsMatchIn(t) -> DeviceCommand.Switch(what, true)
            else -> null
        }
    }

    // ---------------------------------------------------------------- media

    private fun media(t: String): DeviceCommand.MediaKey? {
        val song = Regex("\\b(muzi|sarki|parca|medya|calan)").containsMatchIn(t)
        return when {
            !song -> null
            Regex("\\b(onceki|basa al)\\b").containsMatchIn(t) -> DeviceCommand.MediaKey.PREVIOUS
            Regex("\\b(sonraki|siradaki|degistir|atla|gec)\\b").containsMatchIn(t) -> DeviceCommand.MediaKey.NEXT
            Regex("\\b(durdur|duraklat|kapat|kes|sustur)(sana|ur musun|ir misin|er misin)?\\b").containsMatchIn(t) -> DeviceCommand.MediaKey.PAUSE
            // "müziği aç" is left alone: that is also how the Music app is asked for.
            Regex("\\b(cal|oynat|baslat|surdur|devam et|devam ettir)(sana|ar misin|ir misin|er misin)?\\b").containsMatchIn(t) -> DeviceCommand.MediaKey.PLAY
            else -> null
        }
    }

    // --------------------------------------------------------------- device

    private val BATTERY = Regex("\\b(pil|sarj|batarya)\\w* (yuzde )?(kac|ne kadar|durumu|seviyesi)|\\bne kadar (pil|sarj)\\w*")
    private val DEVICE = "(bilgisayar|telefon|ekran|pc|cihaz)(i|u|imi|umu)?"
    private val LOCK = Regex("^((lutfen|tini|hadi) )*($DEVICE )?kilitle(r misin|sene)?( lutfen)?$")
    private val SLEEP = Regex("\\b($DEVICE uyut|$DEVICE uyku\\w* (al|gecir|moduna al)|uyku moduna (al|gec))")
    private val POWER_OFF = Regex("^((lutfen|tini|hadi) )*(bilgisayar|telefon|pc|cihaz)(i|u|imi|umu)? kapat(ir misin|sana)?( lutfen)?$")
    private val RESTART = Regex("\\b(bilgisayar|telefon|pc|cihaz)(i|u|imi|umu)? (yeniden baslat|resetle|tekrar baslat)")

    // --------------------------------------------------------------- search

    private const val ASK = "(?:ara(?:t|r mısın|sana|tır mısın)?|aç(?:ar mısın|sana)?|bul(?:ur musun|sana)?|izle|göster)"
    private val YOUTUBE = Regex("(?:youtube|yt)['’]?(?:da|de|dan|den|ta|te)\\s+(.+?)(?:\\s+$ASK)?(?:\\s+lütfen)?[.!?]*")
    private val WEB = Regex("(?:[iı]nternet|google|web|net)['’]?(?:te|ta|de|da|den|dan|ten|tan)\\s+(.+?)\\s+(?:ara(?:t|r mısın|sana|ştır)?|bul|bak)(?:\\s+lütfen)?[.!?]*")
    private val GOOGLE_IT = Regex("(.+?)(?:['’][yn]?[ıiuü])?\\s+google['’]?la[.!?]*")
    private val MAPS = Regex("(.+?)(?:['’]?(?:y[ea]|n[ea]|[ea]))?\\s+(?:nasıl gid(?:erim|ilir|eceğim)|yol tarifi(?:\\s+ver)?|giden yol)[.!?]*")
    private val ON_MAP = Regex("harita(?:da|lar['’]?da)\\s+(.+?)\\s+(?:göster|ara|bul|aç)[.!?]*")

    /**
     * The first group of [r], matched against all of [t] in Turkish lower case ("İnternette" too) but
     * returned as it was written.
     */
    private fun said(r: Regex, t: String): String? {
        val lower = t.lowercase(Words.TR)
        val m = r.matchEntire(lower) ?: return null
        val range = m.groups[1]?.range ?: return null
        return if (lower.length == t.length) t.substring(range) else m.groupValues[1]
    }

    private fun search(raw: String): DeviceCommand.Search? {
        val t = raw.trim()
        fun of(site: DeviceCommand.Site, r: Regex) = said(r, t)?.trim(' ', '"', '\'')?.takeIf { it.isNotEmpty() }?.let { DeviceCommand.Search(site, it) }
        return of(DeviceCommand.Site.YOUTUBE, YOUTUBE)
            ?: of(DeviceCommand.Site.WEB, WEB)
            ?: of(DeviceCommand.Site.WEB, GOOGLE_IT)
            ?: of(DeviceCommand.Site.MAPS, ON_MAP)
    }

    /** "Kadıköy'e nasıl giderim": a question, so it is looked for apart from the commands. */
    fun directions(raw: String): DeviceCommand.Search? =
        said(MAPS, raw.trim())?.trim()?.takeIf { it.isNotEmpty() && it.split(' ').size <= 6 }
            ?.let { DeviceCommand.Search(DeviceCommand.Site.MAPS, it) }

    // ----------------------------------------------------------------- call

    private val CALL_NUMBER = Regex("(\\+?[\\d ()-]{3,20})['’]?(?:[yn]?[ıiuüea])?\\s*(?:numarasını\\s+|numarayı\\s+)?(?:ara|çevir|arar mısın)[.!]*")
    private val CALL_NAME = Regex("(\\p{L}+(?:\\s\\p{L}+)?)(?:['’][yn]?[ıiuü])\\s+(?:ara|arar mısın|arasana)[.!]*")
    private val CALL_KIN = Regex("((?:anne|baba|kardeş|abla|abi|eş|dede|nine|teyze|amca|dayı|hala)(?:m|im|ım|üm|um|mi|mı|emi|abı)?[ıi]?)\\s+(?:ara|arar mısın|arasana)[.!]*")

    private fun call(raw: String): DeviceCommand.Call? {
        val t = raw.trim()
        said(CALL_NUMBER, t)?.let { m ->
            val number = m.filter { it.isDigit() || it == '+' }
            if (number.length >= 3) return DeviceCommand.Call(number)
        }
        return (said(CALL_NAME, t) ?: said(CALL_KIN, t))?.let { DeviceCommand.Call(it.trim()) }
    }
}
