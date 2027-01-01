package com.hypereffects.app.render

/** The user's choices for the fingerprint ring. Travels to the SystemUI hook as one string. */
data class RingStyle(
    val size: Int = 100,
    val x: Int = 50,
    val y: Int = 62,
    val color: String = "original",
    val sparks: Int = 100,
    val glow: Int = 100,
    val speed: Int = 100,
    val haptic: Boolean = false,
    val follow: Boolean = true,
    val dim: Boolean = true,
    val idle: Boolean = false,
) {
    fun encode() = listOf(size, x, y, color, sparks, glow, speed, haptic, follow, dim, idle).joinToString(";")

    companion object {
        fun decode(text: String?): RingStyle {
            val p = text?.split(';')?.takeIf { it.size == 11 } ?: return RingStyle()
            val d = RingStyle()
            return RingStyle(
                p[0].toIntOrNull() ?: d.size, p[1].toIntOrNull() ?: d.x, p[2].toIntOrNull() ?: d.y, p[3],
                p[4].toIntOrNull() ?: d.sparks, p[5].toIntOrNull() ?: d.glow, p[6].toIntOrNull() ?: d.speed,
                p[7].toBoolean(), p[8].toBoolean(), p[9].toBoolean(), p[10].toBoolean(),
            )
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
