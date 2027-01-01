package com.hypereffects.app.island

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Everything the island can show. [priority] decides which one wins; ties go to the newest.
 * [accent] is ARGB.
 */
enum class Kind(val label: String, val group: String, val priority: Int, val glyph: Glyph, val accent: Long) {
    CALL("Incoming call", "Phone", 100, Glyph.PHONE, 0xFF34C759),
    ALARM("Alarm ringing", "Clock", 95, Glyph.BELL, 0xFFFF9F0A),
    BATTERY_HOT("Battery too hot", "Power", 90, Glyph.THERMO, 0xFFFF453A),
    BATTERY_COLD("Battery too cold", "Power", 88, Glyph.THERMO, 0xFF64D2FF),
    BATTERY_10("Battery very low", "Power", 87, Glyph.BATTERY, 0xFFFF453A),
    BATTERY_20("Battery low", "Power", 70, Glyph.BATTERY, 0xFFFF9F0A),
    CHARGING("Charger connected", "Power", 75, Glyph.BOLT, 0xFF30D158),
    FAST_CHARGING("Fast charging", "Power", 76, Glyph.BOLT, 0xFF30D158),
    SLOW_CHARGING("Slow charging", "Power", 55, Glyph.BOLT, 0xFFFF9F0A),
    UNPLUGGED("Charger removed", "Power", 60, Glyph.PLUG, 0xFF8E8E93),
    FULL("Battery full", "Power", 72, Glyph.BATTERY, 0xFF30D158),
    CHARGE_80("Reached 80%", "Power", 56, Glyph.BATTERY, 0xFF30D158),
    CHARGE_50("Reached 50%", "Power", 40, Glyph.BATTERY, 0xFF30D158),
    SAVER_ON("Battery saver on", "Power", 45, Glyph.LEAF, 0xFFFFD60A),
    SAVER_OFF("Battery saver off", "Power", 30, Glyph.LEAF, 0xFF8E8E93),
    TIMER("Timer", "Clock", 80, Glyph.CLOCK, 0xFFFF9F0A),
    STOPWATCH("Stopwatch", "Clock", 78, Glyph.STOPWATCH, 0xFFFF9F0A),
    ALARM_SET("Next alarm changed", "Clock", 35, Glyph.BELL, 0xFFFF9F0A),
    HOUR("Every hour", "Clock", 15, Glyph.CLOCK, 0xFF0A84FF),
    NEW_DAY("A new day", "Clock", 14, Glyph.CALENDAR, 0xFFFF453A),
    TIME_ZONE("Time zone changed", "Clock", 34, Glyph.GLOBE, 0xFF0A84FF),
    NOTIFICATION("Notification", "Notifications", 50, Glyph.BELL, 0xFF0A84FF),
    MESSAGE("Message", "Notifications", 58, Glyph.CHAT, 0xFF30D158),
    EMAIL("Email", "Notifications", 48, Glyph.MAIL, 0xFF0A84FF),
    REMINDER("Reminder or event", "Notifications", 62, Glyph.CALENDAR, 0xFFFF9F0A),
    NAVIGATION("Directions", "Notifications", 82, Glyph.ARROW, 0xFF0A84FF),
    PROGRESS("Download or upload", "Notifications", 46, Glyph.DOWNLOAD, 0xFF64D2FF),
    ONGOING_CALL("Call in progress", "Phone", 85, Glyph.PHONE, 0xFF30D158),
    MUSIC("Music", "Media", 65, Glyph.NOTE, 0xFFFF375F),
    VOLUME("Volume", "Media", 52, Glyph.SPEAKER, 0xFFFFFFFF),
    HEADPHONES("Headphones connected", "Devices", 66, Glyph.HEADPHONES, 0xFF0A84FF),
    BLUETOOTH("Bluetooth audio connected", "Devices", 66, Glyph.HEADPHONES, 0xFF0A84FF),
    AUDIO_GONE("Headphones removed", "Devices", 42, Glyph.HEADPHONES, 0xFF8E8E93),
    TORCH_ON("Torch on", "Devices", 53, Glyph.TORCH, 0xFFFFD60A),
    TORCH_OFF("Torch off", "Devices", 32, Glyph.TORCH, 0xFF8E8E93),
    RING("Ringer on", "Sound", 54, Glyph.BELL, 0xFFFFFFFF),
    VIBRATE("Vibrate", "Sound", 54, Glyph.VIBRATE, 0xFFBF5AF2),
    SILENT("Silent", "Sound", 54, Glyph.MUTE, 0xFFFF453A),
    DND_ON("Do not disturb on", "Sound", 54, Glyph.MOON, 0xFF5E5CE6),
    DND_OFF("Do not disturb off", "Sound", 33, Glyph.MOON, 0xFF8E8E93),
    WIFI("Wi-Fi connected", "Network", 36, Glyph.WIFI, 0xFF0A84FF),
    MOBILE("Using mobile data", "Network", 37, Glyph.GLOBE, 0xFF30D158),
    OFFLINE("No internet", "Network", 57, Glyph.WIFI, 0xFFFF453A),
    VPN("VPN connected", "Network", 38, Glyph.LOCK, 0xFF64D2FF),
    AIRPLANE_ON("Airplane mode on", "Network", 59, Glyph.PLANE, 0xFFFF9F0A),
    AIRPLANE_OFF("Airplane mode off", "Network", 34, Glyph.PLANE, 0xFF8E8E93),
    UNLOCK("Phone unlocked", "Phone", 12, Glyph.LOCK, 0xFF30D158),
    APP_ADDED("App installed", "Phone", 41, Glyph.DOWNLOAD, 0xFF30D158),
    APP_REMOVED("App removed", "Phone", 31, Glyph.MUTE, 0xFF8E8E93),
    RAIN("Rain is coming", "Weather", 73, Glyph.RAIN, 0xFF64D2FF);

    val id get() = name.lowercase()
}

enum class Glyph { PHONE, BELL, THERMO, BATTERY, BOLT, PLUG, LEAF, CLOCK, STOPWATCH, CALENDAR, GLOBE, CHAT, MAIL, ARROW, DOWNLOAD, NOTE, SPEAKER, HEADPHONES, TORCH, VIBRATE, MUTE, MOON, WIFI, LOCK, PLANE, RAIN, PLAY, PAUSE, NEXT, PREVIOUS }

class IslandAction(val label: String, val glyph: Glyph? = null, val keepOpen: Boolean = false, val run: () -> Unit)

/** A clock shown live. [at] is the wall time it ends (counting down) or started (counting up). */
class LiveTime(val at: Long, val countDown: Boolean, val frozenMs: Long? = null) {
    fun millis(now: Long) = frozenMs ?: max(0L, if (countDown) at - now else now - at)
}

fun clockText(ms: Long): String {
    val s = (abs(ms) + 999) / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

data class IslandEvent(
    val kind: Kind,
    val title: String,
    val text: String = "",
    val key: String = kind.id,
    val trailing: String = "",
    /** Stays until removed. Otherwise it leaves after a few seconds. */
    val ongoing: Boolean = false,
    val time: LiveTime? = null,
    /** 0 to 1 for battery, volume, downloads and song position. */
    val level: Float? = null,
    val actions: List<IslandAction> = emptyList(),
    val icon: Bitmap? = null,
    val art: Bitmap? = null,
    val accent: Int = kind.accent.toInt(),
    /** Rain per quarter hour in millimetres. */
    val bars: List<Float> = emptyList(),
    val playing: Boolean = false,
    /** Length of a song in milliseconds. */
    val length: Long = 0,
    /** Jumps to this fraction of the length. */
    val seek: ((Float) -> Unit)? = null,
    val open: (() -> Unit)? = null,
)

/** What is showing and what is waiting. Pure logic: the caller supplies the time. */
class IslandQueue {
    private class Item(var event: IslandEvent, var until: Long, var order: Long)

    private val items = linkedMapOf<String, Item>()
    private var counter = 0L
    private var pinned: String? = null
    private val unseen = linkedSetOf<String>()

    fun post(e: IslandEvent, now: Long, showMs: Long) {
        val old = items[e.key]
        val until = if (e.ongoing) Long.MAX_VALUE else now + showMs
        // An update to something ongoing keeps its place; anything new goes to the front of its priority.
        items[e.key] = Item(e, until, if (old != null && e.ongoing) old.order else ++counter)
        if (e.kind.group == "Notifications" && !e.ongoing) unseen += e.key
    }

    fun remove(key: String) {
        items.remove(key)
        unseen.remove(key)
        if (pinned == key) pinned = null
    }

    fun clear() {
        items.clear()
        unseen.clear()
        pinned = null
    }

    fun all(now: Long): List<IslandEvent> {
        items.entries.removeAll { it.value.until <= now }
        if (pinned !in items) pinned = null
        return items.values
            .sortedWith(compareBy<Item> { it.event.key != pinned }.thenByDescending { it.event.kind.priority >= 90 }.thenBy { it.event.ongoing }.thenByDescending { it.event.kind.priority }.thenByDescending { it.order })
            .map { it.event }
    }

    fun top(now: Long): IslandEvent? = all(now).firstOrNull()

    /** Brings the next one to the front. */
    fun cycle(now: Long) {
        val list = all(now)
        if (list.size > 1) pinned = list[1].key
    }

    /** Milliseconds until something expires, or null if nothing will. */
    fun nextChange(now: Long): Long? = items.values.filter { it.until != Long.MAX_VALUE }.minOfOrNull { it.until - now }?.coerceAtLeast(0)

    val badge get() = unseen.size
    fun seen() = unseen.clear()
}

/** A damped spring. [ratio] below 1 overshoots. */
class Spring(var value: Float, var stiffness: Float = 420f, var ratio: Float = .72f) {
    var target = value
    var velocity = 0f

    fun step(seconds: Float) {
        // Small fixed steps stay stable when a frame is late.
        var left = seconds.coerceAtMost(.064f)
        val damping = 2 * ratio * kotlin.math.sqrt(stiffness)
        while (left > 0) {
            val dt = minOf(left, .004f)
            velocity += (stiffness * (target - value) - damping * velocity) * dt
            value += velocity * dt
            left -= dt
        }
        if (settled) snap()
    }

    val settled get() = abs(target - value) < .3f && abs(velocity) < 4f

    fun snap() {
        value = target
        velocity = 0f
    }
}

/** The most used strong colour among ARGB pixels, lifted so it shows against black. */
fun dominantColour(pixels: IntArray, fallback: Int): Int {
    val weight = HashMap<Int, Float>()
    val sum = HashMap<Int, FloatArray>()
    for (p in pixels) {
        if (p ushr 24 < 128) continue
        val r = p shr 16 and 255
        val g = p shr 8 and 255
        val b = p and 255
        val hi = maxOf(r, g, b)
        val lo = minOf(r, g, b)
        // Black, white and grey are the frame around a picture more often than its colour.
        if (hi < 48 || hi - lo < 28) continue
        val k = (r shr 5 shl 6) or (g shr 5 shl 3) or (b shr 5)
        val w = (hi - lo) / 255f + .25f
        weight.merge(k, w, Float::plus)
        val s = sum.getOrPut(k) { FloatArray(3) }
        s[0] += r * w; s[1] += g * w; s[2] += b * w
    }
    val best = weight.maxByOrNull { it.value } ?: return fallback
    val s = sum.getValue(best.key)
    var r = s[0] / best.value
    var g = s[1] / best.value
    var b = s[2] / best.value
    val hi = maxOf(r, g, b)
    if (hi < 170) { val k = 170 / hi; r *= k; g *= k; b *= k }
    return (255 shl 24) or (r.roundToInt().coerceAtMost(255) shl 16) or (g.roundToInt().coerceAtMost(255) shl 8) or b.roundToInt().coerceAtMost(255)
}
