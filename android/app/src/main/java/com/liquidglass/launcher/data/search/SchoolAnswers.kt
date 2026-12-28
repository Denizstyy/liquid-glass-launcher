package com.liquidglass.launcher.data.search

import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.random.Random

/** What a sum cannot say: averages, common divisors, factors, small equations; and chance. */
object SchoolAnswers {
    private val turkish = Locale.forLanguageTag("tr-TR")
    private const val NUM = "\\d{1,12}(?:[.,]\\d{1,6})?"
    private val SPACE = Regex("\\s+")
    private val MARK = Regex("($NUM)(?:\\s*[x×*]\\s*($NUM))?")
    private val MEAN = Regex("(?:not\\s+)?ortalama(?:s[ıi])?")
    private val DIVISOR = Regex("ebob|obeb")
    private val MULTIPLE = Regex("ekok|okek")
    private val FACTORS = Regex("(?:asal )?çarpanlar(?:[ıi]|[ıi]na ay[ıi]r)?")
    private val PRIME = Regex("asal m[ıi]\\??")
    private val TERM = Regex("([+-]?)(?:($NUM)\\*?)?(X|x)?")
    private val RANGE = Regex("rast?gele(?: say[ıi])?(?: (\\d{1,9})\\s*[- ]\\s*(\\d{1,9}))?")
    private val LOTS = Regex("kura(?: çek)?\\s*:?\\s+(.+)")

    fun answer(query: String, random: Random = Random.Default): SearchAnswer? {
        val text = query.trim().replace(SPACE, " ")
        if (text.length !in 3..200) return null
        val low = text.lowercase(turkish)
        return chance(low, text, random) ?: equation(low, text) ?: withWord(low, text)
    }

    private fun withWord(low: String, text: String): SearchAnswer? {
        /** The rest of the line, if [word] starts or ends it. */
        fun without(word: Regex): String? {
            val found = word.findAll(low).firstOrNull { it.range.first == 0 || it.range.last == low.lastIndex } ?: return null
            return low.removeRange(found.range).trim(' ', ':', '=')
        }
        without(MEAN)?.let { return mean(it)?.let { value -> SearchAnswer(text, value) } }
        without(DIVISOR)?.let { return whole(it)?.takeIf { n -> n.size > 1 }?.let { n -> SearchAnswer(text, n.reduce(::gcd).toString()) } }
        without(MULTIPLE)?.let { rest ->
            val numbers = whole(rest)?.takeIf { it.size > 1 } ?: return null
            val value = numbers.reduce { a, b ->
                val part = a / gcd(a, b)
                if (part > Long.MAX_VALUE / b) return null
                part * b
            }
            return SearchAnswer(text, value.toString())
        }
        without(FACTORS)?.let { return whole(it)?.singleOrNull()?.takeIf { n -> n > 1 }?.let { n -> SearchAnswer(text, factors(n).joinToString(" × ") { (p, times) -> "$p${power(times)}" }) } }
        without(PRIME)?.let { rest ->
            val n = whole(rest)?.singleOrNull() ?: return null
            val parts = if (n < 2) emptyList() else factors(n)
            val prime = parts.size == 1 && parts[0].second == 1
            return SearchAnswer(text, if (prime) "Evet, asal" else if (n < 2) "Hayır" else "Hayır, ${parts[0].first} ile bölünür")
        }
        return null
    }

    /** "70 85 90", or with what each counts for: "70x2 85x3". */
    private fun mean(rest: String): String? {
        val words = rest.replace(Regex("\\s*([x×*])\\s*"), "$1").replace(Regex("[;/]|, | ve "), " ").split(' ').filter { it.isNotEmpty() }
        val marks = words.map { word ->
            val found = MARK.matchEntire(word) ?: return null
            decimal(found.groupValues[1]) to (found.groupValues[2].ifEmpty { null }?.let(::decimal) ?: BigDecimal.ONE)
        }
        val weight = marks.fold(BigDecimal.ZERO) { sum, it -> sum + it.second }
        if (marks.size < 2 || weight.signum() == 0) return null
        return written(marks.fold(BigDecimal.ZERO) { sum, it -> sum + it.first * it.second }.divide(weight, 2, RoundingMode.HALF_UP))
    }

    private fun decimal(text: String) = BigDecimal(text.replace(',', '.'))

    private fun written(number: BigDecimal): String =
        (if (number.signum() == 0) BigDecimal.ZERO else number.stripTrailingZeros()).toPlainString().replace('.', ',').replace("-", "−")

    /** Whole numbers above zero and nothing else; null when there is something else. */
    private fun whole(rest: String): List<Long>? =
        rest.replace(Regex("[,;]| ve | ile "), " ").split(' ').filter { it.isNotEmpty() }
            .map { word -> word.takeIf { it.length <= 12 }?.toLongOrNull()?.takeIf { it > 0 } ?: return null }.takeIf { it.isNotEmpty() }

    private tailrec fun gcd(a: Long, b: Long): Long = if (b == 0L) a else gcd(b, a % b)

    /** At most a million steps: a number typed here has 12 digits. */
    private fun factors(number: Long): List<Pair<Long, Int>> {
        var left = number
        val found = mutableListOf<Pair<Long, Int>>()
        var p = 2L
        while (p * p <= left) {
            var times = 0
            while (left % p == 0L) {
                left /= p
                times++
            }
            if (times > 0) found += p to times
            p += if (p == 2L) 1 else 2
        }
        if (left > 1) found += left to 1
        return found
    }

    private fun power(times: Int) = if (times == 1) "" else times.toString().map { "⁰¹²³⁴⁵⁶⁷⁸⁹"[it - '0'] }.joinToString("")

    /** One unknown, x, up to its square: "3x+5=20", "x²-5x+6=0". */
    private fun equation(low: String, text: String): SearchAnswer? {
        if ('x' !in low || low.count { it == '=' } != 1) return null
        val plain = low.replace(" ", "").replace('−', '-').replace("x²", "X").replace("x^2", "X")
        val (left, right) = plain.split('=').map { side(it) ?: return null }
        val (a, b, c) = left.zip(right) { l, r -> l - r }
        val value = when {
            a != 0.0 -> {
                val under = b * b - 4 * a * c
                val far = abs(b * b) + abs(4 * a * c)
                when {
                    abs(under) <= far * 1e-12 -> root(-b / (2 * a))
                    under < 0 -> "Gerçek kökü yok"
                    else -> listOf((-b - sqrt(under)) / (2 * a), (-b + sqrt(under)) / (2 * a)).sorted().joinToString(" veya ") { root(it) }
                }
            }
            b != 0.0 -> root(-c / b)
            else -> return null
        }
        return SearchAnswer(text, value)
    }

    private fun root(x: Double): String {
        val short = BigDecimal(x).setScale(4, RoundingMode.HALF_UP)
        val exact = abs(short.toDouble() - x) <= 1e-9 * maxOf(1.0, abs(x))
        return "x ${if (exact) "=" else "≈"} ${written(short)}"
    }

    /** How much of x², of x and of nothing is on one side. */
    private fun side(text: String): List<Double>? {
        val sums = doubleArrayOf(0.0, 0.0, 0.0)
        var at = 0
        while (at < text.length) {
            val found = TERM.matchAt(text, at) ?: return null
            val (sign, number, unknown) = found.destructured
            // Between two of them there has to be a sign.
            if ((number.isEmpty() && unknown.isEmpty()) || (at > 0 && sign.isEmpty())) return null
            val size = (if (number.isEmpty()) 1.0 else number.replace(',', '.').toDouble()) * if (sign == "-") -1 else 1
            sums[when (unknown) { "X" -> 0; "x" -> 1; else -> 2 }] += size
            at = found.range.last + 1
        }
        return if (at == 0) null else sums.asList()
    }

    private fun chance(low: String, text: String, random: Random): SearchAnswer? {
        if (low == "yazı tura" || low == "yazı tura at") return SearchAnswer(text, if (random.nextBoolean()) "Yazı" else "Tura")
        if (low == "zar" || low == "zar at") return SearchAnswer(text, (1 + random.nextInt(6)).toString())
        RANGE.matchEntire(low)?.let { found ->
            val from = found.groupValues[1].toLongOrNull() ?: 1
            val to = found.groupValues[2].toLongOrNull() ?: 100
            return if (from < to) SearchAnswer(if (found.groupValues[1].isEmpty()) "$text (1-100)" else text, random.nextLong(from, to + 1).toString()) else null
        }
        LOTS.matchEntire(low)?.let { found ->
            // As it was typed, not in small letters.
            val names = (if (low.length == text.length) text.substring(found.groups[1]!!.range) else found.groupValues[1]).split(',').map { it.trim() }.filter { it.isNotEmpty() }
            return if (names.size > 1) SearchAnswer(text, names.random(random)) else null
        }
        return null
    }
}
