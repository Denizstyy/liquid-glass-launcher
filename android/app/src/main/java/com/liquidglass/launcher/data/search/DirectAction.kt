package com.liquidglass.launcher.data.search

import android.content.Intent
import android.net.Uri

/** What a phone number, an address or a site typed into the search can be used for right away. */
sealed interface DirectAction {
    val title: String
    val failure: String
    fun intent(): Intent

    /** Opens the dialer with the number in it; the call is the user's to make. */
    data class Dial(val number: String) : DirectAction {
        override val title get() = "Ara: $number"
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

    companion object {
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
