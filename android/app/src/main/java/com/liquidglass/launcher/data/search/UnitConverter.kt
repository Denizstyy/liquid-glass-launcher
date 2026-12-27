package com.liquidglass.launcher.data.search

import com.liquidglass.launcher.data.apps.AppSearchEngine
import java.math.BigDecimal
import java.math.MathContext
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/** "5 km kaç mil", "10 inç", "100 f to c", "0xff": converted on the phone, nothing is looked up. Pure. */
object UnitConverter {

    /** [names] are written without Turkish accents, the way [AppSearchEngine.normalize] leaves them. */
    private class Unit(val kind: String, val symbol: String, val toBase: Double, names: String, val offset: Double = 0.0) {
        val names = names.split(',')
    }

    private val UNITS = listOf(
        Unit("length", "mm", 0.001, "mm,milimetre"),
        Unit("length", "cm", 0.01, "cm,santim,santimetre"),
        Unit("length", "m", 1.0, "m,metre"),
        Unit("length", "km", 1000.0, "km,kilometre"),
        Unit("length", "inç", 0.0254, "inc,in,inch,\""),
        Unit("length", "fit", 0.3048, "fit,ft,feet,foot,ayak"),
        Unit("length", "yarda", 0.9144, "yarda,yd,yard"),
        Unit("length", "mil", 1609.344, "mil,mi,mile,miles"),
        Unit("length", "deniz mili", 1852.0, "deniz mili,nmi"),
        Unit("mass", "mg", 1e-6, "mg,miligram"),
        Unit("mass", "g", 0.001, "g,gr,gram"),
        Unit("mass", "kg", 1.0, "kg,kilo,kilogram"),
        Unit("mass", "ton", 1000.0, "ton,t"),
        Unit("mass", "ons", 0.028349523125, "ons,oz,ounce"),
        Unit("mass", "libre", 0.45359237, "libre,lb,lbs,pound,pounds"),
        Unit("volume", "ml", 0.001, "ml,mililitre,cc"),
        Unit("volume", "cl", 0.01, "cl,santilitre"),
        Unit("volume", "L", 1.0, "l,lt,litre"),
        Unit("volume", "m³", 1000.0, "m3,m³,metrekup"),
        Unit("volume", "galon", 3.785411784, "galon,gal,gallon"),
        Unit("area", "m²", 1.0, "m2,m²,metrekare"),
        Unit("area", "km²", 1e6, "km2,km²,kilometrekare"),
        Unit("area", "dönüm", 1000.0, "donum"),
        Unit("area", "hektar", 10_000.0, "hektar,ha"),
        Unit("area", "ft²", 0.09290304, "ft2,ft²"),
        Unit("speed", "km/sa", 1 / 3.6, "km/sa,km/h,kmh"),
        Unit("speed", "m/sn", 1.0, "m/sn,m/s"),
        Unit("speed", "mil/sa", 0.44704, "mil/sa,mph"),
        Unit("speed", "knot", 1852 / 3600.0, "knot,kn"),
        Unit("temperature", "°C", 1.0, "c,°c,santigrat,celsius,derece"),
        Unit("temperature", "°F", 5 / 9.0, "f,°f,fahrenhayt,fahrenheit", offset = -32.0),
        Unit("temperature", "K", 1.0, "k,kelvin", offset = -273.15),
        Unit("data", "B", 1.0, "b,bayt,byte"),
        Unit("data", "KB", 1024.0, "kb,kilobayt"),
        Unit("data", "MB", 1024.0 * 1024, "mb,megabayt"),
        Unit("data", "GB", 1024.0 * 1024 * 1024, "gb,gigabayt"),
        Unit("data", "TB", 1024.0 * 1024 * 1024 * 1024, "tb,terabayt"),
        Unit("time", "sn", 1.0, "sn,saniye"),
        Unit("time", "dakika", 60.0, "dk,dakika"),
        Unit("time", "saat", 3600.0, "sa,saat"),
        Unit("time", "gün", 86_400.0, "gun"),
        Unit("time", "hafta", 604_800.0, "hafta"),
    )
    private val BY_NAME = UNITS.flatMap { unit -> unit.names.map { it to unit } }.toMap()

    /** What someone here wants to know when only the foreign unit is typed. */
    private val HOME_UNIT = mapOf(
        "inç" to "cm", "fit" to "m", "yarda" to "m", "mil" to "km", "deniz mili" to "km", "ons" to "g", "libre" to "kg",
        "galon" to "l", "ft²" to "m2", "mil/sa" to "km/sa", "knot" to "km/sa", "°F" to "c",
    )

    private val ALTERNATIVES = BY_NAME.keys.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) }
    private val QUESTION = Regex(
        "(-?\\d+(?:\\.\\d+)?)\\s*($ALTERNATIVES)(?:'[a-z]+)?(?:\\s*(?:=|→|->|\\s)\\s*(?:kac |to |in |icin )?\\s*($ALTERNATIVES))?" +
            "(?: eder| yapar| olarak)?\\s*[?=]*",
    )
    private val HEX = Regex("0x([0-9a-f]{1,15})")
    private val BINARY = Regex("0b([01]{1,62})")
    private val TO_BASE = Regex("(\\d{1,18}) (?:to |kac )?(hex|onaltilik|binary|ikilik)")

    fun answer(text: String): SearchAnswer? {
        if (text.length > MAX_LENGTH || text.none { it.isDigit() }) return null
        val t = AppSearchEngine.normalize(text).replace('’', '\'').replace(Regex("\\s+"), " ")
        return bases(t) ?: units(t)
    }

    private fun bases(t: String): SearchAnswer? {
        HEX.matchEntire(t)?.let { return SearchAnswer("0x${it.groupValues[1].uppercase(Locale.ROOT)}", it.groupValues[1].toLong(16).toString()) }
        BINARY.matchEntire(t)?.let { return SearchAnswer("0b${it.groupValues[1]}", it.groupValues[1].toLong(2).toString()) }
        val (number, base) = TO_BASE.matchEntire(t)?.destructured ?: return null
        val hex = base == "hex" || base == "onaltilik"
        val value = number.toLong()
        return SearchAnswer(
            "$number, ${if (hex) "onaltılık" else "ikilik"}",
            if (hex) "0x" + value.toString(16).uppercase(Locale.ROOT) else "0b" + value.toString(2),
        )
    }

    private fun units(t: String): SearchAnswer? {
        // Turkish numbers: a comma is the decimal mark, a dot groups thousands.
        val plain = t.replace(Regex("(?<=\\d)\\.(?=\\d{3}(\\D|$))"), "").replace(Regex("(?<=\\d),(?=\\d)"), ".")
        val (number, fromName, toName) = QUESTION.matchEntire(plain)?.destructured ?: return null
        val from = BY_NAME.getValue(fromName)
        val to = BY_NAME[toName.ifEmpty { HOME_UNIT[from.symbol] ?: return null }] ?: return null
        if (from.kind != to.kind || from === to) return null
        val value = number.toDoubleOrNull() ?: return null
        val base = (value + from.offset) * from.toBase
        val result = base / to.toBase - to.offset
        return SearchAnswer("${format(value)} ${from.symbol}", "${format(result)} ${to.symbol}")
    }

    private fun format(value: Double): String {
        val rounded = BigDecimal(value).round(MathContext(7))
        val symbols = DecimalFormatSymbols(Locale.forLanguageTag("tr-TR"))
        val size = rounded.abs().toDouble()
        val pattern = if (size != 0.0 && (size >= 1e15 || size < 1e-6)) "0.######E0" else "#,##0.##########"
        return DecimalFormat(pattern, symbols).format(rounded)
    }

    private const val MAX_LENGTH = 60
}
