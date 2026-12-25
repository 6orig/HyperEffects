package com.hypereffects.app.core

import com.hypereffects.app.render.Control
import com.hypereffects.app.render.Island
import com.hypereffects.app.render.IslandData
import com.hypereffects.app.render.Values
import org.json.JSONArray
import org.json.JSONObject
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The island's settings, kept as one piece of text among the others, and the looks the user saved. */
object IslandStore {
    private var text: String? = null
    private var ready = Island.controls.empty()

    var values: Values
        get() {
            val now = Prefs.island
            if (now != text) { ready = read(now); text = now }
            return ready
        }
        set(v) { Prefs.island = write(v) }

    fun set(c: Control, x: Any) { values = values.with(c.key, x) }

    fun write(v: Values): String = if (v.map.isEmpty()) "" else JSONObject().apply { v.map.toSortedMap().forEach { (k, x) -> put(k, if (x is Float) x.toDouble() else x) } }.toString()

    /** Anything unknown or out of range falls back to something valid. */
    fun read(s: String): Values = runCatching { read(JSONObject(s)) }.getOrDefault(Island.controls.empty())

    private fun read(o: JSONObject): Values = o.keys().asSequence().fold(Island.controls.empty()) { v, k -> v.with(k, o.get(k)) }

    fun share(v: Values): String = JSONObject().put("app", "HyperEffects").put("island", 1).put("v", JSONObject(write(v).ifEmpty { "{}" })).toString()

    /** Reads a shared island, or null if [s] isn't one. */
    fun shared(s: String): Values? = runCatching { JSONObject(s.trim()).takeIf { it.optString("app") == "HyperEffects" && it.has("island") }?.let { read(it.getJSONObject("v")) } }.getOrNull()

    val saved: List<Island.Ready>
        get() = runCatching { JSONArray(Prefs.islandSaved).let { a -> (0 until a.length()).map { i -> a.getJSONObject(i).let { Island.Ready(it.getString("name"), read(it.getJSONObject("v"))) } } } }.getOrDefault(emptyList())

    fun keep(all: List<Island.Ready>) {
        Prefs.islandSaved = JSONArray(all.map { JSONObject().put("name", it.name).put("v", JSONObject(write(it.v).ifEmpty { "{}" })) }).toString()
    }

    /** What the island says for these readings. [status] replaces the charging speed, for example when the charger is pulled out. */
    fun data(info: BatteryInfo, status: String? = null, powerLog: List<Float> = emptyList(), ampsLog: List<Float> = emptyList(), voltsLog: List<Float> = emptyList(), tempsLog: List<Float> = emptyList(), levelsLog: List<Float> = emptyList()): IslandData {
        val now = Date()
        val m = (info.etaMs / 60_000).toInt()
        return IslandData(
            level = info.level, status = status ?: info.speedLabel, watts = info.watts, amps = info.amps, volts = info.volts, temp = info.tempC,
            eta = when {
                info.etaMs <= 0 || info.full -> ""
                m < 1 -> "Almost full"
                m < 60 -> "$m min"
                else -> "${m / 60} h ${m % 60} min"
            },
            plug = info.plugName,
            clock = when (Prefs.clockStyle) {
                "12" -> SimpleDateFormat("h:mm", Locale.getDefault()).format(now)
                "24" -> SimpleDateFormat("HH:mm", Locale.getDefault()).format(now)
                else -> DateFormat.getTimeInstance(DateFormat.SHORT).format(now)
            },
            date = SimpleDateFormat("EEE d MMM", Locale.getDefault()).format(now),
            powerLog = powerLog, ampsLog = ampsLog, voltsLog = voltsLog, tempsLog = tempsLog, levelsLog = levelsLog,
        )
    }

    /** Made-up charging readings with the phone's own battery level, for trying the island without a charger. */
    fun sample(level: Int): IslandData = data(
        BatteryInfo(level = level, plugged = 1, charging = true, tempC = 31.5f, volts = 4.28f, amps = 4.3f, etaMs = (100 - level).coerceAtLeast(1) * 70_000L),
        powerLog = List(24) { 16 + 2.4f * kotlin.math.sin(it * .6f) + it * .1f },
        ampsLog = List(24) { 3.6f + .5f * kotlin.math.sin(it * .4f) },
        voltsLog = List(24) { 4.1f + .12f * kotlin.math.sin(it * .3f) },
        tempsLog = List(24) { 30 + 1.6f * kotlin.math.sin(it * .2f) },
        levelsLog = List(24) { (level - 24 + it).coerceIn(0, 100).toFloat() },
    )
}
