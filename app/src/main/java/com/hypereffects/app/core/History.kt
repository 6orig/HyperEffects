package com.hypereffects.app.core

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class ChargeSession(
    val start: Long,
    val startLevel: Int,
    val end: Long = 0,
    val endLevel: Int = -1,
    val type: String = "",
    val maxTemp: Float = 0f,
    val outcome: String = "",
) {
    val durationMin get() = if (end > start) ((end - start) / 60_000).toInt() else 0
}

object History {
    val sessions = MutableStateFlow<List<ChargeSession>>(emptyList())
    private var file: File? = null

    fun init(context: Context) {
        file = File(context.filesDir, "history.json")
        sessions.value = runCatching {
            val a = JSONArray(file!!.readText())
            (0 until a.length()).map { i ->
                a.getJSONObject(i).run {
                    ChargeSession(getLong("s"), getInt("sl"), optLong("e"), optInt("el", -1), optString("t"), optDouble("m", 0.0).toFloat(), optString("o"))
                }
            }
        }.getOrDefault(emptyList())
    }

    @Synchronized
    fun begin(info: BatteryInfo, outcome: String) =
        store(listOf(ChargeSession(System.currentTimeMillis(), info.level, type = info.plugName, maxTemp = info.tempC, outcome = outcome)) + sessions.value)

    @Synchronized
    fun update(temp: Float) {
        val s = sessions.value.firstOrNull() ?: return
        if (s.end == 0L && temp > s.maxTemp) store(listOf(s.copy(maxTemp = temp)) + sessions.value.drop(1))
    }

    @Synchronized
    fun finish(level: Int) {
        val s = sessions.value.firstOrNull() ?: return
        if (s.end == 0L) store(listOf(s.copy(end = System.currentTimeMillis(), endLevel = level)) + sessions.value.drop(1))
    }

    @Synchronized
    fun clear() = store(emptyList())

    private fun store(list: List<ChargeSession>) {
        val kept = list.take(150)
        sessions.value = kept
        runCatching {
            file?.writeText(JSONArray(kept.map {
                JSONObject().put("s", it.start).put("sl", it.startLevel).put("e", it.end).put("el", it.endLevel)
                    .put("t", it.type).put("m", it.maxTemp.toDouble()).put("o", it.outcome)
            }).toString())
        }
    }
}
