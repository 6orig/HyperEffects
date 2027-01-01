package com.hypereffects.app.render

/** One setting of the ring. The screen is built from this list. */
class RingOption(
    val group: String,
    val key: String,
    val title: String,
    val default: String,
    val detail: String = "",
    val min: Int = 0,
    val max: Int = 0,
    val unit: String = "",
    val choices: List<Pair<String, String>> = emptyList(),
) {
    val isSlider get() = max > min
}

val RING_OPTIONS = listOf(
    RingOption("Fake finger", "fake", "Fake finger on lock screen", "false", detail = "Only when the phone has no PIN, pattern or password"),
    RingOption("Fake finger", "fakeHold", "Hold time", "600", min = 0, max = 2000, unit = "ms"),
    RingOption("Fake finger", "fakeDouble", "Needs a double tap", "false", detail = ""),
    RingOption("Fake finger", "fakeArea", "Button size", "100", min = 60, max = 200, unit = "%"),
    RingOption("Fake finger", "fakeIcon", "Show fingerprint icon", "true", detail = ""),
    RingOption("Fake finger", "fakeAlpha", "Icon strength", "60", min = 10, max = 100, unit = "%"),
    RingOption("Fake finger", "fakeBuzz", "Vibrate when it opens", "true", detail = ""),
    RingOption("Fake finger", "fakeFlash", "Flash when it opens", "true", detail = ""),
    RingOption("Colour", "color", "Colour", "original", choices = listOf("original" to "Original", "ice" to "Ice", "fire" to "Fire", "neon" to "Neon", "mint" to "Mint", "ruby" to "Ruby", "gold" to "Gold", "ocean" to "Ocean", "sunset" to "Sunset", "violet" to "Violet", "lime" to "Lime", "sakura" to "Sakura", "aurora" to "Aurora", "mono" to "Mono", "lava" to "Lava", "sky" to "Sky", "candy" to "Candy", "emerald" to "Emerald", "peach" to "Peach", "toxic" to "Toxic", "rainbow" to "Rainbow", "custom" to "Your hue")),
    RingOption("Colour", "hue", "Your hue", "200", min = 0, max = 359, unit = "°"),
    RingOption("Ring", "size", "Size", "100", min = 60, max = 150, unit = "%"),
    RingOption("Ring", "growth", "Growth when held", "100", min = 0, max = 150, unit = "%"),
    RingOption("Ring", "thick", "Ring thickness", "100", min = 40, max = 250, unit = "%"),
    RingOption("Ring", "opacity", "Ring opacity", "100", min = 20, max = 100, unit = "%"),
    RingOption("Ring", "glow", "Glow", "100", min = 0, max = 150, unit = "%"),
    RingOption("Ring", "speed", "Speed", "100", min = 25, max = 200, unit = "%"),
    RingOption("Ring", "dim", "Dim the middle", "true", detail = "Turn off if unlocking gets worse"),
    RingOption("Ring", "dimAmount", "Dim strength", "100", min = 20, max = 250, unit = "%"),
    RingOption("Ring", "fringe", "Coloured edges", "true", detail = ""),
    RingOption("Ring", "release", "When you lift", "shrink", choices = listOf("shrink" to "Shrink", "fade" to "Fade", "burst" to "Burst")),
    RingOption("Sparks", "sparks", "Sparks", "100", min = 0, max = 200, unit = "%"),
    RingOption("Sparks", "sparkShape", "Shape", "drop", choices = listOf("drop" to "Drops", "dot" to "Dots", "star" to "Stars", "line" to "Streaks", "heart" to "Hearts", "square" to "Squares")),
    RingOption("Sparks", "sparkSize", "Spark size", "100", min = 40, max = 250, unit = "%"),
    RingOption("Sparks", "sparkReach", "Spark distance", "100", min = 60, max = 130, unit = "%"),
    RingOption("Sparks", "sparkSpin", "Spark spin", "0", min = -100, max = 100, unit = "%"),
    RingOption("Sparks", "twinkle", "Twinkle", "false", detail = ""),
    RingOption("Extras", "echo", "Second ring", "false", detail = ""),
    RingOption("Extras", "waves", "Ripple waves", "false", detail = ""),
    RingOption("Extras", "orbit", "Orbiting arc", "false", detail = ""),
    RingOption("Extras", "dashed", "Dashed ring", "false", detail = ""),
    RingOption("Extras", "core", "Centre dot", "false", detail = ""),
    RingOption("Extras", "breathe", "Breathing resting ring", "false", detail = "Uses more battery while locked"),
    RingOption("Extras", "inside", "Show inside the ring", "none", choices = listOf("none" to "Nothing", "clock" to "Clock", "battery" to "Battery", "date" to "Date")),
    RingOption("Extras", "text", "Text under the ring", "none", choices = listOf("none" to "None", "unlock" to "Unlock", "hello" to "Hello", "welcome" to "Welcome", "ni" to "你好")),
    RingOption("Smart", "random", "Random colour each touch", "false", detail = ""),
    RingOption("Smart", "byBattery", "Colour follows battery", "false", detail = "Green, gold, then red"),
    RingOption("Smart", "night", "Softer glow at night", "false", detail = "10 pm to 7 am"),
    RingOption("Smart", "onlyCharging", "Only while charging", "false", detail = ""),
    RingOption("Smart", "lowOff", "Off below 20% battery", "false", detail = ""),
    RingOption("Touch", "vibe", "Vibration on touch", "0", min = 0, max = 100, unit = "%"),
    RingOption("Touch", "pulse", "Second pulse when fully grown", "false", detail = ""),
    RingOption("Place", "follow", "Follow the sensor", "true", detail = "Centres on the sensor when the phone says where it is"),
    RingOption("Place", "x", "Left to right", "50", min = 0, max = 100, unit = "%"),
    RingOption("Place", "y", "Top to bottom", "62", min = 0, max = 100, unit = "%"),
    RingOption("Place", "idle", "Resting ring on lock screen", "false", detail = ""),
)

/** The user's choices for the ring. Only changes from the defaults are stored, as one string. */
data class RingStyle(private val changed: Map<String, String> = emptyMap()) {
    fun text(key: String): String = changed[key] ?: DEFAULTS[key].orEmpty()
    fun on(key: String) = text(key) == "true"
    fun number(key: String): Int = text(key).toIntOrNull() ?: DEFAULTS[key]?.toIntOrNull() ?: 0
    fun percent(key: String) = number(key) / 100f
    fun with(key: String, value: String) = RingStyle(if (value == DEFAULTS[key]) changed - key else changed + (key to value))
    fun encode() = changed.entries.sortedBy { it.key }.joinToString(";") { "${it.key}=${it.value}" }

    companion object {
        private val DEFAULTS = RING_OPTIONS.associate { it.key to it.default }

        /** Unknown keys and values that don't fit their setting are dropped. */
        fun decode(text: String?): RingStyle {
            var style = RingStyle()
            for (entry in text.orEmpty().split(';')) {
                val key = entry.substringBefore('=')
                val value = entry.substringAfter('=', "")
                val option = RING_OPTIONS.find { it.key == key } ?: continue
                val fits = when {
                    option.isSlider -> value.toIntOrNull()?.let { it in option.min..option.max } == true
                    option.choices.isNotEmpty() -> option.choices.any { it.first == value }
                    else -> value == "true" || value == "false"
                }
                if (fits) style = style.with(key, value)
            }
            return style
        }
    }
}

/**
 * Timing of one press, measured frame by frame from the reference recording.
 * Radii are multiples of the resting radius. Times are milliseconds at normal speed.
 */
class RingMotion {
    private var downAt = -1L
    private var upAt = -1L
    private var speed = 1f

    val pressed get() = downAt >= 0 && upAt < 0

    fun down(now: Long, speedPercent: Int = 100) {
        if (pressed) return
        speed = speedPercent.coerceIn(25, 200) / 100f
        downAt = now
        upAt = -1
    }

    /** A very quick touch still plays the whole growth before it lets go. */
    fun up(now: Long) {
        if (pressed) upAt = maxOf(now, downAt + (FULL_MS / speed).toLong())
    }

    fun reset() {
        downAt = -1
        upAt = -1
    }

    /** 0 until the finger lifts, then up to 1 as the release plays out. */
    fun releaseProgress(now: Long): Float =
        if (downAt < 0 || !released(now)) 0f else ((now - upAt) * speed / SETTLE_MS).coerceIn(0f, 1f)

    private fun released(now: Long) = upAt >= 0 && now >= upAt

    fun radius(now: Long): Float {
        if (downAt < 0) return 1f
        if (!released(now)) return curve(GROW, (now - downAt) * speed)
        val top = curve(GROW, (upAt - downAt) * speed)
        return 1f + (top - 1f) * curve(FALL, (now - upAt) * speed)
    }

    /** 0 at rest, 1 fully grown. Drives the glow. */
    fun energy(now: Long): Float = ((radius(now) - 1f) / (MAX_RADIUS - 1f)).coerceIn(0f, 1f)

    fun sparkAlpha(now: Long): Float {
        if (downAt < 0) return 0f
        if (!released(now)) return (((now - downAt) * speed - 30f) / 120f).coerceIn(0f, 1f)
        return (1f - (now - upAt) * speed / 160f).coerceIn(0f, 1f)
    }

    /** True once the ring is back at rest after a press. */
    fun finished(now: Long) = downAt >= 0 && released(now) && (now - upAt) * speed >= SETTLE_MS

    companion object {
        const val MAX_RADIUS = 2.108f
        const val FULL_MS = 283f
        const val SETTLE_MS = 230f

        /** Resting radius as a share of the screen width: 111 px on a 1080 px screen. */
        const val REST_RADIUS = 111f / 1080f

        private val GROW = floatArrayOf(0f, 1f, 33f, 1.036f, 83f, 1.324f, 117f, 1.658f, 150f, 1.919f, 200f, 2.054f, 233f, 2.09f, 283f, MAX_RADIUS)
        private val FALL = floatArrayOf(0f, 1f, 33f, .097f, 66f, .057f, 116f, .032f, 150f, .016f, 183f, .008f, 217f, 0f)

        /** [points] is time, value, time, value and so on. */
        private fun curve(points: FloatArray, t: Float): Float {
            if (t <= points[0]) return points[1]
            var i = 2
            while (i < points.size) {
                if (t <= points[i]) {
                    val k = (t - points[i - 2]) / (points[i] - points[i - 2])
                    return points[i - 1] + (points[i + 1] - points[i - 1]) * k
                }
                i += 2
            }
            return points[points.size - 1]
        }
    }
}
