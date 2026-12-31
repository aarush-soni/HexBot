package com.hexbot.app.brain

import java.math.BigDecimal
import java.math.RoundingMode

/** Spoken maths ("12 times 8", "15 percent of 2400", "square root of 81") and unit conversion. Pure Kotlin. */
object Calc {
    private val SMALL = mapOf(
        "zero" to 0, "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6, "seven" to 7, "eight" to 8,
        "nine" to 9, "ten" to 10, "eleven" to 11, "twelve" to 12, "thirteen" to 13, "fourteen" to 14, "fifteen" to 15,
        "sixteen" to 16, "seventeen" to 17, "eighteen" to 18, "nineteen" to 19, "twenty" to 20, "thirty" to 30, "forty" to 40,
        "fifty" to 50, "sixty" to 60, "seventy" to 70, "eighty" to 80, "ninety" to 90, "hundred" to 100, "thousand" to 1000,
    )

    private fun prepare(text: String): String {
        var s = " " + text.lowercase().replace(",", "").replace("%", " percent ").replace("×", "*").replace("÷", "/") + " "
        s = s.replace(Regex("(\\d+(?:\\.\\d+)?)\\s*percent of\\s*"), "($1/100)*")
        s = s.replace(Regex("\\bsquare root of\\b"), " sqrt ")
        s = s.replace(Regex("\\b(?:multiplied by|times|into)\\b"), " * ")
        s = s.replace(Regex("(?<=\\d)\\s*x\\s*(?=\\d)"), " * ")
        s = s.replace(Regex("\\b(?:divided by|over)\\b"), " / ")
        s = s.replace(Regex("\\b(?:to the power of|raised to)\\b"), " ^ ")
        s = s.replace(Regex("\\bsquared\\b"), " ^ 2 ").replace(Regex("\\bcubed\\b"), " ^ 3 ")
        s = s.replace(Regex("\\bplus\\b"), " + ").replace(Regex("\\b(?:minus|less)\\b"), " - ")
        s = s.replace(Regex("\\b(?:equals|equal to|is)\\b"), " ")
        for ((w, n) in SMALL) s = s.replace(Regex("\\b$w\\b"), " $n ")
        return s.replace("?", " ").replace("=", " ").trim()
    }

    private class P(val s: String) {
        var i = 0
        fun ws() { while (i < s.length && s[i] == ' ') i++ }
        fun peek(): Char? { ws(); return s.getOrNull(i) }

        fun expr(): Double {
            var v = term()
            while (true) {
                when (peek()) {
                    '+' -> { i++; v += term() }
                    '-' -> { i++; v -= term() }
                    else -> return v
                }
            }
        }

        fun term(): Double {
            var v = pow()
            while (true) {
                when (peek()) {
                    '*' -> { i++; v *= pow() }
                    '/' -> { i++; val d = pow(); if (d == 0.0) throw ArithmeticException(); v /= d }
                    else -> return v
                }
            }
        }

        fun pow(): Double {
            val b = unary()
            if (peek() == '^') { i++; return Math.pow(b, pow()) }
            return b
        }

        fun unary(): Double {
            if (peek() == '-') { i++; return -unary() }
            if (peek() == '+') { i++; return unary() }
            return primary()
        }

        fun primary(): Double {
            ws()
            if (s.startsWith("sqrt", i)) {
                i += 4
                val v = unary()
                if (v < 0) throw ArithmeticException()
                return Math.sqrt(v)
            }
            if (peek() == '(') {
                i++
                val v = expr()
                if (peek() != ')') throw IllegalArgumentException()
                i++
                return v
            }
            val st = i
            while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
            if (st == i) throw IllegalArgumentException()
            return s.substring(st, i).toDouble()
        }
    }

    /** The value of a spoken sum, or null if the text isn't a sum. Needs at least one operator. */
    fun eval(text: String): Double? {
        val s = prepare(text)
        if (s.isEmpty() || !s.any { it.isDigit() }) return null
        if (!s.any { it in "+-*/^" } && !s.contains("sqrt")) return null
        return try {
            val p = P(s)
            val v = p.expr()
            p.ws()
            if (p.i != s.length || v.isNaN() || v.isInfinite() || Math.abs(v) > 1e15) null else v
        } catch (e: Exception) {
            null
        }
    }

    fun format(v: Double, places: Int = 6): String =
        BigDecimal(v).setScale(places, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

    // ------------------------------------------------------------------ units

    private class U(val cat: String, val factor: Double, val name: String)

    private val UNITS: Map<String, U> = buildMap {
        fun add(cat: String, factor: Double, name: String, vararg aliases: String) {
            val u = U(cat, factor, name)
            put(name, u)
            aliases.forEach { put(it, u) }
        }
        add("len", 0.001, "millimetres", "mm", "millimeter", "millimeters", "millimetre")
        add("len", 0.01, "centimetres", "cm", "centimeter", "centimeters", "centimetre")
        add("len", 1.0, "metres", "m", "meter", "meters", "metre")
        add("len", 1000.0, "kilometres", "km", "kms", "kilometer", "kilometers", "kilometre")
        add("len", 0.0254, "inches", "inch", "inches")
        add("len", 0.3048, "feet", "foot", "ft")
        add("len", 0.9144, "yards", "yard", "yd")
        add("len", 1609.344, "miles", "mile", "mi")
        add("mass", 0.001, "milligrams", "mg", "milligram")
        add("mass", 1.0, "grams", "g", "gram", "gm")
        add("mass", 1000.0, "kilograms", "kg", "kgs", "kilogram", "kilo", "kilos")
        add("mass", 453.59237, "pounds", "pound", "lb", "lbs")
        add("mass", 28.349523125, "ounces", "ounce", "oz")
        add("mass", 1_000_000.0, "tonnes", "tonne", "ton", "tons")
        add("vol", 0.001, "millilitres", "ml", "milliliter", "milliliters", "millilitre")
        add("vol", 1.0, "litres", "l", "liter", "liters", "litre")
        add("vol", 3.785411784, "gallons", "gallon")
        add("vol", 0.2365882365, "cups", "cup")
        add("data", 1.0, "bytes", "byte")
        add("data", 1024.0, "kilobytes", "kb", "kilobyte")
        add("data", 1024.0 * 1024, "megabytes", "mb", "megabyte")
        add("data", 1024.0 * 1024 * 1024, "gigabytes", "gb", "gigabyte")
        add("temp", 0.0, "degrees Celsius", "c", "celsius", "centigrade")
        add("temp", 1.0, "degrees Fahrenheit", "f", "fahrenheit")
        add("temp", 2.0, "kelvin", "k")
    }

    private fun unit(word: String): U? =
        UNITS[word.lowercase().replace("degrees", "").replace("degree", "").replace("°", "").trim()]

    /** "10 km in miles" -> "10 km is 6.2137 miles". Null if either unit is unknown or they don't match. */
    fun convert(value: Double, fromWord: String, toWord: String): String? {
        val a = unit(fromWord) ?: return null
        val b = unit(toWord) ?: return null
        if (a.cat != b.cat) return null
        val out = if (a.cat == "temp") {
            val c = when (a.factor) { 0.0 -> value; 1.0 -> (value - 32) * 5 / 9; else -> value - 273.15 }
            when (b.factor) { 0.0 -> c; 1.0 -> c * 9 / 5 + 32; else -> c + 273.15 }
        } else {
            value * a.factor / b.factor
        }
        return "${format(value, 4)} ${a.name} is ${format(out, 4)} ${b.name}"
    }
}
