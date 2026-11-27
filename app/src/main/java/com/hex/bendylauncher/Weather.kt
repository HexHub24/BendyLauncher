package com.hex.bendylauncher

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class WeatherInfo(
    val temp: Int,
    val unit: String,
    val summary: String,
    val place: String,
)

/**
 * Current weather from Open-Meteo (free, no API key).
 * Location comes from a city the user typed, or falls back to an IP-based guess.
 */
object Weather {

    private class Place(val lat: Double, val lon: Double, val name: String, val country: String)

    private fun get(url: String): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 8000
        conn.readTimeout = 8000
        try {
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun geocode(query: String): Place? {
        val url = "https://geocoding-api.open-meteo.com/v1/search?count=1&language=en&format=json&name=" +
            URLEncoder.encode(query, "UTF-8")
        val first = JSONObject(get(url)).optJSONArray("results")?.optJSONObject(0) ?: return null
        return Place(
            first.getDouble("latitude"),
            first.getDouble("longitude"),
            first.optString("name"),
            first.optString("country_code"),
        )
    }

    private fun locateByIp(): Place? {
        val json = JSONObject(get("https://get.geojs.io/v1/ip/geo.json"))
        return Place(
            json.getString("latitude").toDouble(),
            json.getString("longitude").toDouble(),
            json.optString("city"),
            json.optString("country_code"),
        )
    }

    /** Blocking network call: run on a background thread. Returns null if anything fails. */
    fun fetch(city: String): WeatherInfo? {
        try {
            val place = (if (city.isNotBlank()) geocode(city) else null) ?: locateByIp() ?: return null
            val fahrenheit = place.country == "US"
            val unit = if (fahrenheit) "fahrenheit" else "celsius"
            val url = "https://api.open-meteo.com/v1/forecast?latitude=${place.lat}&longitude=${place.lon}" +
                "&current=temperature_2m,weather_code&temperature_unit=$unit"
            val current = JSONObject(get(url)).getJSONObject("current")
            return WeatherInfo(
                temp = Math.round(current.getDouble("temperature_2m")).toInt(),
                unit = if (fahrenheit) "°F" else "°C",
                summary = describe(current.getInt("weather_code")),
                place = place.name,
            )
        } catch (e: Exception) {
            return null
        }
    }

    private fun describe(code: Int): String = when (code) {
        0 -> "Clear"
        1 -> "Mostly clear"
        2 -> "Partly cloudy"
        3 -> "Overcast"
        45, 48 -> "Fog"
        in 51..57 -> "Drizzle"
        in 61..67 -> "Rain"
        in 71..77 -> "Snow"
        in 80..82 -> "Showers"
        85, 86 -> "Snow showers"
        in 95..99 -> "Thunderstorm"
        else -> "Weather"
    }
}
