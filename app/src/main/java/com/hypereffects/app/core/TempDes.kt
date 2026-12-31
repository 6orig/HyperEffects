package com.hypereffects.app.core

import org.json.JSONArray
import org.json.JSONObject

enum class TempMode { COLD, HOT }
enum class TempEdge(val label: String) { NONE("None"), FROST("Frost"), ICICLES("Icicles"), ICE("Ice block"), CRACKS("Cracks"), FLAMES("Flames"), WAVES("Heat waves"), GLOW("Pulse glow") }
enum class TempBits(val label: String) { NONE("None"), SNOW("Snow"), CRYSTALS("Crystals"), SHARDS("Ice shards"), BUBBLES("Bubbles"), DROPS("Drops"), EMBERS("Embers"), SPARKS("Sparks"), SMOKE("Steam"), STARS("Stars") }
enum class TempCentre(val label: String) { NONE("None"), SNOWFLAKE("Snowflake"), CUBE("Ice cube"), THERMOMETER("Thermometer"), FLAME("Flame"), SUN("Sun"), RING("Ring") }

/** One freezing or overheating screen. Colours are ARGB. */
data class TempDesign(
    val id: String,
    val name: String,
    val mode: TempMode,
    val edge: TempEdge,
    val bits: TempBits,
    val centre: TempCentre,
    val main: Int,
    val accent: Int,
    val back: Int,
    val amount: Float = 1f,
    val speed: Float = 1f,
    val size: Float = 1f,
    val dim: Float = .55f,
    val message: String = "",
) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("name", name).put("mode", mode.name).put("edge", edge.name)
        .put("bits", bits.name).put("centre", centre.name).put("main", main).put("accent", accent).put("back", back)
        .put("amount", amount.toDouble()).put("speed", speed.toDouble()).put("size", size.toDouble()).put("dim", dim.toDouble())
        .put("message", message)

    companion object {
        fun fromJson(o: JSONObject) = TempDesign(
            o.getString("id"), o.getString("name"), TempMode.valueOf(o.getString("mode")), TempEdge.valueOf(o.getString("edge")),
            TempBits.valueOf(o.getString("bits")), TempCentre.valueOf(o.getString("centre")), o.getInt("main"), o.getInt("accent"), o.getInt("back"),
            o.optDouble("amount", 1.0).toFloat(), o.optDouble("speed", 1.0).toFloat(), o.optDouble("size", 1.0).toFloat(),
            o.optDouble("dim", .55).toFloat(), o.optString("message"),
        )
    }
}

object TempDesigns {
    private class Tone(val name: String, val main: Long, val accent: Long, val back: Long)
    private class Shape(val name: String, val edge: TempEdge, val bits: TempBits, val centre: TempCentre)

    private val coldTones = listOf(
        Tone("Arctic", 0xFFBFE9FF, 0xFF4FB8FF, 0xFF04182E), Tone("Glacier", 0xFFD9FFFB, 0xFF35D6C8, 0xFF02211F),
        Tone("Midnight", 0xFFC9D4FF, 0xFF6C7BFF, 0xFF0A0B2A), Tone("Aurora", 0xFFB8FFD9, 0xFF8A6CFF, 0xFF06141F),
        Tone("Pure", 0xFFFFFFFF, 0xFF9FC4DD, 0xFF101820),
    )
    private val coldShapes = listOf(
        Shape("Freeze", TempEdge.FROST, TempBits.SNOW, TempCentre.SNOWFLAKE),
        Shape("Icicles", TempEdge.ICICLES, TempBits.DROPS, TempCentre.THERMOMETER),
        Shape("Ice Age", TempEdge.ICE, TempBits.SHARDS, TempCentre.CUBE),
        Shape("Cracked Ice", TempEdge.CRACKS, TempBits.CRYSTALS, TempCentre.RING),
        Shape("Blizzard", TempEdge.FROST, TempBits.CRYSTALS, TempCentre.NONE),
        Shape("Deep Sea", TempEdge.GLOW, TempBits.BUBBLES, TempCentre.THERMOMETER),
    )
    private val hotTones = listOf(
        Tone("Inferno", 0xFFFFB13D, 0xFFFF3B1F, 0xFF230500), Tone("Lava", 0xFFFF7A1A, 0xFFC80F2E, 0xFF1C0004),
        Tone("Solar", 0xFFFFF07A, 0xFFFF9500, 0xFF241300), Tone("Plasma", 0xFFFF8AD8, 0xFFFF2D6F, 0xFF21001A),
        Tone("Blue Fire", 0xFFA8F0FF, 0xFF2F6BFF, 0xFF000A26),
    )
    private val hotShapes = listOf(
        Shape("Burn", TempEdge.FLAMES, TempBits.EMBERS, TempCentre.FLAME),
        Shape("Heatwave", TempEdge.WAVES, TempBits.SMOKE, TempCentre.SUN),
        Shape("Meltdown", TempEdge.CRACKS, TempBits.SPARKS, TempCentre.THERMOMETER),
        Shape("Boiling", TempEdge.GLOW, TempBits.BUBBLES, TempCentre.THERMOMETER),
        Shape("Wildfire", TempEdge.FLAMES, TempBits.SPARKS, TempCentre.NONE),
        Shape("Reactor", TempEdge.GLOW, TempBits.EMBERS, TempCentre.RING),
    )

    private fun build(mode: TempMode, shapes: List<Shape>, tones: List<Tone>) = shapes.flatMapIndexed { s, shape ->
        tones.mapIndexed { t, tone ->
            TempDesign(
                "${mode.name.lowercase()}_${s}_$t", "${tone.name} ${shape.name}", mode, shape.edge, shape.bits, shape.centre,
                tone.main.toInt(), tone.accent.toInt(), tone.back.toInt(),
            )
        }
    }

    /** 30 cold and 30 hot. */
    val presets: List<TempDesign> = build(TempMode.COLD, coldShapes, coldTones) + build(TempMode.HOT, hotShapes, hotTones)

    /** Colours offered in build mode. */
    val swatches: List<Int> = (coldTones + hotTones).flatMap { listOf(it.main, it.accent, it.back) }.map { it.toInt() }.distinct()

    fun custom(json: String): List<TempDesign> = runCatching {
        val a = JSONArray(json)
        (0 until a.length()).mapNotNull { runCatching { TempDesign.fromJson(a.getJSONObject(it)) }.getOrNull() }
    }.getOrDefault(emptyList())

    fun encode(list: List<TempDesign>): String = JSONArray().apply { list.forEach { put(it.toJson()) } }.toString()

    /** The design with this id, or the first preset of the mode if it was deleted. */
    fun find(id: String, mode: TempMode, custom: String): TempDesign =
        (presets + custom(custom)).firstOrNull { it.id == id && it.mode == mode } ?: presets.first { it.mode == mode }
}

/** Decides when to play: once each time the temperature leaves the comfortable range. */
class TempWatch {
    private val fired = mutableSetOf<TempMode>()
    private val lastAt = mutableMapOf<TempMode, Long>()

    fun check(tempC: Float, coldAt: Int?, hotAt: Int?, nowMs: Long, gapMs: Long): TempMode? {
        // It has to come back a little way before it can fire again, so a reading on the line doesn't repeat.
        if (coldAt == null || tempC > coldAt + 1.5f) fired -= TempMode.COLD
        if (hotAt == null || tempC < hotAt - 1.5f) fired -= TempMode.HOT
        val mode = when {
            coldAt != null && tempC <= coldAt -> TempMode.COLD
            hotAt != null && tempC >= hotAt -> TempMode.HOT
            else -> return null
        }
        if (mode in fired) return null
        lastAt[mode]?.let { if (nowMs - it < gapMs) return null }
        fired += mode
        lastAt[mode] = nowMs
        return mode
    }
}
