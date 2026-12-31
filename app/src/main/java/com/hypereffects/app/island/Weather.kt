package com.hypereffects.app.island

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.text.format.DateFormat
import com.hypereffects.app.core.AppLog
import com.hypereffects.app.core.Prefs
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class RainAhead(val startsAt: Long, val peakMm: Float, val bars: List<Float>) {
    val strength get() = when {
        peakMm < .6f -> "Light"
        peakMm < 2f -> "Moderate"
        else -> "Heavy"
    }
}

/** Asks Open-Meteo about the next hours at the chosen town. Only the town's coordinates are sent. */
class Weather(private val app: Context) {
    private val main = Handler(Looper.getMainLooper())
    private var told = 0L
    private var lastPlace = ""

    private val check = object : Runnable {
        override fun run() {
            fetch()
            main.postDelayed(this, 30 * 60_000L)
        }
    }

    fun start() {
        lastPlace = Prefs.islandPlace
        main.postDelayed(check, 4000)
    }

    fun stop() = main.removeCallbacks(check)

    fun settingsChanged() {
        if (Prefs.islandPlace == lastPlace) return
        lastPlace = Prefs.islandPlace
        told = 0
        main.removeCallbacks(check)
        main.post(check)
    }

    private fun fetch() {
        val lat = Prefs.islandLat.toDoubleOrNull() ?: return
        val lon = Prefs.islandLon.toDoubleOrNull() ?: return
        val place = Prefs.islandPlace
        if (Kind.RAIN.id in Prefs.islandOff) return
        worker.execute {
            val rain = runCatching {
                parse(get("https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&minutely_15=precipitation&forecast_minutely_15=24&timeformat=unixtime"), System.currentTimeMillis())
            }.onFailure { AppLog.w("island", "Weather check failed: ${it.message}") }.getOrNull()
            main.post {
                if (rain == null) {
                    Island.remove(Kind.RAIN.id)
                    return@post
                }
                // Say it once for each spell of rain.
                if (System.currentTimeMillis() < told) return@post
                told = rain.startsAt + 3 * 60 * 60_000L
                Island.post(event(app, rain, place))
            }
        }
    }

    companion object {
        private val worker = Executors.newSingleThreadExecutor()

        fun event(context: Context, rain: RainAhead, place: String): IslandEvent {
            val at = DateFormat.getTimeFormat(context).format(Date(rain.startsAt))
            val mins = ((rain.startsAt - System.currentTimeMillis()) / 60_000).toInt()
            return IslandEvent(
                Kind.RAIN, "Rain is coming", "${rain.strength} rain at $at in $place · up to %.1f mm".format(rain.peakMm),
                trailing = if (mins <= 1) "Now" else "$mins min", bars = rain.bars,
            )
        }

        /** The first quarter hour with rain within the next two hours, or null. */
        fun parse(json: String, now: Long): RainAhead? {
            val m = JSONObject(json).getJSONObject("minutely_15")
            val times = m.getJSONArray("time")
            val mm = m.getJSONArray("precipitation")
            val ahead = (0 until times.length()).map { times.getLong(it) * 1000 to mm.optDouble(it, 0.0).toFloat() }
                .filter { it.first + 15 * 60_000 > now }
            val first = ahead.take(8).firstOrNull { it.second >= .1f } ?: return null
            val bars = ahead.take(12).map { it.second }
            return RainAhead(maxOf(first.first, now), bars.max(), bars)
        }

        private fun get(url: String): String {
            val c = URL(url).openConnection() as HttpURLConnection
            c.connectTimeout = 10_000
            c.readTimeout = 10_000
            return try {
                c.inputStream.use { it.readBytes().decodeToString() }
            } finally {
                c.disconnect()
            }
        }

        /** Looks a town up by name and saves it. The answer arrives on the main thread. */
        fun find(name: String, done: (String?) -> Unit) {
            worker.execute {
                val hit = runCatching {
                    val q = URLEncoder.encode(name.trim(), "UTF-8")
                    JSONObject(get("https://geocoding-api.open-meteo.com/v1/search?count=1&language=${Locale.getDefault().language}&name=$q"))
                        .getJSONArray("results").getJSONObject(0)
                }.getOrNull()
                Handler(Looper.getMainLooper()).post {
                    if (hit == null) done(null) else {
                        val place = listOf(hit.getString("name"), hit.optString("country")).filter { it.isNotEmpty() }.joinToString(", ")
                        Prefs.islandLat = hit.getDouble("latitude").toString()
                        Prefs.islandLon = hit.getDouble("longitude").toString()
                        Prefs.islandPlace = place
                        done(place)
                    }
                }
            }
        }
    }
}
