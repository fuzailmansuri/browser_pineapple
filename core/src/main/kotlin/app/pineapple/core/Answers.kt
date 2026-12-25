package app.pineapple.core

import java.math.BigDecimal
import java.math.MathContext
import kotlin.math.pow

/** Sums and unit conversions worked out on the phone while someone types. Null whenever it might be a phone number, a date or an address. */
object Answers {
    fun of(input: String): String? {
        if (input.length > 80) return null
        // Digits of any script, and the signs people really type.
        val text = input.map { c -> if (c.isDigit()) Character.digit(c, 10).digitToChar() else when (c) { '×' -> '*'; '÷' -> '/'; '−' -> '-'; '٫' -> '.'; else -> c } }.joinToString("").trim().lowercase()
        if (text.none { it.isDigit() }) return null
        return Units.convert(text) ?: sum(text)
    }

    private fun sum(text: String): String? {
        val asked = text.endsWith('=')
        val body = text.removeSuffix("=").trim().replace(Regex("(?<=%) *of (?=[\\d(.])"), "*")
        if (body.any { it !in "0123456789.,+-*/^%() " }) return null
        // 10/2 may be a date and 022-2345 a phone number, so these need spaces or a closing equals sign.
        if (!asked && ' ' !in body && body.none { it in "+*^%(" }) return null
        // A leading plus with nothing else to work out is a phone number.
        if (body.startsWith('+')) return null
        val sum = Sum(body)
        val value = sum.whole() ?: return null
        return if (sum.steps == 0) null else show(value, 12)
    }

    internal fun show(value: Double, digits: Int): String? {
        if (value.isNaN() || value.isInfinite() || value != 0.0 && (kotlin.math.abs(value) >= 1e15 || kotlin.math.abs(value) < 1e-9)) return null
        return BigDecimal(value).round(MathContext(digits)).stripTrailingZeros().toPlainString()
    }

    /** 1,500 and 12,34,567 group thousands and lakhs; 1,5 is one and a half. */
    internal fun number(text: String): Double? = when {
        ',' !in text -> text.takeIf { it.any(Char::isDigit) }?.toDoubleOrNull()
        Regex("\\d{1,3}(,\\d{2,3})*,\\d{3}(\\.\\d*)?").matches(text) -> text.replace(",", "").toDoubleOrNull()
        Regex("\\d+,\\d+").matches(text) -> text.replace(',', '.').toDoubleOrNull()
        else -> null
    }

    /** Left to right with the usual precedence. Any mistake in the text gives null. */
    private class Sum(private val s: String) {
        private var i = 0
        private var deep = 0
        var steps = 0

        fun whole(): Double? = plus()?.takeIf { gap(); i == s.length }

        private fun gap() { while (i < s.length && s[i] == ' ') i++ }
        private fun eat(c: Char): Boolean { gap(); return (i < s.length && s[i] == c).also { if (it) i++ } }

        private fun plus(): Double? {
            var a = times() ?: return null
            while (true) {
                val sign = if (eat('+')) 1 else if (eat('-')) -1 else return a
                val from = i
                val b = times() ?: return null
                steps++
                // 500 + 10% means ten percent of the 500.
                a += sign * if (Regex(" *[\\d.,]+ *% *").matches(s.substring(from, i))) a * b else b
            }
        }

        private fun times(): Double? {
            var a = power() ?: return null
            while (true) {
                if (eat('*')) a *= power() ?: return null
                else if (eat('/')) { val b = power() ?: return null; if (b == 0.0) return null; a /= b }
                else return a
                steps++
            }
        }

        private fun power(): Double? {
            if (eat('-')) return power()?.let { -it }
            val a = one() ?: return null
            if (!eat('^')) return a
            steps++
            return power()?.let { a.pow(it) }
        }

        private fun one(): Double? {
            val a = if (eat('(')) { if (++deep > 20) return null; plus()?.takeIf { eat(')') }.also { deep-- } } else {
                gap()
                val from = i
                while (i < s.length && (s[i].isDigit() || s[i] == '.' || s[i] == ',')) i++
                number(s.substring(from, i))
            } ?: return null
            return if (eat('%')) { a / 100 } else a
        }
    }

    private object Units {
        private class Unit(val kind: String, val size: Double, val name: String)
        private val all = HashMap<String, Unit>()
        private fun unit(kind: String, size: Double, name: String, vararg words: String) { val u = Unit(kind, size, name); (words.toList() + name.lowercase()).forEach { all[it] = u } }

        init {
            unit("length", 0.001, "mm", "millimeter", "millimeters", "millimetre", "millimetres"); unit("length", 0.01, "cm", "centimeter", "centimeters", "centimetre", "centimetres")
            unit("length", 1.0, "m", "meter", "meters", "metre", "metres"); unit("length", 1000.0, "km", "kms", "kilometer", "kilometers", "kilometre", "kilometres")
            unit("length", 0.0254, "inches", "in", "inch", "\""); unit("length", 0.3048, "feet", "ft", "foot", "'"); unit("length", 0.9144, "yards", "yd", "yard"); unit("length", 1609.344, "miles", "mi", "mile")
            unit("weight", 0.001, "mg", "milligram", "milligrams"); unit("weight", 1.0, "g", "gram", "grams", "gm", "gms"); unit("weight", 1000.0, "kg", "kgs", "kilo", "kilos", "kilogram", "kilograms"); unit("weight", 1e6, "tonnes", "t", "tonne")
            unit("weight", 28.349523125, "oz", "ounce", "ounces"); unit("weight", 453.59237, "lb", "lbs", "pound", "pounds"); unit("weight", 6350.29318, "stone")
            unit("volume", 0.001, "ml", "milliliter", "milliliters", "millilitre", "millilitres"); unit("volume", 1.0, "liters", "l", "liter", "litre", "litres")
            unit("volume", 3.785411784, "US gallons", "gal", "gallon", "gallons"); unit("volume", 0.2365882365, "US cups", "cup", "cups"); unit("volume", 0.01478676478125, "US tbsp", "tbsp", "tablespoon", "tablespoons"); unit("volume", 0.00492892159375, "US tsp", "tsp", "teaspoon", "teaspoons")
            unit("speed", 1 / 3.6, "km/h", "kmh", "kph", "kmph"); unit("speed", 0.44704, "mph"); unit("speed", 1.0, "m/s"); unit("speed", 0.5144444444444445, "knots", "knot", "kn")
            unit("area", 1.0, "m²", "sqm", "sq m", "m2"); unit("area", 0.09290304, "ft²", "sqft", "sq ft", "ft2"); unit("area", 4046.8564224, "acres", "acre"); unit("area", 10000.0, "hectares", "ha", "hectare"); unit("area", 1e6, "km²", "sqkm", "sq km", "km2")
            unit("time", 1.0, "seconds", "s", "sec", "secs", "second"); unit("time", 60.0, "minutes", "min", "mins", "minute"); unit("time", 3600.0, "hours", "h", "hr", "hrs", "hour"); unit("time", 86400.0, "days", "day"); unit("time", 604800.0, "weeks", "week")
            unit("data", 1e3, "KB"); unit("data", 1e6, "MB"); unit("data", 1e9, "GB"); unit("data", 1e12, "TB"); unit("data", 1048576.0, "MiB"); unit("data", 1073741824.0, "GiB")
            unit("count", 1e3, "thousand"); unit("count", 1e5, "lakh", "lakhs", "lac"); unit("count", 1e6, "million"); unit("count", 1e7, "crore", "crores", "cr"); unit("count", 1e9, "billion")
            unit("heat", 1.0, "°C", "c", "celsius"); unit("heat", 1.0, "°F", "f", "fahrenheit"); unit("heat", 1.0, "K", "kelvin")
        }

        private val asked = Regex("(-?[\\d.,]+) *(\\D+?) +(?:to|in|as) +(\\D+)")

        fun convert(text: String): String? {
            val (n, from, to) = asked.matchEntire(text)?.destructured ?: return null
            val a = all[from.trim()] ?: return null
            val b = all[to.trim()] ?: return null
            if (a.kind != b.kind || a === b) return null
            val minus = n.startsWith('-')
            if (minus && a.kind != "heat") return null
            val value = (number(n.removePrefix("-")) ?: return null) * if (minus) -1 else 1
            val out = if (a.kind == "heat") heat(value, a.name, b.name) ?: return null else value * a.size / b.size
            return show(out, 7)?.let { "$it ${b.name}" }
        }

        private fun heat(v: Double, from: String, to: String): Double? {
            val c = when (from) { "°F" -> (v - 32) / 1.8; "K" -> v - 273.15; else -> v }
            if (c < -273.15 - 1e-9) return null
            return when (to) { "°F" -> c * 1.8 + 32; "K" -> c + 273.15; else -> c }
        }
    }
}
