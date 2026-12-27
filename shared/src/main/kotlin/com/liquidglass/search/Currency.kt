package com.liquidglass.search

import com.liquidglass.tini.Calculator
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.math.BigDecimal
import java.math.MathContext
import java.net.HttpURLConnection
import java.net.URI

/** Recognises questions about money; needs no network. */
object Money {
    data class Question(val amount: Double, val from: String, val to: String)

    private val NAMES = mapOf(
        "$" to "USD", "dolar" to "USD", "dollar" to "USD", "dollars" to "USD", "€" to "EUR", "euro" to "EUR", "avro" to "EUR", "euros" to "EUR",
        "₺" to "TRY", "tl" to "TRY", "lira" to "TRY", "£" to "GBP", "sterlin" to "GBP", "¥" to "JPY", "yen" to "JPY", "frank" to "CHF", "yuan" to "CNY",
    )
    /** What the European Central Bank publishes. */
    private val CODES = setOf(
        "EUR", "USD", "JPY", "CZK", "DKK", "GBP", "HUF", "PLN", "RON", "SEK", "CHF", "ISK", "NOK", "TRY", "AUD", "BRL", "CAD", "CNY", "HKD", "IDR",
        "ILS", "INR", "KRW", "MXN", "MYR", "NZD", "PHP", "SGD", "THB", "ZAR",
    )
    private val SIGN_FIRST = Regex("([$€₺£¥])\\s*(\\d[\\d.,]*)(.*)")

    private fun find(name: String): String? = NAMES[name] ?: name.replace('ı', 'i').uppercase(java.util.Locale.ROOT).takeIf { it in CODES }

    /** An amount alone is converted to lira, lira to dollars. */
    fun parse(text: String): Question? {
        val t = SIGN_FIRST.matchEntire(text.trim())?.destructured?.let { (sign, amount, rest) -> "$amount $sign$rest" } ?: text
        val question = com.liquidglass.search.Question.parse(t, ::find)
        if (question != null) return Question(question.amount.toDouble(), question.from, question.to).takeIf { it.from != it.to }
        val (amount, rest) = com.liquidglass.search.Question.split(t) ?: return null
        val from = find(rest.trim()) ?: return null
        return Question(amount.toDouble(), from, if (from == "TRY") "USD" else "TRY")
    }
}

/**
 * The European Central Bank's daily reference rates, kept in [file] for half a day. Nothing is
 * downloaded until [convert] is called, and nothing about the question is sent. Blocks.
 */
class CurrencyRates(private val file: File, private val clock: () -> Long = System::currentTimeMillis, private val fetch: () -> String = ::download) {
    private class Rates(val date: String, val perEuro: Map<String, BigDecimal>)

    private var rates: Rates? = null
    private var readAt = 0L
    private var triedAt = Long.MIN_VALUE

    @Synchronized
    fun convert(question: Money.Question): Answer? {
        val now = clock()
        if (rates == null && file.isFile) {
            rates = try { parse(file.readText()) } catch (e: IOException) { null }
            if (rates != null) readAt = file.lastModified()
        }
        if ((rates == null || now - readAt > KEEP_MS) && (triedAt == Long.MIN_VALUE || now - triedAt > RETRY_MS)) {
            triedAt = now
            refresh(now)
        }
        val known = rates ?: return null
        val from = known.perEuro[question.from] ?: return null
        val to = known.perEuro[question.to] ?: return null
        val amount = BigDecimal(question.amount)
        val value = amount.multiply(to).divide(from, MathContext(20)).setScale(if (question.amount < 1) 4 else 2, java.math.RoundingMode.HALF_UP)
        return Answer("${Calculator.format(value)} ${question.to}", "${Calculator.format(amount)} ${question.from} · Avrupa Merkez Bankası kuru, ${known.date}", QuickAnswer.plain(value))
    }

    private fun refresh(now: Long) {
        try {
            val text = fetch()
            val fresh = parse(text) ?: return
            rates = fresh
            readAt = now
            file.parentFile?.mkdirs()
            file.writeText(text)
            file.setLastModified(now)
        } catch (e: IOException) {
            // Offline: older rates still answer, with their date on them.
        }
    }

    private fun parse(xml: String): Rates? {
        val (y, m, d) = DATE.find(xml)?.destructured ?: return null
        val found = RATE.findAll(xml).associate { it.groupValues[1] to BigDecimal(it.groupValues[2]) }.filterValues { it.signum() > 0 }
        return if (found.isEmpty()) null else Rates("$d.$m.$y", found + ("EUR" to BigDecimal.ONE))
    }

    companion object {
        const val SOURCE = "https://www.ecb.europa.eu/stats/eurofxref/eurofxref-daily.xml"
        private val DATE = Regex("time=['\"](\\d{4})-(\\d{2})-(\\d{2})['\"]")
        private val RATE = Regex("currency=['\"]([A-Z]{3})['\"]\\s+rate=['\"](\\d{1,12}(?:\\.\\d{1,12})?)['\"]")
        private const val KEEP_MS = 12 * 3_600_000L
        private const val RETRY_MS = 5 * 60_000L
        private const val MAX_BYTES = 256 * 1024

        private fun download(): String {
            val connection = URI(SOURCE).toURL().openConnection() as HttpURLConnection
            connection.connectTimeout = 5_000
            connection.readTimeout = 5_000
            try {
                if (connection.responseCode != 200) throw IOException("HTTP ${connection.responseCode}")
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(8 * 1024)
                connection.inputStream.use { input ->
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        if (out.size() > MAX_BYTES) throw IOException("Beklenenden büyük yanıt")
                    }
                }
                return out.toString("UTF-8")
            } finally {
                connection.disconnect()
            }
        }
    }
}
