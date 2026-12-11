package com.hexbot.app.brain

import kotlin.math.roundToInt

/** Open-Meteo reports weather as WMO codes. This turns them into words, and builds the spoken forecast. */
object WeatherCodes {
    fun describe(code: Int): String = when (code) {
        0 -> "clear sky"
        1 -> "mostly clear"
        2 -> "partly cloudy"
        3 -> "overcast"
        45, 48 -> "foggy"
        51 -> "light drizzle"
        53 -> "drizzle"
        55 -> "heavy drizzle"
        56, 57 -> "freezing drizzle"
        61 -> "light rain"
        63 -> "rain"
        65 -> "heavy rain"
        66, 67 -> "freezing rain"
        71 -> "light snow"
        73 -> "snow"
        75 -> "heavy snow"
        77 -> "snow grains"
        80 -> "light rain showers"
        81 -> "rain showers"
        82 -> "violent rain showers"
        85, 86 -> "snow showers"
        95 -> "a thunderstorm"
        96, 99 -> "a thunderstorm with hail"
        else -> "unsettled weather"
    }
}

object WeatherText {
    private fun deg(v: Double) = "${v.roundToInt()} degrees"

    fun now(
        place: String, temp: Double, feels: Double, code: Int, humidity: Int, windKmh: Double,
        hi: Double, lo: Double, rainPct: Int,
    ): String {
        val sb = StringBuilder("Right now in $place it's ${deg(temp)} with ${WeatherCodes.describe(code)}")
        if (Math.abs(feels - temp) >= 2) sb.append(", feels like ${deg(feels)}")
        sb.append(". Today's high is ${deg(hi)} and the low is ${deg(lo)}")
        sb.append(", with a $rainPct percent chance of rain.")
        sb.append(" Humidity is $humidity percent")
        if (windKmh >= 20) sb.append(" and it's windy, ${windKmh.roundToInt()} kilometres per hour")
        sb.append(".")
        return sb.toString()
    }

    fun tomorrow(place: String, code: Int, hi: Double, lo: Double, rainPct: Int): String =
        "Tomorrow in $place: ${WeatherCodes.describe(code)}, between ${lo.roundToInt()} and ${deg(hi)}, " +
            "with a $rainPct percent chance of rain."
}
