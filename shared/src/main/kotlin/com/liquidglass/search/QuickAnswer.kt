package com.liquidglass.search

import com.liquidglass.tini.Calculator
import java.math.BigDecimal
import java.math.BigInteger
import java.math.MathContext
import java.math.RoundingMode

/** A result shown above everything else: [text] large, [detail] under it, [copy] for the clipboard. */
data class Answer(val text: String, val detail: String, val copy: String)

/**
 * What the search box can work out by itself: sums, functions, number bases and units. Pure and
 * fast enough to run at every key; null for ordinary text.
 */
object QuickAnswer {
    fun of(query: String): Answer? {
        val text = query.trim()
        if (text.length !in 2..MAX_LENGTH || Calculator.isDate(text)) return null
        return bases(text) ?: Calculator.solve(text)?.let { number(it.value, it.expression) } ?: Units.convert(text) ?: formula(text)
    }

    internal fun number(value: BigDecimal, detail: String, unit: String = "") = Answer(Calculator.format(value) + unit, detail, plain(value))

    /** For pasting: no thousands marks, which other programs would read as decimals. */
    internal fun plain(value: BigDecimal): String {
        val small = value.setScale(DECIMALS, RoundingMode.HALF_UP)
        val shown = if (small.signum() == 0) value.round(MathContext(DECIMALS)) else small
        return (if (shown.signum() == 0) BigDecimal.ZERO else shown.stripTrailingZeros()).toPlainString().replace('.', ',')
    }

    // ---------------------------------------------------------- number bases

    private val BASED = Regex("(0x[0-9a-f]+|0b[01]+|0o[0-7]+|\\d+)(?:\\s*(?:to|in|->|→|=)?\\s*(hex|hexadecimal|on ?alt[ıi]l[ıi]k|bin|binary|ikilik|ikili|oct|octal|sekizlik|dec|decimal|onluk)(?:\\s+(?:taban|sistem)\\S*)?)?")

    private fun bases(text: String): Answer? {
        val match = BASED.matchEntire(text.lowercase()) ?: return null
        val (digits, target) = match.destructured
        if (target.isEmpty() && digits.all { it.isDigit() }) return null
        val value = integer(digits)
        if (value.bitLength() > 64) return null
        val shown = when (target.take(2)) {
            "he", "on" -> if (target.startsWith("onl")) value.toString() else "0x" + value.toString(16).uppercase()
            "bi", "ik" -> "0b" + value.toString(2)
            "oc", "se" -> "0o" + value.toString(8)
            else -> value.toString()
        }
        return Answer(shown, text, shown)
    }

    private fun integer(digits: String): BigInteger = when (digits.take(2)) {
        "0x" -> BigInteger(digits.drop(2), 16)
        "0b" -> BigInteger(digits.drop(2), 2)
        "0o" -> BigInteger(digits.drop(2), 8)
        else -> BigInteger(digits)
    }

    // -------------------------------------------------------------- formulas

    private fun formula(text: String): Answer? {
        val source = text.lowercase().replace("i̇", "i").replace('π', 'p').replace(Regex("(?<!\\p{L})pi(?!\\p{L})"), "p")
            .replace('×', '*').replace('÷', '/').replace('−', '-').replace("karekök", "sqrt").replace("karekok", "sqrt").replace('√', '#').replace("#", "sqrt ")
            .replace(Regex("(?<=\\d)\\.(?=\\d{3}(?!\\d))"), "").replace(Regex("(?<=\\d),(?=\\d)"), ".")
        val parser = Formula(source)
        val value = try {
            parser.run()
        } catch (e: IllegalStateException) {
            return null
        } catch (e: NumberFormatException) {
            return null
        }
        // A lone number or a lone "e" is somebody typing a name, not a sum.
        if (!parser.interesting || value.isNaN() || value.isInfinite()) return null
        // Doubles leave dust such as 6E-17 for cos(90).
        val exact = if (Math.abs(value) < 1e-12) BigDecimal.ZERO else BigDecimal(value).round(MathContext(13))
        return number(exact, if (parser.usesAngle) "$text (derece)" else text)
    }

    /** Doubles, because the functions need them; plain sums went to the exact [Calculator] before. */
    private class Formula(private val s: String) {
        private var i = 0
        private var depth = 0
        var interesting = false
            private set
        var usesAngle = false
            private set

        fun run(): Double {
            val v = sum()
            space()
            check(i == s.length)
            return v
        }

        private fun space() {
            while (i < s.length && s[i] == ' ') i++
        }

        private fun peek(): Char? {
            space()
            return s.getOrNull(i)
        }

        private fun sum(): Double {
            check(++depth < MAX_DEPTH)
            var v = product()
            while (peek() == '+' || peek() == '-') {
                interesting = true
                v = if (s[i++] == '+') v + product() else v - product()
            }
            depth--
            return v
        }

        private fun product(): Double {
            var v = signed()
            while (true) {
                val c = peek()
                v = when {
                    c == '*' -> { i++; interesting = true; v * signed() }
                    c == '/' -> { i++; interesting = true; v / signed() }
                    // "2pi", "3(4+1)"
                    c == 'p' || c == '(' -> v * power()
                    else -> return v
                }
            }
        }

        private fun signed(): Double {
            check(++depth < MAX_DEPTH)
            val v = if (peek() == '-') { i++; -signed() } else power()
            depth--
            return v
        }

        private fun power(): Double {
            var base = atom()
            while (peek() == '!') {
                i++
                interesting = true
                base = factorial(base)
            }
            if (peek() != '^') return base
            i++
            interesting = true
            return Math.pow(base, signed())
        }

        private fun atom(): Double {
            val c = peek() ?: error("eksik")
            if (c == '(') {
                i++
                val v = sum()
                check(peek() == ')')
                i++
                return v
            }
            NUMBER.matchAt(s, i)?.let {
                i = it.range.last + 1
                val t = it.value
                if (t.startsWith("0x") || t.startsWith("0b")) {
                    interesting = true
                    return integer(t).toDouble()
                }
                return t.toDouble()
            }
            val name = NAME.matchAt(s, i)?.value ?: error("beklenmeyen: $c")
            i += name.length
            if (name == "p") {
                interesting = true
                return Math.PI
            }
            if (name == "e") return Math.E
            val f = FUNCTIONS[name] ?: error("bilinmeyen: $name")
            interesting = true
            if (name in ANGLES) usesAngle = true
            return f(power())
        }

        private fun factorial(n: Double): Double {
            check(n >= 0 && n <= 170 && n == Math.floor(n))
            return (2..n.toInt()).fold(1.0) { a, b -> a * b }
        }
    }

    private val NUMBER = Regex("0x[0-9a-f]{1,15}|0b[01]{1,60}|\\d+(?:\\.\\d+)?(?:e[+-]?\\d{1,3})?")
    private val NAME = Regex("log2|[\\p{L}]+")
    private val ANGLES = setOf("sin", "cos", "tan", "asin", "acos", "atan")
    private val FUNCTIONS: Map<String, (Double) -> Double> = mapOf(
        "sin" to { x -> Math.sin(Math.toRadians(x)) },
        "cos" to { x -> Math.cos(Math.toRadians(x)) },
        "tan" to { x -> if (Math.abs(Math.cos(Math.toRadians(x))) < 1e-12) Double.NaN else Math.tan(Math.toRadians(x)) },
        "asin" to { x -> Math.toDegrees(Math.asin(x)) },
        "acos" to { x -> Math.toDegrees(Math.acos(x)) },
        "atan" to { x -> Math.toDegrees(Math.atan(x)) },
        "sqrt" to Math::sqrt, "cbrt" to Math::cbrt, "log" to Math::log10, "ln" to Math::log, "log2" to { x -> Math.log(x) / Math.log(2.0) },
        "exp" to Math::exp, "abs" to { x -> Math.abs(x) },
    )

    private const val MAX_LENGTH = 120
    private const val MAX_DEPTH = 60
    private const val DECIMALS = 10
}
