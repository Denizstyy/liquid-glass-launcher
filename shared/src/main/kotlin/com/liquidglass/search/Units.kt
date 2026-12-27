package com.liquidglass.search

import com.liquidglass.tini.Calculator
import java.math.BigDecimal
import java.math.MathContext

/** "50 km in miles", "10 kilo kaç pound", "100 f to c". */
object Units {
    private enum class Kind { LENGTH, MASS, TEMPERATURE, VOLUME, AREA, SPEED, DATA, TIME, ENERGY, POWER, PRESSURE }

    /** One [symbol] is [factor] of its kind's base unit, after adding [offset] (temperatures). */
    private class Unit(val kind: Kind, val symbol: String, factor: String, val offset: BigDecimal = BigDecimal.ZERO) {
        val factor = BigDecimal(factor)
    }

    private val byName = HashMap<String, Unit>()

    private fun unit(kind: Kind, symbol: String, factor: String, names: String, offset: String = "0") {
        val unit = Unit(kind, symbol, factor, BigDecimal(offset))
        for (name in names.split(',')) check(byName.put(name, unit) == null) { name }
    }

    init {
        with(Kind.LENGTH) {
            unit(this, "mm", "0.001", "mm,milimetre,millimeter,millimeters")
            unit(this, "cm", "0.01", "cm,santim,santimetre,centimeter,centimeters")
            unit(this, "m", "1", "m,metre,meter,meters")
            unit(this, "km", "1000", "km,kilometre,kilometer,kilometers")
            unit(this, "inç", "0.0254", "in,inch,inches,inç,inc,\"")
            unit(this, "ft", "0.3048", "ft,feet,foot,ayak,fit")
            unit(this, "yd", "0.9144", "yd,yard,yards,yarda")
            unit(this, "mil", "1609.344", "mi,mil,mile,miles")
            unit(this, "deniz mili", "1852", "nmi,deniz mili,nautical mile,nautical miles")
        }
        with(Kind.MASS) {
            unit(this, "mg", "0.000001", "mg,miligram")
            unit(this, "g", "0.001", "g,gr,gram,grams")
            unit(this, "kg", "1", "kg,kilo,kilogram,kilograms")
            unit(this, "t", "1000", "t,ton,tonne,tonnes")
            unit(this, "lb", "0.45359237", "lb,lbs,libre,pound,pounds,paund")
            unit(this, "oz", "0.028349523125", "oz,ons,ounce,ounces")
        }
        with(Kind.TEMPERATURE) {
            unit(this, "°C", "1", "c,°c,santigrat,celsius,derece", "273.15")
            unit(this, "°F", "0.55555555555555555555555555555556", "f,°f,fahrenhayt,fahrenheit", "459.67")
            unit(this, "K", "1", "k,kelvin")
        }
        with(Kind.VOLUME) {
            unit(this, "ml", "0.001", "ml,mililitre,milliliter")
            unit(this, "cl", "0.01", "cl,santilitre")
            unit(this, "l", "1", "l,lt,litre,liter,liters")
            unit(this, "m³", "1000", "m³,m3,metreküp,metrekup")
            unit(this, "galon", "3.785411784", "gal,galon,gallon,gallons")
            unit(this, "fl oz", "0.0295735295625", "fl oz,sıvı ons")
        }
        with(Kind.AREA) {
            unit(this, "cm²", "0.0001", "cm²,cm2,santimetrekare")
            unit(this, "m²", "1", "m²,m2,metrekare")
            unit(this, "km²", "1000000", "km²,km2,kilometrekare")
            unit(this, "dönüm", "1000", "dönüm,donum,dekar")
            unit(this, "ha", "10000", "ha,hektar,hectare,hectares")
            unit(this, "akre", "4046.8564224", "akre,acre,acres")
            unit(this, "ft²", "0.09290304", "ft²,ft2,sqft")
        }
        with(Kind.SPEED) {
            unit(this, "m/sn", "1", "m/s,m/sn")
            unit(this, "km/sa", "0.27777777777777777777777777777778", "km/h,km/sa,kmh,kph")
            unit(this, "mph", "0.44704", "mph,mil/sa")
            unit(this, "knot", "0.51444444444444444444444444444444", "knot,knots,kn")
        }
        with(Kind.DATA) {
            unit(this, "bit", "0.125", "bit,bits")
            unit(this, "B", "1", "b,bayt,byte,bytes")
            for ((i, p) in listOf("k", "m", "g", "t", "p").withIndex()) {
                unit(this, p.uppercase() + "B", "1" + "000".repeat(i + 1), "${p}b")
                unit(this, p.uppercase() + "iB", BigDecimal(1024).pow(i + 1).toPlainString(), "${p}ib")
            }
        }
        with(Kind.TIME) {
            unit(this, "ms", "0.001", "ms,milisaniye")
            unit(this, "sn", "1", "s,sn,saniye,sec,second,seconds")
            unit(this, "dk", "60", "dk,dakika,min,minute,minutes")
            unit(this, "saat", "3600", "sa,saat,h,hour,hours")
            unit(this, "gün", "86400", "gün,gun,day,days")
            unit(this, "hafta", "604800", "hafta,week,weeks")
            unit(this, "yıl", "31536000", "yıl,yil,sene,year,years")
        }
        with(Kind.ENERGY) {
            unit(this, "J", "1", "j,jul,joule,joules")
            unit(this, "kJ", "1000", "kj,kilojul")
            unit(this, "cal", "4.184", "cal,kalori")
            unit(this, "kcal", "4184", "kcal,kilokalori")
            unit(this, "Wh", "3600", "wh")
            unit(this, "kWh", "3600000", "kwh,kilovatsaat")
        }
        with(Kind.POWER) {
            unit(this, "W", "1", "w,watt,vat")
            unit(this, "kW", "1000", "kw,kilowatt,kilovat")
            unit(this, "bg", "735.49875", "bg,beygir")
            unit(this, "hp", "745.69987158227", "hp,horsepower")
        }
        with(Kind.PRESSURE) {
            unit(this, "Pa", "1", "pa,paskal,pascal")
            unit(this, "kPa", "1000", "kpa")
            unit(this, "bar", "100000", "bar,bars")
            unit(this, "psi", "6894.757293168", "psi")
            unit(this, "atm", "101325", "atm,atmosfer")
        }
    }

    fun convert(text: String): Answer? {
        val question = Question.parse(text, ::find) ?: return null
        val (amount, from, to) = question
        if (from.kind != to.kind || from === to) return null
        if (from.kind != Kind.TEMPERATURE && amount.signum() < 0) return null
        val value = amount.add(from.offset).multiply(from.factor).divide(to.factor, MathContext(24)).subtract(to.offset)
        if (from.kind == Kind.TEMPERATURE && amount.add(from.offset).signum() < 0) return null
        // Fahrenheit's 5/9 never ends, so its last digits are dropped.
        return QuickAnswer.number(value.round(MathContext(14)), "${Calculator.format(amount)} ${from.symbol}", " ${to.symbol}")
    }

    private fun find(name: String): Unit? = byName[name]
}

/** "<number> <from> [to|in|kaç] <to> [eder]", shared by units and money. */
internal data class Question<T>(val amount: BigDecimal, val from: T, val to: T) {
    companion object {
        private val NUMBER = Regex("([-−]?\\d[\\d.]*(?:,\\d+)?)\\s*(.*)")
        private val BETWEEN = setOf("to", "in", "kaç", "kac", "->", "→", "=", "as", "olarak")
        private val AFTER = Regex("\\s*(?:\\?|=|eder|yapar|(?<=\\s)kaç|(?<=\\s)kac)+\\s*$")
        private val ENDING = Regex("(?:'\\p{L}+|d[ıiuü]r|t[ıiuü]r|y[aeıi]|[aeıiuü])$")

        fun number(raw: String): BigDecimal? = raw.replace('−', '-').replace(Regex("(?<=\\d)\\.(?=\\d{3}(\\D|$))"), "").replace(',', '.').toBigDecimalOrNull()

        /** [text] without a leading amount and closing words, with the amount. */
        fun split(text: String): Pair<BigDecimal, String>? {
            val match = NUMBER.matchEntire(text.trim().lowercase(com.liquidglass.tini.Words.TR)) ?: return null
            return (number(match.groupValues[1].trimEnd('.')) ?: return null) to match.groupValues[2]
        }

        fun <T> parse(text: String, find: (String) -> T?): Question<T>? {
            val (amount, rest) = split(text) ?: return null
            for (tail in listOf(rest, AFTER.replace(rest, "")).distinct()) {
                val words = tail.split(' ').filter { it.isNotEmpty() }
                for (cut in 1 until words.size) {
                    val from = name(words.subList(0, cut), find) ?: continue
                    val target = words.subList(cut, words.size)
                    // "10 in in cm": a word between the two units may itself be a unit.
                    val to = (if (target.size > 1 && target[0] in BETWEEN) name(target.drop(1), find) else null) ?: name(target, find) ?: continue
                    return Question(amount, from, to)
                }
            }
            return null
        }

        /** With or without the endings Turkish puts on it: "tl'ye", "dakikadır", "pounda". */
        fun <T> name(words: List<String>, find: (String) -> T?): T? {
            var name = words.joinToString(" ")
            while (true) {
                find(name)?.let { return it }
                val shorter = ENDING.replace(name, "")
                if (shorter == name || shorter.length < 2) return null
                name = shorter
            }
        }
    }
}
