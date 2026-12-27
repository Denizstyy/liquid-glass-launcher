package com.liquidglass.tini

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols

/**
 * Arithmetic said or typed in Turkish: "12*7", "144 bölü 12 kaç eder", "250'nin yüzde 18'i".
 * Small models get sums wrong, so these are worked out exactly instead.
 */
object Calculator {
    /** The answer as "12 × 7 = 84", or null when [text] is not a sum. */
    fun answer(text: String): String? = solve(text)?.let { it.expression + " = " + format(it.value) }

    /** A sum worked out: [expression] as it is written on paper. */
    data class Sum(val expression: String, val value: BigDecimal)

    fun solve(text: String): Sum? {
        val expression = expression(text) ?: return null
        val value = evaluate(expression) ?: return null
        return Sum(pretty(expression), value)
    }

    private val PERCENT_OF = Regex("(\\d+(?:\\.\\d+)?)(?:'?[\\p{L}]+)?\\s+(?:y[üu]zde\\s*|%\\s*)(\\d+(?:\\.\\d+)?)(?:'?[\\p{L}]+)?")
    private val TAIL = Regex("\\s*(=|ka[çc](t[ıi]r| eder| yapar)?|ne eder|ne yapar|nedir|eder|hesapla(r m[ıi]s[ıi]n|sana)?|sonucu)\\s*$")
    /** Whole words only. Not \\b: Java and Android disagree on whether "ü" and "ı" are letters there. */
    private fun word(w: String) = Regex("(?<![\\p{L}\\d])(?:$w)(?!\\p{L})")
    private val WORDS = listOf(
        word("art[ıi]") to "+", word("eksi") to "-", word("[çc]arp[ıi]|kere|kez") to "*", word("b[öo]l[üu]") to "/",
        Regex("(?<=[\\d)])\\s*[xX×]\\s*(?=[\\d(])") to "*", Regex("[÷:]") to "/", Regex("−") to "-", Regex("·") to "*",
    )
    private val ONLY_MATH = Regex("[\\d.+\\-*/() ^]+")
    private val HAS_OPERATOR = Regex("\\d\\)*\\s*[+\\-*/^]\\s*[\\d(\\-]")
    /** "24-12-2026", "1/2/2026" and phone numbers are not sums. */
    private val DATE = Regex("\\d{1,2}([-/.])\\d{1,2}\\1\\d{2,4}|\\d{3,4}-\\d{3}-\\d{2,4}(-\\d+)?")

    fun isDate(text: String): Boolean = DATE.matches(text.trim())

    private fun expression(text: String): String? {
        if (text.length > MAX_LENGTH || text.none { it.isDigit() }) return null
        var t = text.trim().lowercase(Words.TR).trimEnd('?', '!', ' ')
        while (true) {
            val shorter = TAIL.replace(t, "").trimEnd('?', ' ')
            if (shorter == t) break
            t = shorter
        }
        // Turkish numbers: a comma is the decimal mark, a dot groups thousands.
        t = Regex("(?<=\\d)\\.(?=\\d{3}(\\D|$))").replace(t, "").replace(Regex("(?<=\\d),(?=\\d)"), ".")
        PERCENT_OF.matchEntire(t)?.let { return "${it.groupValues[1]}*${it.groupValues[2]}/100" }
        for ((from, to) in WORDS) t = from.replace(t, to)
        t = t.replace(Regex("\\s+"), " ").trim()
        if (DATE.matches(t) || !ONLY_MATH.matches(t) || !HAS_OPERATOR.containsMatchIn(t)) return null
        return t
    }

    /** Null for anything that does not parse, and for a division by zero. */
    internal fun evaluate(expression: String): BigDecimal? = try {
        Parser(expression.replace(" ", "")).run()
    } catch (e: ArithmeticException) {
        null
    } catch (e: NumberFormatException) {
        null
    } catch (e: IllegalStateException) {
        null
    }

    private class Parser(private val s: String) {
        private var i = 0

        fun run(): BigDecimal {
            val v = sum()
            check(i == s.length)
            return v
        }

        private fun sum(): BigDecimal {
            var v = product()
            while (i < s.length && s[i] in "+-") v = if (s[i++] == '+') v.add(product()) else v.subtract(product())
            return v
        }

        private fun product(): BigDecimal {
            var v = power()
            while (i < s.length && s[i] in "*/") v = if (s[i++] == '*') v.multiply(power(), PRECISION) else v.divide(power(), PRECISION)
            return v
        }

        private fun power(): BigDecimal {
            val base = signed()
            if (i >= s.length || s[i] != '^') return base
            i++
            val exponent = power().intValueExact()
            check(exponent in -MAX_POWER..MAX_POWER)
            return base.pow(exponent, PRECISION)
        }

        private fun signed(): BigDecimal {
            check(i < s.length)
            if (s[i] == '-') {
                i++
                return signed().negate()
            }
            if (s[i] == '(') {
                i++
                val v = sum()
                check(i < s.length && s[i++] == ')')
                return v
            }
            val start = i
            while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
            check(i > start)
            return BigDecimal(s.substring(start, i))
        }
    }

    /** The Turkish way: 1.234,5 and at most six decimals. */
    fun format(value: BigDecimal): String {
        val symbols = DecimalFormatSymbols(Words.TR)
        val big = value.abs()
        if (big.signum() != 0 && (big >= BigDecimal.TEN.pow(15) || big < BigDecimal.ONE.movePointLeft(6))) {
            return DecimalFormat("0.######E0", symbols).format(value)
        }
        return DecimalFormat("#,##0.######", symbols).apply { roundingMode = RoundingMode.HALF_UP }.format(value)
    }

    private fun pretty(expression: String): String = expression.replace(" ", "")
        .replace(Regex("\\d+(\\.\\d+)?")) { it.value.replace('.', ',') }
        .replace("*", " × ").replace("/", " ÷ ").replace("+", " + ")
        .replace(Regex("(?<=[\\d)])-"), " − ")

    private const val MAX_LENGTH = 120
    private const val MAX_POWER = 999
    private val PRECISION = MathContext(24)
}
