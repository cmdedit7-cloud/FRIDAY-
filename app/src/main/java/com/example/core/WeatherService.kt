package com.example.core

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import androidx.core.content.ContextCompat
import com.example.data.CommandOutcome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Fetches real live weather via Open-Meteo (free, zero API key required).
 */
class WeatherService(private val context: Context) {

    private val cityPattern = Regex(
        """(?:weather|mausam|temperature|temp)\s+(?:in|of|at|for|ka|ki|mein|me)\s+([a-zA-Z\s]{2,32})""",
        RegexOption.IGNORE_CASE
    )
    private val prefixCityPattern = Regex(
        """^([a-zA-Z\s]{2,26})\s+(?:ka\s+)?(?:aaj\s+ka\s+)?(?:weather|mausam|temp|temperature)""",
        RegexOption.IGNORE_CASE
    )

    fun isWeatherQuery(raw: String): Boolean {
        val lower = raw.lowercase(Locale.US)
        return listOf(
            "weather", "mausam", "मौसम", "temperature", "temp ", "barish", "rain today",
            "raining", "forecast", "clima", "météo", "wetter"
        ).any { it in lower } || lower.trim() in setOf("temp", "weather", "mausam")
    }

    suspend fun getLiveWeather(rawQuery: String): CommandOutcome.Handled = withContext(Dispatchers.IO) {
        try {
            val requestedCity = extractCityName(rawQuery)
            val useHinglish = rawQuery.lowercase(Locale.US).let {
                "aaj" in it || "mausam" in it || "batao" in it || "kaisa" in it || "hai" in it
            }

            val coords: Triple<Double, Double, String>? = when {
                requestedCity != null -> geocodeCity(requestedCity)
                else -> getDeviceCoarseLocation() ?: fetchApproxIpLocation()
            }

            if (coords == null) {
                return@withContext CommandOutcome.Handled(
                    reply = if (useHinglish) {
                        "Location nahi mili. City ka naam bolke puchho, jaise Delhi ka weather batao."
                    } else {
                        "I need location access or a city name—try saying \"weather in Delhi\"."
                    },
                    actionLabel = "WEATHER",
                    succeeded = false,
                    detail = "No location"
                )
            }

            val (lat, lon, label) = coords
            val url = String.format(
                Locale.US,
                "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f&current=temperature_2m,relative_humidity_2m,apparent_temperature,weather_code,wind_speed_10m&timezone=auto",
                lat,
                lon
            )
            val body = httpGet(url) ?: return@withContext CommandOutcome.Handled(
                reply = if (useHinglish) {
                    "Weather server se connect nahi ho paya. Internet check karke dobara try karo."
                } else {
                    "Couldn't reach the weather service right now. Check your connection."
                },
                actionLabel = "WEATHER",
                succeeded = false,
                detail = "Network error"
            )

            val current = JSONObject(body).getJSONObject("current")
            val tempC = current.optDouble("temperature_2m", 0.0).roundToInt()
            val feelsC = current.optDouble("apparent_temperature", tempC.toDouble()).roundToInt()
            val humidity = current.optInt("relative_humidity_2m", 0)
            val wind = current.optDouble("wind_speed_10m", 0.0).roundToInt()
            val code = current.optInt("weather_code", 0)
            val condition = describeWeatherCode(code, useHinglish)

            val reply = if (useHinglish) {
                "$label mein abhi $tempC°C hai ($condition). Feels like $feelsC°C, humidity $humidity% aur hawa $wind km/h chal rahi hai."
            } else {
                "$label right now is $tempC°C with $condition. Feels like $feelsC°C, humidity $humidity%, wind $wind km/h."
            }

            CommandOutcome.Handled(
                reply = reply,
                actionLabel = "WEATHER · $tempC°C",
                succeeded = true,
                detail = "$label · $condition"
            )
        } catch (e: Exception) {
            CommandOutcome.Handled(
                reply = "Could not load live weather: ${e.localizedMessage ?: "error"}.",
                actionLabel = "WEATHER",
                succeeded = false,
                detail = "Error"
            )
        }
    }

    private fun extractCityName(raw: String): String? {
        val cleaned = raw
            .replace(Regex("""\b(friday|firday|jarvis|hey|ok|aaj|ka|ki|batao|tell|me|today|todays|today's|now|what|is|the|how)\b""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        cityPattern.find(raw)?.groupValues?.getOrNull(1)?.trim()?.takeIf {
            it.length >= 2 && it.lowercase(Locale.US) !in setOf("aaj", "today", "now", "here", "batao")
        }?.let { return it }

        prefixCityPattern.find(cleaned)?.groupValues?.getOrNull(1)?.trim()?.takeIf {
            it.length >= 2 && it.lowercase(Locale.US) !in setOf("aaj", "today", "now", "here", "batao", "show", "check")
        }?.let { return it }

        return null
    }

    private fun geocodeCity(city: String): Triple<Double, Double, String>? {
        val encoded = URLEncoder.encode(city, "UTF-8")
        val body = httpGet("https://geocoding-api.open-meteo.com/v1/search?name=$encoded&count=1&language=en&format=json")
            ?: return null
        val results = JSONObject(body).optJSONArray("results") ?: return null
        if (results.length() == 0) return null
        val first = results.getJSONObject(0)
        return Triple(
            first.getDouble("latitude"),
            first.getDouble("longitude"),
            first.optString("name", city)
        )
    }

    @SuppressLint("MissingPermission")
    private fun getDeviceCoarseLocation(): Triple<Double, Double, String>? {
        val hasCoarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasCoarse) return null

        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        val best: Location? = listOf(
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER,
            LocationManager.GPS_PROVIDER
        ).mapNotNull { provider ->
            try {
                lm.getLastKnownLocation(provider)
            } catch (_: Exception) {
                null
            }
        }.maxByOrNull { it.time }

        return best?.let { Triple(it.latitude, it.longitude, "Your area") }
    }

    private fun fetchApproxIpLocation(): Triple<Double, Double, String>? {
        val body = httpGet("https://ipwho.is/") ?: return null
        val obj = JSONObject(body)
        if (!obj.optBoolean("success", false)) return null
        val lat = obj.optDouble("latitude", Double.NaN)
        val lon = obj.optDouble("longitude", Double.NaN)
        val city = obj.optString("city", "Your area").ifBlank { "Your area" }
        return if (lat.isNaN() || lon.isNaN()) null else Triple(lat, lon, city)
    }

    private fun httpGet(urlStr: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5000
                readTimeout = 5000
                setRequestProperty("Accept", "application/json")
            }
            if (conn.responseCode in 200..299) {
                conn.inputStream.bufferedReader().use { it.readText() }
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun describeWeatherCode(code: Int, hinglish: Boolean): String {
        return when (code) {
            0 -> if (hinglish) "saaf aasmaan" else "clear skies"
            1, 2 -> if (hinglish) "halke baadal" else "partly cloudy"
            3 -> if (hinglish) "baadal chhaye hue" else "overcast"
            45, 48 -> if (hinglish) "kohra" else "foggy"
            51, 53, 55 -> if (hinglish) "halki boonda-baandi" else "light drizzle"
            61, 63, 65 -> if (hinglish) "barish" else "rain"
            71, 73, 75 -> if (hinglish) "barf-bari" else "snow"
            80, 81, 82 -> if (hinglish) "tez barish showers" else "rain showers"
            95, 96, 99 -> if (hinglish) "aandhi aur bijli" else "thunderstorm"
            else -> if (hinglish) "normal mausam" else "variable conditions"
        }
    }
}
