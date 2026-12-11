package com.hexbot.app.brain

import org.json.JSONObject
import java.net.URLEncoder

/** Weather from Open-Meteo (free, no API key). */
object WeatherService {
    data class Spot(val label: String, val lat: Double, val lon: Double)

    /** Finds a place by name. Tries shorter versions ("mumbai maharashtra" -> "mumbai") if needed. */
    fun geocode(place: String): Spot? {
        val words = place.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        var n = words.size
        while (n >= 1 && n >= words.size - 2) {
            val q = URLEncoder.encode(words.take(n).joinToString(" "), "UTF-8")
            val j = JSONObject(Net.get("https://geocoding-api.open-meteo.com/v1/search?name=$q&count=1&language=en&format=json"))
            val arr = j.optJSONArray("results")
            if (arr != null && arr.length() > 0) {
                val r = arr.getJSONObject(0)
                val country = r.optString("country")
                val name = r.getString("name")
                return Spot(if (country.isNotBlank()) "$name, $country" else name, r.getDouble("latitude"), r.getDouble("longitude"))
            }
            n--
        }
        return null
    }

    fun forecast(spot: Spot, tomorrow: Boolean): String {
        val url = "https://api.open-meteo.com/v1/forecast?latitude=${spot.lat}&longitude=${spot.lon}" +
            "&current=temperature_2m,relative_humidity_2m,apparent_temperature,weather_code,wind_speed_10m" +
            "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max" +
            "&timezone=auto&forecast_days=2"
        val j = JSONObject(Net.get(url))
        val daily = j.getJSONObject("daily")
        fun d(key: String, day: Int) = daily.getJSONArray(key).optDouble(day, 0.0)
        fun rain(day: Int) = daily.getJSONArray("precipitation_probability_max").optInt(day, 0)

        if (tomorrow) {
            return WeatherText.tomorrow(
                spot.label, d("weather_code", 1).toInt(), d("temperature_2m_max", 1), d("temperature_2m_min", 1), rain(1),
            )
        }
        val cur = j.getJSONObject("current")
        return WeatherText.now(
            spot.label,
            cur.getDouble("temperature_2m"),
            cur.optDouble("apparent_temperature", cur.getDouble("temperature_2m")),
            cur.getInt("weather_code"),
            cur.optInt("relative_humidity_2m", 0),
            cur.optDouble("wind_speed_10m", 0.0),
            d("temperature_2m_max", 0),
            d("temperature_2m_min", 0),
            rain(0),
        )
    }
}
