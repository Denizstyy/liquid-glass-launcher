package com.liquidglass.launcher.data.search

import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import com.liquidglass.launcher.data.apps.AppSearchEngine

/** What a phone number, an address, a site, a length of time or an hour typed into the search can be used for right away. */
sealed interface DirectAction {
    val title: String
    val failure: String
    fun intent(): Intent

    /** Opens the dialer with the number in it; the call is the user's to make. */
    data class Dial(val number: String, val name: String? = null) : DirectAction {
        override val title get() = "Ara: ${name ?: number}"
        override val failure get() = "Telefon uygulaması bulunamadı"
        override fun intent() = Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null))
    }

    data class Text(val number: String) : DirectAction {
        override val title get() = "Mesaj yaz: $number"
        override val failure get() = "Mesaj uygulaması bulunamadı"
        override fun intent() = Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", number, null))
    }

    data class Mail(val address: String) : DirectAction {
        override val title get() = "E-posta yaz: $address"
        override val failure get() = "E-posta uygulaması bulunamadı"
        override fun intent() = Intent(Intent.ACTION_SENDTO, Uri.fromParts("mailto", address, null))
    }

    data class Site(val address: String) : DirectAction {
        override val title get() = "Siteyi aç: ${address.substringAfter("://")}"
        override val failure get() = "Tarayıcı bulunamadı"
        override fun intent() = Intent(Intent.ACTION_VIEW, Uri.parse(if ("://" in address) address else "https://$address"))
    }

    data class Timer(val seconds: Int) : DirectAction {
        override val title get() = "Zamanlayıcı başlat: " + listOf(seconds / 3600 to "sa", seconds / 60 % 60 to "dk", seconds % 60 to "sn").filter { it.first > 0 }.joinToString(" ") { "${it.first} ${it.second}" }
        override val failure get() = "Saat uygulaması bulunamadı"
        override fun intent() = Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, seconds).putExtra(AlarmClock.EXTRA_SKIP_UI, false)
    }

    data class Alarm(val hour: Int, val minute: Int) : DirectAction {
        override val title get() = "Alarm kur: %02d.%02d".format(hour, minute)
        override val failure get() = "Saat uygulaması bulunamadı"
        override fun intent() = Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, hour).putExtra(AlarmClock.EXTRA_MINUTES, minute).putExtra(AlarmClock.EXTRA_SKIP_UI, false)
    }

    companion object {
        private const val TIMER_WORD = "zamanlayici|sayac|geri sayim"
        private val TIMER = Regex("(?:(?:$TIMER_WORD)\\s+)?(?:(\\d{1,2}) ?(?:sa|saat))? ?(?:(\\d{1,3}) ?(?:dk|dakika))? ?(?:(\\d{1,4}) ?(?:sn|saniye))?(?:\\s+(?:$TIMER_WORD))?")
        private val ALARM = Regex("(alarm(?: kur)?\\s+)?(\\d{1,2})(?:([:.])(\\d{2}))?(\\s+alarm)?")

        /** "10 dk", "1 sa 30 dk zamanlayıcı"; "alarm 7.30", "07:30". Android's clock app shows them and has the last word. */
        fun ofTime(query: String): DirectAction? {
            val q = AppSearchEngine.normalize(query)
            if (q.none(Char::isDigit)) return null
            TIMER.matchEntire(q)?.let { found ->
                val (hours, minutes, seconds) = found.destructured
                val total = (hours.toIntOrNull() ?: 0) * 3600 + (minutes.toIntOrNull() ?: 0) * 60 + (seconds.toIntOrNull() ?: 0)
                // What the clock apps take.
                if (total in 1..86_400) return Timer(total)
            }
            ALARM.matchEntire(q)?.let { found ->
                val (before, hour, colon, minute, after) = found.destructured
                // "7.30" alone is a number, and "7" too.
                val meant = before.isNotEmpty() || after.isNotEmpty() || colon == ":"
                val h = hour.toInt()
                val m = minute.toIntOrNull() ?: 0
                if (meant && h in 0..23 && m in 0..59) return Alarm(h, m)
            }
            return null
        }

        private val NUMBER = Regex("\\+?[0-9][0-9 ()-]*")
        private val MAIL = Regex("[A-Za-z0-9._%+-]+@([A-Za-z0-9-]+\\.)+[A-Za-z]{2,}")
        private val SITE = Regex("(https?://)?([a-z0-9-]+\\.)+([a-z]{2,})(:[0-9]{1,5})?([/?#]\\S*)?", RegexOption.IGNORE_CASE)

        /** Without "https" or "www" a name with a dot is as often a file or a package. */
        private val ENDINGS = setOf(
            "com", "net", "org", "edu", "gov", "tr", "io", "dev", "app", "co", "me", "tv", "info", "biz", "eu", "de", "uk", "fr", "nl", "az", "ai", "xyz", "gg", "site", "online", "shop", "blog",
        )

        fun of(query: String): List<DirectAction> {
            val q = query.trim()
            if (NUMBER.matches(q)) {
                val number = q.filter { it.isDigit() || it == '+' }
                val digits = number.count(Char::isDigit)
                return if (digits in 7..15) listOf(Dial(number), Text(number)) else if (number == "112") listOf(Dial(number)) else emptyList()
            }
            if (MAIL.matches(q)) return listOf(Mail(q))
            val site = SITE.matchEntire(q) ?: return emptyList()
            val sure = site.groupValues[1].isNotEmpty() || q.startsWith("www.", ignoreCase = true)
            return if (sure || site.groupValues[3].lowercase() in ENDINGS) listOf(Site(q)) else emptyList()
        }
    }
}
