package com.hypereffects.app.render

import android.graphics.Canvas
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

private const val TAU_F = 6.2831855f
private const val PI_F = 3.1415927f

// Each animation takes a design number v: 0, 1 or 2. Higher numbers change speed, count and size.

/** Soft halos breathing out from a light. */
class HaloBreath(private val v: Int = 0) : Renderer() {
    override fun draw(c: Canvas, f: Frame) {
        val p = f.palette
        val n = 3 + v
        for (i in 0 until n) {
            val k = (f.t * (.35f + .1f * v) + i.toFloat() / n) % 1f
            c.drawCircle(f.cx, f.cy, f.r * (.5f + k * 1.1f), light(p.v1, (1f - k) * .7f * f.intro, f.r * .05f))
        }
        glow(c, f.cx, f.cy, f.r * .5f, p.v2, .6f * f.pop)
    }
}

/** Streaks with motion blur crossing the screen. */
class ShootingStars(private val v: Int = 0) : Renderer() {
    override fun draw(c: Canvas, f: Frame) {
        val p = f.palette
        for (i in 0 until 5 + 2 * v) {
            val seed = i * .618f
            val k = fract(f.t * (.45f + .1f * v) + seed)
            val sx = fract(seed * 7.3f) - .5f
            val sy = fract(seed * 3.7f)
            for (s in 0 until 10) {
                val kk = k - s * .015f
                if (kk < 0f) break
                val x = f.w * (-.1f + 1.2f * kk) + f.w * sx * .2f
                val y = f.h * (.1f + sy * .4f) + f.h * .45f * kk
                val fade = 1f - s / 10f
                glow(c, x, y, f.r * (.02f + .07f * fade), p.v1, fade * .7f * f.intro)
            }
        }
    }
}

/** Light spiralling out from the centre. */
class SpiralArms(private val v: Int = 0) : Renderer() {
    override fun draw(c: Canvas, f: Frame) {
        val p = f.palette
        for (arm in 0 until 2 + v) {
            for (j in 0 until 48) {
                val rr = f.r * .12f * exp(.085f * j)
                if (rr > f.r * 1.7f) break
                val a = j * .33f + arm * PI_F + f.t * (.7f + .2f * v)
                val col = if (arm == 0) p.v1 else p.v2
                glow(c, f.cx + cos(a) * rr, f.cy + sin(a) * rr, f.r * .05f, col, .8f * f.pop * (1f - j / 48f))
            }
        }
    }
}

/** A sweep line scanning a ring, with a fading trail. */
class RadarSweep(private val v: Int = 0) : Renderer() {
    override fun draw(c: Canvas, f: Frame) {
        val p = f.palette
        val rad = f.r * 1.45f
        c.drawCircle(f.cx, f.cy, rad, stroke(p.v1, .35f * f.pop, f.r * .02f))
        val trail = 14 + 4 * v
        for (s in 0 until trail) {
            val a = f.t * (1.1f + .3f * v) - s * .045f
            val alpha = (1f - s.toFloat() / trail) * .55f * f.pop
            c.drawLine(f.cx, f.cy, f.cx + cos(a) * rad, f.cy + sin(a) * rad, light(p.v1, alpha, f.r * .03f))
        }
        glow(c, f.cx, f.cy, f.r * .16f, p.v2, .8f * f.pop)
    }
}

/** Water rings spreading from a drop. */
class RippleDrops(private val v: Int = 0) : Renderer() {
    override fun draw(c: Canvas, f: Frame) {
        val p = f.palette
        val n = 4 + v
        for (i in 0 until n) {
            val k = (f.t * (.3f + .08f * v) + i.toFloat() / n) % 1f
            c.drawCircle(f.cx, f.cy, f.r * (.1f + k * 1.6f), stroke(p.v2, (1f - k) * .6f * f.pop, f.r * (.025f * (1f - k) + .01f)))
        }
        dot(c, f.cx, f.cy, f.r * .08f, WHITE, .9f * f.pop)
    }
}

/** A ring of colours shifting from one accent to the other. */
class PrismRing(private val v: Int = 0) : Renderer() {
    override fun draw(c: Canvas, f: Frame) {
        val p = f.palette
        val n = 90 + 30 * v
        for (j in 0 until n) {
            val u = j.toFloat() / n
            val a = u * TAU_F + f.t * (.25f + .1f * v)
            val col = mixColor(p.v1, p.v2, u)
            glow(c, f.cx + cos(a) * f.r * .9f, f.cy + sin(a) * f.r * .9f, f.r * .06f, col, .75f * f.pop)
        }
        glow(c, f.cx, f.cy, f.r * .4f, p.v1, .35f * f.pop)
    }
}

/** Rays bursting outward. */
class StarBurst(private val v: Int = 0) : Renderer() {
    override fun draw(c: Canvas, f: Frame) {
        val p = f.palette
        val n = 24 + 8 * v
        for (j in 0 until n) {
            val a = j * TAU_F / n
            val k = fract(f.t * (.6f + .1f * v) + j * .037f)
            val r0 = f.r * (.2f + k * 1.3f)
            val r1 = r0 + f.r * .25f
            c.drawLine(
                f.cx + cos(a) * r0, f.cy + sin(a) * r0, f.cx + cos(a) * r1, f.cy + sin(a) * r1,
                light(p.v2, (1f - k) * .8f * f.pop, f.r * .03f),
            )
        }
        glow(c, f.cx, f.cy, f.r * .25f, WHITE, .9f * f.pop)
    }
}

/** Light bars sweeping down the screen, with a trail. */
class ScannerBars(private val v: Int = 0) : Renderer() {
    override fun draw(c: Canvas, f: Frame) {
        val p = f.palette
        val k = fract(f.t * (.4f + .1f * v))
        val span = f.r * 3f
        for (s in 0 until 6) {
            val y = f.cy - f.r * 1.5f + span * (k - s * .03f)
            val a = (1f - s / 6f) * .6f * f.intro
            c.drawLine(f.cx - f.r * 1.3f, y, f.cx + f.r * 1.3f, y, light(p.v1, a, f.r * .03f))
        }
    }
}

/** A ring that beats like a pulse. */
class HeartbeatRing(private val v: Int = 0) : Renderer() {
    override fun draw(c: Canvas, f: Frame) {
        val p = f.palette
        val ph = fract(f.t * (1f + .2f * v))
        val s = sin(ph * PI_F)
        val beat = if (s > 0f) s * s * s else 0f
        val rad = f.r * (1f + .08f * beat)
        glow(c, f.cx, f.cy, rad * 1.3f, p.v1, .35f * f.pop)
        c.drawCircle(f.cx, f.cy, rad, light(p.v2, .9f * f.pop, f.r * (.03f + .03f * beat)))
        c.drawCircle(f.cx, f.cy, rad, stroke(WHITE, f.pop, f.r * .02f))
    }
}

/** Light flares drifting along a line. */
class LensFlare(private val v: Int = 0) : Renderer() {
    override fun draw(c: Canvas, f: Frame) {
        val p = f.palette
        val n = 5 + v
        for (j in 0 until n) {
            val u = j.toFloat() / (n - 1) - .5f
            val x = f.cx + u * f.r * 3f
            val y = f.cy + sin(f.t * (.8f + .1f * v) + j) * f.r * .15f
            val a = (.4f + .6f * sin(f.t * 1.2f + j * .9f).coerceAtLeast(0f)) * f.pop
            val size = f.r * (.12f + .05f * (1f - abs(u) * 2f))
            glow(c, x, y, size, if (j % 2 == 0) p.v1 else p.v2, a)
        }
        c.drawLine(f.cx - f.r * 1.5f, f.cy, f.cx + f.r * 1.5f, f.cy, light(WHITE, .25f * f.pop, f.r * .02f))
    }
}

/** The ten new animations, each with three designs. Ids, names and descriptions are unique. */
object ExtraPresets {
    private fun family(id: String, name: String, about: String, make: (Int) -> Renderer): List<Preset> =
        (0..2).map { v ->
            val suffix = if (v == 0) "" else "_${v + 1}"
            val label = if (v == 0) name else "$name ${v + 1}"
            Preset(id + suffix, label, about) { make(v) }
        }

    val families: List<List<Preset>> = listOf(
        family("halo_breath", "Halo Breath", "Soft halos breathing out from a light") { HaloBreath(it) },
        family("shooting_stars", "Shooting Stars", "Streaks with motion blur crossing the screen") { ShootingStars(it) },
        family("spiral_arms", "Spiral Arms", "Light spiralling out from the centre") { SpiralArms(it) },
        family("radar_sweep", "Radar Sweep", "A sweep line scanning a ring") { RadarSweep(it) },
        family("ripple_drops", "Ripple Drops", "Water rings spreading from a drop") { RippleDrops(it) },
        family("prism_ring", "Prism Ring", "A ring of colours shifting between two accents") { PrismRing(it) },
        family("star_burst", "Star Burst", "Rays bursting outward") { StarBurst(it) },
        family("scanner_bars", "Scanner Bars", "Light bars sweeping down the screen") { ScannerBars(it) },
        family("heartbeat_ring", "Heartbeat Ring", "A ring that beats like a pulse") { HeartbeatRing(it) },
        family("lens_flare", "Lens Flare", "Light flares drifting along a line") { LensFlare(it) },
    )

    /** Every family's first id, for the mood topic. */
    val ids: String get() = families.joinToString(" ") { it[0].id }
}
