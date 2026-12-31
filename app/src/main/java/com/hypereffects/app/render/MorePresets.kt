package com.hypereffects.app.render

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.SweepGradient
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

class Galaxy : Renderer() {
    override fun draw(c: Canvas, f: Frame) {
        val p = f.palette
        c.save()
        c.rotate(-24f, f.cx, f.cy)
        glow(c, f.cx, f.cy, f.r * 2.7f, p.v2, .40f * f.intro)
        // Back half, core, front half, so the core sits inside the disc.
        for (pass in 0..1) {
            if (pass == 1) {
                glow(c, f.cx, f.cy, f.r * 1.7f, p.v1, .85f * f.intro)
                core(c, f, f.r * .70f * f.pop)
            }
            // The arms' dust: soft light under the stars
            for (i in 0 until 90) {
                val u = rnd(i, 21)
                val d = f.r * (.85f + 1.6f * u) * f.intro
                val a = (i % 3) * TAU / 3 + u * 3.6f + (rnd(i, 22) - .5f) * .7f + f.t * .85f / (.5f + u * 1.3f)
                if ((sin(a) >= 0) != (pass == 1)) continue
                glow(c, f.cx + cos(a) * d, f.cy + sin(a) * d * .46f, f.r * (.30f + .30f * rnd(i, 23)), if (u < .4f) p.v1 else p.v2, .30f * (1 - u * .5f) * f.intro)
            }
            for (i in 0 until count(460, f)) {
                val u = rnd(i)
                val d = f.r * (.80f + 1.75f * u.pow(.8f)) * f.intro
                val spin = .85f / (.5f + u * 1.3f)
                val scatter = (rnd(i, 2) + rnd(i, 3) - 1) * (.55f + .35f * u)
                val a0 = (i % 3) * TAU / 3 + u * 3.6f + scatter - (1 - f.intro) * 3
                val now = a0 + f.t * spin
                if ((sin(now) >= 0) != (pass == 1)) continue
                val lift = (rnd(i, 5) - .5f) * f.r * .13f
                val near = 1 + .35f * sin(now)
                val col = if (i % 11 == 0) WHITE else if (u < .35f) mixColor(p.v1, WHITE, .35f) else if (i % 2 == 0) p.v1 else p.v2
                val a = 1.25f * (1 - u * .35f) * near * (.55f + .45f * sin(f.t * 3 * rnd(i, 6) + i)) * f.intro
                trail(c, now, spin * (.07f + f.shutter * 1.6f), 2, col, a.coerceIn(.15f, 1f), f.r * (.018f + .030f * rnd(i, 4).pow(3)) * near) { q ->
                    at(f.cx + cos(q) * d, f.cy + sin(q) * d * .46f + lift)
                }
            }
        }
        c.restore()
        gauge(c, f, f.r * .70f, f.r * .045f)
    }
}

class Reactor : Renderer() {
    override fun draw(c: Canvas, f: Frame) {
        val p = f.palette
        val power = f.intro
        val beat = .5f + .5f * sin(f.t * 5)
        val r = f.r * lerp(.8f, 1f, f.pop)
        glow(c, f.cx, f.cy, r * (2.7f + .15f * beat), p.v1, .55f * power)
        core(c, f, r * 1.32f)
        c.drawCircle(f.cx, f.cy, r * 1.32f, stroke(p.onSurface, .35f, r * .012f))
        // Coils switch on one after another, then a surge keeps circling.
        val n = 12
        val surge = fract(f.t * .55f) * n
        for (i in 0 until n) {
            val on = smooth(i * .06f, i * .06f + .18f, f.t)
            val d = fract((surge - i) / n) * n
            val hot = exp(-d * (.55f / (1 + f.shutter * 8))) * on
            c.save()
            c.rotate(i * 360f / n + f.t * 7, f.cx, f.cy)
            val w = r * .135f
            rect.set(f.cx - w, f.cy - r * 1.24f, f.cx + w, f.cy - r * 1.03f)
            fill.color = mixColor(mixColor(p.deep, p.primaryContainer, .8f), p.v1, .30f * on + .6f * hot)
            c.drawRoundRect(rect, r * .035f, r * .035f, fill)
            for (k in 0 until 4) {
                val x = f.cx - w * .72f + k * w * .48f
                c.drawLine(x, f.cy - r * 1.20f, x, f.cy - r * 1.07f, stroke(mixColor(p.v1, WHITE, .25f + .75f * hot), .30f + .7f * on, r * .016f))
            }
            glow(c, f.cx, f.cy - r * 1.13f, r * .40f, p.v1, (.18f + .75f * hot) * on)
            c.restore()
        }
        // Counter-rotating blades with smeared trailing edges
        for (ring in 0 until 2) {
            val rr = r * (.965f - ring * .095f)
            val dir = if (ring == 0) -1 else 1
            rect.set(f.cx - rr, f.cy - rr, f.cx + rr, f.cy + rr)
            val blades = if (ring == 0) 3 else 5
            for (b in 0 until blades) {
                val a = b * 360f / blades + dir * f.t * (70 + 45 * ring)
                val col = if (ring == 0) p.v2 else p.v1
                for (s in 0 until 6) c.drawArc(rect, a - dir * s * 8f, 9f, false, light(col, (1 - s / 6f).pow(2) * power, r * .035f))
                c.drawArc(rect, a, 14f, false, stroke(mixColor(col, WHITE, .6f), power, r * .035f))
            }
        }
        // Energy drawn into the centre
        for (i in 0 until count(34, f)) {
            val k = fract(f.t * (.7f + .5f * rnd(i, 1)) + rnd(i))
            val a0 = rnd(i, 2) * TAU
            trail(c, k, .10f + f.shutter * 1.5f, 3, if (i % 3 == 0) p.v2 else p.v1, sin(k * TAU / 2) * power, r * .018f) { q ->
                val d = r * lerp(2.1f, 1.33f, q.coerceAtLeast(0f).pow(2))
                at(f.cx + cos(a0 + q) * d, f.cy + sin(a0 + q) * d)
            }
        }
        gauge(c, f, r * .73f, r * .05f)
    }
}

class CometRing : Renderer() {
    override fun draw(c: Canvas, f: Frame) {
        val p = f.palette
        val r = f.r * 1.12f * f.pop
        glow(c, f.cx, f.cy, f.r * 2.4f, p.v1, .36f * f.intro)
        core(c, f, f.r * .90f * f.pop)
        c.drawCircle(f.cx, f.cy, r, stroke(p.onSurface, .16f, f.r * .012f))
        val spin = 3.1f + 6 * exp(-f.t * 1.8f)
        val turned = f.t * 3.1f + 6 / 1.8f * (1 - exp(-f.t * 1.8f))
        for (i in 0 until 2) {
            val col = if (i == 0) p.v1 else p.v2
            val head = turned + i * TAU / 2
            fun wobble(a: Float) = r * (1 + .05f * sin(a * 3 + f.t * 2 + i))
            val pos = { q: Float ->
                val d = wobble(q)
                at(f.cx + cos(q) * d, f.cy + sin(q) * d)
            }
            trail(c, head, 1.9f + f.shutter * 8, 34, col, .26f, f.r * .30f, false, pos)
            trail(c, head, 1.5f + f.shutter * 6, 30, col, .85f, f.r * .15f, false, pos)
            trail(c, head, .9f, 20, WHITE, .75f, f.r * .055f, true, pos)
            glow(c, px, py, f.r * .85f, col, 1f)
            glow(c, px, py, f.r * .30f, WHITE, .9f)
            dot(c, px, py, f.r * .07f, WHITE, 1f)
            // Sparks leave the head along its path and curl away.
            for (j in 0 until count(44, f)) {
                val life = fract(f.t * (1.1f + rnd(j, 1)) + rnd(j, i))
                val born = head - life * spin * (.45f + .2f * rnd(j, 2))
                val drift = (rnd(j, 3) - .35f) * f.r * .75f
                trail(c, life, .06f + f.shutter, 2, if (j % 4 == 0) WHITE else col, (1 - life) * f.intro, f.r * .022f * (1 - life * .6f)) { q ->
                    val d = wobble(born) + drift * q.coerceAtLeast(0f)
                    val a = born - q * .28f
                    at(f.cx + cos(a) * d, f.cy + sin(a) * d)
                }
            }
        }
        gauge(c, f, f.r * .84f, f.r * .045f)
    }
}

class HyperTunnel : Renderer() {
    override fun draw(c: Canvas, f: Frame) {
        val p = f.palette
        val far = hypot(f.w, f.h) * .75f
        val travel = f.t * .30f + .45f * (1 - exp(-f.t * 2))
        glow(c, f.cx, f.cy, f.r * 2.2f, p.v1, .55f * f.intro)
        val n = 11
        for (i in 0 until n) {
            val k = fract(i / n.toFloat() + travel)
            val z = k.pow(2.6f)
            val size = f.r * .95f + far * z
            val rot = k * 1.5f + f.t * .12f + noise(f.t * .3f, 4) * .3f
            val col = when (i % 3) { 0 -> p.v1; 1 -> p.v2; else -> p.v3 }
            val a = smooth(0f, .16f, k) * smooth(1f, .72f, k) * f.intro
            hexagon(f, size, rot)
            // Gates smear along the line of flight, more so as they get close.
            val smear = far * (z - (k - .30f * (.05f + f.shutter)).coerceAtLeast(0f).pow(2.6f))
            c.drawPath(path, light(col, a * .26f, f.r * .10f + smear))
            neon(c, col, a, f.r * (.014f + .05f * z), .9f)
            for (s in 0 until 6) {
                val ang = rot + s * TAU / 6
                spark(c, f.cx + cos(ang) * size, f.cy + sin(ang) * size, f.r * (.012f + .05f * z), col, a)
            }
        }
        for (i in 0 until count(60, f)) {
            val k = fract(rnd(i) + travel * (1.4f + rnd(i, 2)))
            val a = rnd(i, 1) * TAU
            trail(c, k, .05f + f.shutter, 2, if (i % 3 == 0) WHITE else p.v1, k * f.intro, f.r * (.006f + .03f * k * k)) { q ->
                val d = f.r + far * q.coerceAtLeast(0f).pow(2.6f)
                at(f.cx + cos(a) * d, f.cy + sin(a) * d)
            }
        }
        core(c, f, f.r * .84f * f.pop)
        gauge(c, f, f.r * .86f, f.r * .05f)
    }

    private fun hexagon(f: Frame, size: Float, rot: Float) {
        path.rewind()
        for (s in 0..5) {
            val a = rot + s * TAU / 6
            if (s == 0) path.moveTo(f.cx + cos(a) * size, f.cy + sin(a) * size) else path.lineTo(f.cx + cos(a) * size, f.cy + sin(a) * size)
        }
        path.close()
    }
}

class Hologram : Renderer() {
    override fun draw(c: Canvas, f: Frame) {
        val p = f.palette
        val r = f.r * 1.02f * f.pop
        val flick = .88f + .12f * rnd((f.t * 26).toInt())
        val base = f.h * 1.01f
        // Projector beam
        fill.color = WHITE
        fill.shader = LinearGradient(0f, base, 0f, f.cy, p.v1.withAlpha(.50f * f.intro * flick), p.v1.withAlpha(.02f), Shader.TileMode.CLAMP)
        path.rewind()
        path.moveTo(f.cx - f.r * .10f, base)
        path.lineTo(f.cx - r * 1.12f, f.cy + r * .15f)
        path.lineTo(f.cx + r * 1.12f, f.cy + r * .15f)
        path.lineTo(f.cx + f.r * .10f, base)
        path.close()
        c.drawPath(path, fill)
        fill.shader = null
        glow(c, f.cx, base, f.r * 1.2f, p.v1, f.intro)
        for (i in 0 until 3) {
            val k = fract(f.t * .5f + i / 3f)
            val y = lerp(base, f.cy + r * .9f, k)
            val w = lerp(f.r * .1f, r * 1.02f, k)
            rect.set(f.cx - w, y - w * .12f, f.cx + w, y + w * .12f)
            c.drawOval(rect, light(p.v1, sin(k * TAU / 2) * .55f * f.intro, f.r * .014f))
        }
        glow(c, f.cx, f.cy, r * 2.1f, p.v1, .45f * flick)
        core(c, f, r)
        val spin = f.t * .7f
        val tilt = .38f
        val ct = cos(tilt)
        val st = sin(tilt)
        // Back of the globe first, faint, then the front.
        for (pass in 0..1) {
            for (m in 0 until 12) arc(c, f, pass, 28) { u ->
                val lat = (u - .5f) * TAU / 2
                val lon = m * TAU / 12 + spin
                globe(f, r, cos(lat) * cos(lon), sin(lat), cos(lat) * sin(lon), ct, st)
            }
            for (l in 1 until 7) arc(c, f, pass, 40) { u ->
                val lat = (l / 7f - .5f) * TAU / 2
                globe(f, r, cos(lat) * cos(u * TAU), sin(lat), cos(lat) * sin(u * TAU), ct, st)
            }
            // City lights, linked by hopping arcs
            for (i in 0 until count(70, f)) {
                val lat = (rnd(i, 1) - .5f) * 2.4f
                val z = globe(f, r, cos(lat) * cos(rnd(i, 2) * TAU + spin), sin(lat), cos(lat) * sin(rnd(i, 2) * TAU + spin), ct, st)
                if ((z >= 0) == (pass == 1)) spark(c, px, py, f.r * .013f, if (i % 3 == 0) p.v2 else p.v1, (if (pass == 1) 1f else .25f) * flick)
            }
        }
        val scan = f.cy + r * sin(f.t * 1.5f) * .98f
        val half = half(r * r - (scan - f.cy) * (scan - f.cy))
        c.drawLine(f.cx - half, scan, f.cx + half, scan, light(p.v1, .30f, f.r * (.10f + f.shutter)))
        c.drawLine(f.cx - half, scan, f.cx + half, scan, light(WHITE, .8f, f.r * .012f))
        gauge(c, f, r * 1.14f, f.r * .035f)
    }

    private fun globe(f: Frame, r: Float, x: Float, y: Float, z: Float, ct: Float, st: Float): Float {
        at(f.cx + x * r, f.cy + (y * ct - z * st) * r)
        return y * st + z * ct
    }

    private fun arc(c: Canvas, f: Frame, pass: Int, n: Int, pos: (Float) -> Float) {
        path.rewind()
        var down = false
        for (i in 0..n) {
            val z = pos(i / n.toFloat())
            if ((z >= 0) == (pass == 1)) {
                if (down) path.lineTo(px, py) else path.moveTo(px, py)
                down = true
            } else down = false
        }
        c.drawPath(path, if (pass == 0) stroke(f.palette.v1, .16f, f.r * .008f) else stroke(f.palette.v1, .62f, f.r * .011f))
    }
}

class Circuit : Renderer() {
    private val xs = FloatArray(4)
    private val ys = FloatArray(4)

    override fun draw(c: Canvas, f: Frame) {
        val p = f.palette
        val s = f.r * .86f * f.pop
        glow(c, f.cx, f.cy, f.r * 2.4f, p.v1, .5f * f.intro)
        val lanes = 9
        for (side in 0 until 4) for (l in 0 until lanes) {
            val id = side * lanes + l
            val u = (l + .5f) / lanes * 2 - 1
            trace(f, side, u, s, id)
            path.rewind()
            path.moveTo(xs[0], ys[0])
            for (i in 1..3) path.lineTo(xs[i], ys[i])
            val col = if (id % 4 == 1) p.v2 else p.v1
            val grow = smooth(.1f + rnd(id) * .4f, .8f + rnd(id) * .4f, f.t)
            c.drawPath(path, stroke(BLACK, .45f * grow, f.r * .036f))
            c.drawPath(path, stroke(mixColor(col, p.deep, .45f), grow, f.r * .018f))
            dot(c, xs[3], ys[3], f.r * .038f * grow, mixColor(col, p.deep, .3f), 1f)
            dot(c, xs[3], ys[3], f.r * .016f * grow, p.deep, 1f)
            for (b in 0 until 2) {
                val speed = .45f + .35f * rnd(id, b)
                val k = fract(f.t * speed + rnd(id, b + 3))
                if (f.t < .5f) continue
                trail(c, k, speed * (.16f + f.shutter * 2.5f), 7, col, sin(k * TAU / 2).coerceAtLeast(0f).pow(.5f), f.r * .032f) { q -> along(1 - q.coerceIn(0f, 1f)) }
                glow(c, px, py, f.r * .17f, col, .9f * half(sin(k * TAU / 2)))
                // The pin flashes as each pulse lands.
                if (k > .85f) glow(c, xs[0], ys[0], f.r * .24f, col, (k - .85f) / .15f)
            }
        }
        // The chip
        rect.set(f.cx - s, f.cy - s, f.cx + s, f.cy + s)
        c.drawRoundRect(rect, s * .16f, s * .16f, vertical(f.cy - s, f.cy + s, mixColor(p.deep, p.primaryContainer, .7f), mixColor(p.deep, BLACK, .35f)))
        fill.shader = null
        c.drawRoundRect(rect, s * .16f, s * .16f, light(p.v1, .28f, f.r * .10f))
        c.drawRoundRect(rect, s * .16f, s * .16f, stroke(p.v1, .95f, f.r * .018f))
        val q = s * .86f
        rect.set(f.cx - q, f.cy - q, f.cx + q, f.cy + q)
        c.drawRoundRect(rect, s * .10f, s * .10f, stroke(p.onSurface, .16f, f.r * .008f))
        dot(c, f.cx - s * .74f, f.cy - s * .74f, s * .035f, p.v2, 1f)
        gauge(c, f, s * .74f, f.r * .05f)
    }

    /** Straight out of a pin, 45 degrees across, then straight on to a pad. */
    private fun trace(f: Frame, side: Int, u: Float, s: Float, id: Int) {
        val tall = side % 2 == 0
        val room = (if (tall) f.h * .5f else f.w * .5f) - s
        val a = s + room * (.10f + .30f * abs(u) * rnd(id, 5) + .05f * (1 - abs(u)))
        val slant = u * s * (.35f + .5f * rnd(id, 6))
        val b = a + abs(slant)
        val end = max(b + room * .1f, s + room * (.55f + .75f * rnd(id, 7)))
        val v = u * s * .80f
        set(f, side, 0, v, s)
        set(f, side, 1, v, a)
        set(f, side, 2, v + slant, b)
        set(f, side, 3, v + slant, end)
    }

    private fun set(f: Frame, side: Int, i: Int, v: Float, d: Float) {
        xs[i] = f.cx + when (side) { 0 -> v; 1 -> d; 2 -> v; else -> -d }
        ys[i] = f.cy + when (side) { 0 -> -d; 1 -> v; 2 -> d; else -> v }
    }

    private fun along(k: Float) {
        val l1 = hypot(xs[1] - xs[0], ys[1] - ys[0])
        val l2 = hypot(xs[2] - xs[1], ys[2] - ys[1])
        val l3 = hypot(xs[3] - xs[2], ys[3] - ys[2])
        var d = k * (l1 + l2 + l3)
        val i = if (d < l1) 0 else if (d < l1 + l2) 1.also { d -= l1 } else 2.also { d -= l1 + l2 }
        val q = (d / max(.01f, when (i) { 0 -> l1; 1 -> l2; else -> l3 })).coerceIn(0f, 1f)
        at(lerp(xs[i], xs[i + 1], q), lerp(ys[i], ys[i + 1], q))
    }
}

class HexShield : Renderer() {
    override fun draw(c: Canvas, f: Frame) {
        val p = f.palette
        val s = f.r * .27f
        val dx = s * 1.732f
        val dy = s * 1.5f
        val cols = (f.w / dx / 2).toInt() + 2
        val rows = (f.h / dy / 2).toInt() + 4
        glow(c, f.cx, f.cy, f.r * 2.4f, p.v1, .45f * f.intro)
        for (j in -rows..rows) for (i in -cols..cols) {
            val x = f.cx + (i + if (j and 1 == 1) .5f else 0f) * dx
            val y = f.cy + j * dy
            val d = hypot(x - f.cx, y - f.cy) / f.r
            if (d < .85f || y < -s || y > f.h + s) continue
            val id = i * 71 + j * 131
            val born = smooth(d * .22f, d * .22f + .35f, f.t)
            if (born <= 0f) continue
            // Three waves at different speeds; the shutter widens each crest's tail.
            var e = 0f
            for (w in 0 until 3) {
                val k = fract(f.t * (.30f + .05f * w) + w * .33f) * 4.4f - d
                e += if (k > 0) exp(-k * (3.2f / (1 + f.shutter * 9))) else exp(k * 9)
            }
            e = min(1f, e + .55f * max(0f, sin(f.t * 1.7f + rnd(id) * 40)).pow(14))
            val fade = exp(-(d - .9f) * .42f)
            val col = if (rnd(id, 2) < .3f) p.v2 else p.v1
            hex(x, y, s * .92f * born)
            fill.color = mixColor(p.deep, col, .12f + .62f * e).withAlpha(fade * (.25f + .75f * e))
            c.drawPath(path, fill)
            c.drawPath(path, stroke(mixColor(col, WHITE, .55f * e), fade * (.30f + .70f * e), f.r * (.008f + .012f * e)))
            if (e > .35f) glow(c, x, y, s * 2.1f, col, (e - .35f) * .7f * fade)
        }
        core(c, f, f.r * .92f * f.pop)
        gauge(c, f, f.r * .94f, f.r * .055f)
    }

    private fun hex(x: Float, y: Float, s: Float) {
        path.rewind()
        for (i in 0..5) {
            val a = (i + .5f) * TAU / 6
            if (i == 0) path.moveTo(x + cos(a) * s, y + sin(a) * s) else path.lineTo(x + cos(a) * s, y + sin(a) * s)
        }
        path.close()
    }
}

class Dna : Renderer() {
    override fun draw(c: Canvas, f: Frame) {
        val p = f.palette
        val r = f.r * 1.22f * f.pop
        val tube = f.r * .20f
        glow(c, f.cx, f.cy, f.r * 2.5f, p.v1, .42f * f.intro)
        core(c, f, f.r * .92f * f.pop)
        val n = 84
        val lit = f.level * n * f.intro
        val turns = 7
        // Behind, then in front: each strand weaves over and under the other.
        for (pass in 0..1) for (i in 0 until n) {
            val a = i / n.toFloat() * TAU - TAU / 4
            val on = i <= lit
            val ph = a * turns + f.t * 2.6f
            for (s in 0 until 2) {
                val q = ph + s * TAU / 2
                val z = sin(q)
                if ((z >= 0) != (pass == 1)) continue
                val d = r + cos(q) * tube
                val x = f.cx + cos(a) * d
                val y = f.cy + sin(a) * d
                val a2 = (i + 1) / n.toFloat() * TAU - TAU / 4
                val d2 = r + cos(a2 * turns + f.t * 2.6f + s * TAU / 2) * tube
                val col = if (s == 0) p.v1 else p.v2
                val body = if (on) mixColor(mixColor(col, p.deep, .55f), col, .5f + .5f * z) else mixColor(p.deep, p.onSurface, .22f + .10f * z)
                val w = f.r * (.042f + .018f * z)
                if (on) c.drawLine(x, y, f.cx + cos(a2) * d2, f.cy + sin(a2) * d2, light(col, .22f, w * 3))
                c.drawLine(x, y, f.cx + cos(a2) * d2, f.cy + sin(a2) * d2, stroke(body, 1f, w))
                if (i % 2 == 0) {
                    if (s == 0 || pass == 0) {
                        val e = r + cos(q + TAU / 2) * tube
                        val mid = (d + e) / 2
                        c.drawLine(x, y, f.cx + cos(a) * mid, f.cy + sin(a) * mid, stroke(body, .75f, f.r * .014f))
                    }
                    if (on) glow(c, x, y, f.r * .13f * (1 + .4f * z), col, .5f + .3f * z)
                    dot(c, x, y, f.r * (.040f + .016f * z), mixColor(body, WHITE, if (on) .45f + .35f * z else .1f), 1f)
                }
            }
        }
        // Loose bases drifting in to be added at the end of the strand
        val tip = lit / n * TAU - TAU / 4
        for (i in 0 until count(20, f)) {
            val k = fract(f.t * (.4f + .3f * rnd(i, 1)) + rnd(i))
            val a0 = tip + (rnd(i, 2) - .5f) * 2.4f
            trail(c, k, .08f + f.shutter * 1.6f, 4, if (i % 2 == 0) p.v1 else p.v2, half(sin(k * TAU / 2)) * f.intro, f.r * .026f) { q ->
                val e = easeOut(q.coerceAtLeast(0f))
                val a = lerp(a0, tip, e)
                val d = lerp(f.r * 2.5f, r, e)
                at(f.cx + cos(a) * d, f.cy + sin(a) * d)
            }
        }
        spark(c, f.cx + cos(tip) * r, f.cy + sin(tip) * r, f.r * .045f, WHITE, f.intro)
    }
}

class SoundRing : Renderer() {
    private fun loud(i: Int, n: Int, t: Float): Float {
        val u = abs(i / n.toFloat() * 2 - 1) // mirrored left and right, like a real spectrum
        val beat = exp(-fract(t * 1.9f) * 5) * (1 - u) + exp(-fract(t * 1.9f + .5f) * 7) * u * .7f
        val body = .5f + .5f * noise(u * 9 + 3, (t * 7).toInt())
        val next = .5f + .5f * noise(u * 9 + 3, (t * 7).toInt() + 1)
        return (.10f + .55f * lerp(body, next, fract(t * 7)) * (.5f + .5f * beat) + .55f * beat * (.5f + .5f * noise(u * 14, 3))).coerceIn(.05f, 1.2f)
    }

    override fun draw(c: Canvas, f: Frame) {
        val p = f.palette
        val beat = exp(-fract(f.t * 1.9f) * 5)
        val r = f.r * (1.02f + .035f * beat) * f.pop
        glow(c, f.cx, f.cy, f.r * (2.4f + .5f * beat), p.v1, (.35f + .30f * beat) * f.intro)
        for (i in 0 until 2) {
            val k = fract(f.t * .95f + i * .5f)
            halo(c, f.cx, f.cy, r * (1 + 1.6f * easeOut(k)), if (i == 0) p.v2 else p.v1, (1 - k).pow(2) * .8f * f.intro, f.r * (.05f + .20f * (1 - k)))
        }
        val n = 96
        for (i in 0 until n) {
            val a = i / n.toFloat() * TAU + TAU / 4
            val now = loud(i, n, f.t) * f.intro
            // Bars leave a ghost of where they just were.
            val was = max(now, loud(i, n, f.t - f.shutter) * f.intro)
            val col = mixColor(p.v1, p.v2, abs(i / n.toFloat() * 2 - 1))
            val r0 = r * 1.05f
            val ca = cos(a)
            val sa = sin(a)
            val w = f.r * .034f
            c.drawLine(f.cx + ca * r0, f.cy + sa * r0, f.cx + ca * (r0 + f.r * .85f * was), f.cy + sa * (r0 + f.r * .85f * was), light(col, .30f, w * 1.7f))
            c.drawLine(f.cx + ca * r0, f.cy + sa * r0, f.cx + ca * (r0 + f.r * .85f * now), f.cy + sa * (r0 + f.r * .85f * now), stroke(mixColor(col, WHITE, .35f * now), 1f, w))
            val peak = r0 + f.r * .85f * max(was, loud(i, n, f.t - .16f) * f.intro) + f.r * .07f
            dot(c, f.cx + ca * peak, f.cy + sa * peak, w * .45f, mixColor(col, WHITE, .7f), .95f * f.intro)
            c.drawLine(f.cx + ca * r * .955f, f.cy + sa * r * .955f, f.cx + ca * r * (.955f - .16f * now), f.cy + sa * r * (.955f - .16f * now), stroke(col, .85f, w * .8f))
        }
        core(c, f, r * .84f)
        gauge(c, f, r * .84f, f.r * .05f)
    }
}

class NeonWaves : Renderer() {
    override fun draw(c: Canvas, f: Frame) {
        val p = f.palette
        glow(c, f.cx, f.cy, f.r * 2.4f, p.v1, .30f * f.intro)
        for (pass in 0..1) {
            if (pass == 1) {
                core(c, f, f.r * .86f * f.pop)
                gauge(c, f, f.r * .88f, f.r * .05f)
            }
            for (b in 0 until 3) {
                val i = b * 2 + pass
                val col = when (i % 3) { 0 -> p.v1; 1 -> p.v2; else -> p.v3 }
                val mid = f.cy + f.r * (if (pass == 0) -.9f + b * .75f else .95f + b * .55f)
                val reach = f.w * 1.2f * easeOut((f.t * .9f - i * .07f).coerceIn(0f, 1f))
                fun y(u: Float, t: Float): Float {
                    val env = .35f + .65f * sin(u * TAU / 2)
                    return mid + f.r * env * (.52f * wave(u * (.9f + .13f * i) - t * (.20f + .03f * i) + i * .23f) + .16f * wave(u * 2.3f + t * .31f + i))
                }
                // The ribbon's recent positions, fading: motion blur for a whole curve.
                for (g in 3 downTo 0) {
                    path.rewind()
                    for (s in 0..56) {
                        val u = s / 56f
                        val x = u * f.w * 1.1f - f.w * .05f
                        if (x > reach) break
                        if (s == 0) path.moveTo(x, y(u, f.t)) else path.lineTo(x, y(u, f.t - g * (.10f + f.shutter)))
                    }
                    if (g == 0) neon(c, col, f.intro, f.r * .040f, .9f)
                    else c.drawPath(path, light(col, .20f * (1 - g / 4f), f.r * (.05f + .05f * g)))
                }
                for (j in 0 until count(7, f)) {
                    val speed = .16f + .16f * rnd(j, i)
                    val k = fract(rnd(j, i + 9) + f.t * speed)
                    if (k * f.w > reach) continue
                    trail(c, k, speed * (.18f + f.shutter * 2), 5, WHITE, .9f * sin(k * TAU / 2), f.r * .026f) { q -> at(q * f.w * 1.1f - f.w * .05f, y(q, f.t)) }
                    glow(c, px, py, f.r * .15f, col, .9f)
                }
            }
        }
    }
}

class Jellyfish : Renderer() {
    override fun draw(c: Canvas, f: Frame) {
        val p = f.palette
        // Plankton
        for (i in 0 until count(60, f)) {
            val k = fract(rnd(i) - f.t * (.02f + .04f * rnd(i, 1)))
            val x = f.w * rnd(i, 2) + noise(f.t * .4f + i, i) * f.r * .3f
            spark(c, x, f.h * k, f.r * (.006f + .012f * rnd(i, 3)), if (i % 2 == 0) p.v1 else p.v2, (.3f + .7f * sin(f.t * 2 + i).pow(2)) * f.intro)
        }
        for (i in 0 until 3) {
            val k = fract(rnd(i, 7) + f.t * .045f)
            val x = f.w * (.16f + .34f * i) + sin(f.t * .5f + i * 2) * f.r * .3f
            jelly(c, f, x, lerp(f.h * 1.15f, -f.h * .12f, k), f.r * (.20f + .07f * i), f.t * 1.2f + i, if (i % 2 == 0) p.v2 else p.v3, false)
        }
        val y = f.cy + sin(f.t * .9f) * f.r * .05f + (1 - f.pop) * f.h * .35f
        jelly(c, f, f.cx, y, f.r * 1.08f, f.t, p.v1, true)
    }

    private fun jelly(c: Canvas, f: Frame, x: Float, y: Float, r: Float, t: Float, col: Int, big: Boolean) {
        val p = f.palette
        val squeeze = .5f + .5f * sin(t * 2.4f)
        val w = r * (1.10f - .12f * squeeze)
        val top = y - r * (.98f + .08f * squeeze)
        val rim = y + r * .48f
        glow(c, x, y, r * 2.5f, col, .42f)
        val arms = if (big) 11 else 6
        for (i in 0 until arms) {
            val u = (i + .5f) / arms * 2 - 1
            val thick = i % 3 == 1
            val len = r * (if (thick) 1.7f else 2.6f) * (.8f + .3f * rnd(i))
            path.rewind()
            for (s in 0..18) {
                val k = s / 18f
                // The bend travels down each arm and lags behind the body.
                val sway = sin(t * 2.4f - k * 4.2f + i * .6f) * r * .20f * k + noise(t * .5f - k * 1.6f, i) * r * .25f * k
                val xx = x + u * w * (.80f - .30f * k) + sway
                val yy = rim - r * .06f + len * k * (1 - .08f * squeeze)
                if (s == 0) path.moveTo(xx, yy) else path.lineTo(xx, yy)
            }
            val cc = mixColor(col, p.v2, abs(u))
            line.shader = LinearGradient(0f, rim, 0f, rim + len, cc, cc.withAlpha(0f), Shader.TileMode.CLAMP)
            c.drawPath(path, light(cc, .10f, r * (if (thick) .16f else .07f)))
            c.drawPath(path, stroke(WHITE, 1f, r * (if (thick) .055f else .022f)))
            line.shader = null
            if (big) for (d in 0 until 2) {
                val k = fract(t * .45f + rnd(i, d))
                val sway = sin(t * 2.4f - k * 4.2f + i * .6f) * r * .20f * k + noise(t * .5f - k * 1.6f, i) * r * .25f * k
                spark(c, x + u * w * (.80f - .30f * k) + sway, rim + len * k * (1 - .08f * squeeze), r * .018f, cc, 1 - k)
            }
        }
        // Bell with a scalloped hem
        path.rewind()
        path.moveTo(x - w, rim)
        path.cubicTo(x - w * 1.12f, y - r * .55f, x - w * .62f, top, x, top)
        path.cubicTo(x + w * .62f, top, x + w * 1.12f, y - r * .55f, x + w, rim)
        val n = 7
        for (i in 0 until n) {
            val x1 = x + w - (i + 1) * 2 * w / n
            path.quadTo((x + w - i * 2 * w / n + x1) / 2, rim + r * (.17f + .05f * sin(t * 4 + i)), x1, rim)
        }
        path.close()
        fill.color = WHITE
        fill.shader = RadialGradient(
            x, y + r * .1f, r * 1.35f,
            intArrayOf(p.deep, mixColor(p.deep, col, .35f), mixColor(col, p.deep, .15f), mixColor(col, WHITE, .5f)),
            floatArrayOf(0f, .45f, .80f, 1f), Shader.TileMode.CLAMP,
        )
        c.drawPath(path, fill)
        fill.shader = null
        c.drawPath(path, light(col, .30f, r * .09f))
        c.drawPath(path, stroke(mixColor(col, WHITE, .6f), .95f, r * .020f))
        rect.set(x - w * .74f, top + r * .10f, x + w * .74f, top + r * 1.5f)
        c.drawArc(rect, 205f, 62f, false, stroke(WHITE, .55f, r * .045f))
        if (big) {
            // Light running along the hem shows the charge.
            val m = 26
            for (i in 0 until m) {
                val u = i / (m - 1f)
                val on = u <= f.level * f.intro
                val xx = x - w * .93f + 1.86f * w * u
                val yy = rim - r * .02f + sin(u * TAU / 2) * r * .035f
                if (on) spark(c, xx, yy, r * (.022f + .010f * sin(f.t * 6 - i * .7f)), p.v2, 1f) else dot(c, xx, yy, r * .014f, p.onSurface, .35f)
            }
        }
    }
}

class Butterflies : Renderer() {
    override fun draw(c: Canvas, f: Frame) {
        val p = f.palette
        glow(c, f.cx, f.cy, f.r * 2.5f, p.v1, .48f * f.intro)
        val n = count(11, f)
        for (pass in 0..1) {
            if (pass == 1) {
                core(c, f, f.r * .86f * f.pop)
                gauge(c, f, f.r * .88f, f.r * .05f)
            }
            for (i in 0 until n) {
                val near = i % 3 != 0
                if (near != (pass == 1)) continue
                val col = when (i % 3) { 0 -> p.v3; 1 -> p.v1; else -> p.v2 }
                val size = f.r * (if (near) .20f + .14f * rnd(i, 4) else .13f)
                val pos = { t: Float ->
                    val open = lerp(.2f, 1f, easeOut((t / 1.6f).coerceIn(0f, 1f)))
                    val a = rnd(i) * TAU + t * (.38f + .25f * rnd(i, 1)) * if (i % 2 == 0) 1 else -1
                    val d = f.r * (1.30f + .75f * rnd(i, 2) + .25f * noise(t * .5f, i)) * open
                    at(f.cx + cos(a) * d * .92f, f.cy + sin(a) * d * 1.25f + sin(t * 3 + i) * f.r * .08f)
                }
                pos(f.t - .06f)
                val bx = px
                val by = py
                // Glitter falling off the wings
                for (j in 0 until 9) {
                    val age = fract(f.t * .9f + j / 9f + rnd(i, j))
                    pos(f.t - age * .9f)
                    spark(c, px + (rnd(j, i) - .5f) * size, py + age * f.r * .35f, f.r * .010f, col, (1 - age) * f.intro)
                }
                pos(f.t)
                val heading = Math.toDegrees(kotlin.math.atan2(py - by, px - bx).toDouble()).toFloat() + 90
                glow(c, px, py, size * 2.2f, col, .45f)
                c.save()
                c.translate(px, py)
                c.rotate(heading * .55f + if (abs(heading) > 180) 180f else 0f)
                val beat = f.t * (11 + 4 * rnd(i, 5)) + i
                // Wings beat faster than the eye: draw where they were as a ghost first.
                for (g in 1 downTo 0) wings(c, f, size, .30f + .70f * abs(cos(beat - g * f.shutter * 9)), col, if (g == 1) .35f * f.intro else f.intro)
                c.drawLine(0f, -size * .34f, 0f, size * .42f, stroke(mixColor(p.deep, BLACK, .3f), f.intro, size * .10f))
                c.drawLine(0f, -size * .34f, -size * .20f, -size * .72f, stroke(col, f.intro, size * .025f))
                c.drawLine(0f, -size * .34f, size * .20f, -size * .72f, stroke(col, f.intro, size * .025f))
                c.restore()
            }
        }
    }

    private fun wings(c: Canvas, f: Frame, s: Float, open: Float, col: Int, alpha: Float) {
        for (side in intArrayOf(-1, 1)) {
            c.save()
            c.scale(side * open, 1f)
            path.rewind()
            path.moveTo(0f, -s * .15f)
            path.cubicTo(s * .25f, -s * 1.05f, s * 1.20f, -s * 1.05f, s * 1.05f, -s * .35f)
            path.cubicTo(s * .95f, s * .05f, s * .45f, s * .10f, 0f, s * .02f)
            path.cubicTo(s * .55f, s * .05f, s * .95f, s * .35f, s * .72f, s * .72f)
            path.cubicTo(s * .50f, s * 1.00f, s * .12f, s * .62f, 0f, s * .15f)
            path.close()
            fill.color = WHITE.withAlpha(alpha)
            fill.shader = RadialGradient(0f, 0f, s * 1.3f, intArrayOf(mixColor(col, WHITE, .75f), col, mixColor(col, f.palette.deep, .75f)), floatArrayOf(0f, .55f, 1f), Shader.TileMode.CLAMP)
            c.drawPath(path, fill)
            fill.shader = null
            c.drawPath(path, stroke(mixColor(col, WHITE, .5f), alpha, s * .035f))
            dot(c, s * .78f, -s * .55f, s * .09f, WHITE, alpha * .85f)
            dot(c, s * .55f, s * .48f, s * .07f, WHITE, alpha * .7f)
            c.restore()
        }
    }
}

class Blossom : Renderer() {
    override fun draw(c: Canvas, f: Frame) {
        val p = f.palette
        val pink = mixColor(p.v2, 0xFFFF9CC4.toInt(), .45f)
        glow(c, f.cx, f.cy, f.r * 2.6f, pink, .45f * f.intro)
        petals(c, f, pink, 0)
        // Three rings of petals open one after the other.
        for (ring in 2 downTo 0) {
            val open = 1 - exp(-4.2f * (f.t - ring * .14f).coerceAtLeast(0f)) * cos(6f * (f.t - ring * .14f).coerceAtLeast(0f))
            val n = 6 + ring
            val len = f.r * (1.24f + .30f * ring) * open
            for (i in 0 until n) {
                c.save()
                c.translate(f.cx, f.cy)
                c.rotate(i * 360f / n + ring * 23 + f.t * (5 - ring * 3) + sin(f.t * 1.3f + i + ring) * 2.2f)
                petal(c, len, len * .46f * (1 + .04f * sin(f.t * 2 + i)), mixColor(pink, if (ring == 1) p.v1 else WHITE, .16f), mixColor(pink, p.deep, .30f + .16f * ring))
                c.restore()
            }
        }
        for (i in 0 until 24) {
            val a = i / 24f * TAU + f.t * .2f
            val d = f.r * (.94f + .07f * sin(f.t * 2.2f + i * 1.7f)) * f.pop
            c.drawLine(f.cx + cos(a) * f.r * .8f, f.cy + sin(a) * f.r * .8f, f.cx + cos(a) * d, f.cy + sin(a) * d, stroke(mixColor(pink, WHITE, .6f), .9f, f.r * .012f))
            spark(c, f.cx + cos(a) * d, f.cy + sin(a) * d, f.r * .020f, 0xFFFFD27A.toInt(), f.intro)
        }
        petals(c, f, pink, 1)
        core(c, f, f.r * .80f * f.pop)
        gauge(c, f, f.r * .80f, f.r * .05f)
    }

    private fun petals(c: Canvas, f: Frame, pink: Int, pass: Int) {
        for (i in 0 until count(30, f)) {
            if ((i % 5 == 0) != (pass == 1)) continue
            val speed = .09f + .09f * rnd(i, 1)
            val k = fract(rnd(i) + f.t * speed)
            val size = f.r * (.10f + .13f * rnd(i, 3)) * (if (pass == 1) 1.25f else 1f)
            val y = lerp(-f.h * .08f, f.h * 1.08f, k)
            val x = f.w * (rnd(i, 2) * 1.3f - .15f) + sin(f.t * 1.1f + i) * f.r * .32f + f.r * .5f * k
            // Tumbling: the petal turns edge-on and back.
            val flip = cos(f.t * (1.8f + 1.6f * rnd(i, 4)) + i)
            for (g in 1 downTo 0) {
                c.save()
                c.translate(x - g * f.shutter * f.r * 1.0f, y - g * f.shutter * f.h * speed * 2.5f)
                c.rotate(f.t * 60 * (rnd(i, 5) - .5f) + i * 40)
                c.scale(1f, .25f + .75f * abs(flip))
                if (g == 0) petal(c, size, size * .56f, mixColor(pink, WHITE, if (flip > 0) .35f else .1f), mixColor(pink, f.palette.deep, .25f), .5f)
                else glow(c, 0f, 0f, size * 1.1f, pink, .45f)
                c.restore()
            }
        }
    }

    /** One notched cherry petal pointing up from the origin; [back] moves it to spin about its middle. */
    private fun petal(c: Canvas, len: Float, w: Float, tip: Int, root: Int, back: Float = 0f) {
        if (len < 1) return
        val o = len * back
        path.rewind()
        path.moveTo(0f, o)
        path.cubicTo(-w * .9f, o - len * .25f, -w * 1.05f, o - len * .85f, -w * .26f, o - len)
        path.quadTo(-w * .08f, o - len * .96f, 0f, o - len * .88f)
        path.quadTo(w * .08f, o - len * .96f, w * .26f, o - len)
        path.cubicTo(w * 1.05f, o - len * .85f, w * .9f, o - len * .25f, 0f, o)
        path.close()
        c.drawPath(path, vertical(o - len, o, tip, root))
        fill.shader = null
        c.drawPath(path, stroke(mixColor(tip, WHITE, .5f), .55f, len * .012f))
        c.drawLine(0f, o - len * .25f, 0f, o - len * .76f, stroke(mixColor(root, tip, .4f), .6f, len * .012f))
    }
}

class Fireflies : Renderer() {
    override fun draw(c: Canvas, f: Frame) {
        val p = f.palette
        val warm = mixColor(p.v2, 0xFFFFE08A.toInt(), .72f)
        glow(c, f.cx, f.cy, f.r * 2.3f, p.v1, .34f * f.intro)
        glow(c, f.cx, f.h * 1.02f, f.w * .95f, warm, .28f * f.intro)
        grass(c, f, 0)
        for (i in 0 until count(44, f)) {
            val hx = f.w * rnd(i, 1)
            val hy = f.h * (.12f + .84f * rnd(i, 2))
            val z = .5f + rnd(i, 3)
            // Each insect glows in slow breaths, out of step with the rest.
            val b = (.5f + .5f * sin(f.t * (1.5f + rnd(i, 4)) + i * 2.1f)).pow(1.5f) * smooth(rnd(i) * .7f, rnd(i) * .7f + .5f, f.t)
            val col = if (i % 5 == 0) p.v1 else warm
            trail(c, f.t, .45f + f.shutter * 5, 9, col, .55f * b, f.r * .026f * z) { t ->
                at(
                    hx + noise(t * .42f + i * 7, i) * f.r * .95f + sin(t * 2.7f + i) * f.r * .07f,
                    hy + noise(t * .38f + i * 3, i + 50) * f.r * .75f + cos(t * 3.1f + i) * f.r * .06f,
                )
            }
            glow(c, px, py, f.r * .34f * z, col, .9f * b)
            glow(c, px, py, f.r * .10f * z, WHITE, b)
        }
        core(c, f, f.r * .88f * f.pop)
        gauge(c, f, f.r * .90f, f.r * .05f)
        grass(c, f, 1)
    }

    private fun grass(c: Canvas, f: Frame, layer: Int) {
        val p = f.palette
        val n = if (layer == 0) 34 else 26
        for (i in 0 until n) {
            val x = f.w * (i + rnd(i, layer + 8)) / n
            val h = f.r * (if (layer == 0) 1.15f else .75f) * (.45f + .75f * rnd(i, layer + 4)) * f.pop
            val wind = (noise(f.t * .7f + x / f.w * 2.2f, layer) * .5f + (rnd(i, 6) - .5f) * .7f) * h
            val w = f.r * (.035f + .02f * rnd(i, 5))
            path.rewind()
            path.moveTo(x - w, f.h * 1.01f)
            path.quadTo(x - w * .3f, f.h - h * .55f, x + wind, f.h - h)
            path.quadTo(x + w * .7f, f.h - h * .50f, x + w, f.h * 1.01f)
            path.close()
            val tone = mixColor(p.deep, p.primaryContainer, if (layer == 0) .55f else .15f)
            c.drawPath(path, vertical(f.h - h, f.h, mixColor(tone, p.v1, .28f), mixColor(tone, BLACK, .4f)))
            fill.shader = null
        }
    }
}

class SoapBubbles : Renderer() {
    override fun draw(c: Canvas, f: Frame) {
        val p = f.palette
        glow(c, f.cx, f.cy, f.r * 2.3f, p.v1, .40f * f.intro)
        for (i in 0 until count(20, f)) {
            val speed = .07f + .08f * rnd(i, 1)
            val cycle = rnd(i) + f.t * speed
            val k = fract(cycle)
            val seed = cycle.toInt() * 50 + i
            val pop = .55f + .45f * rnd(seed, 3)
            val size = f.r * (.12f + .26f * rnd(seed, 4).pow(1.6f))
            val x = f.w * rnd(seed, 2) + sin(f.t * 1.2f + i) * f.r * .16f
            fun y(q: Float) = lerp(f.h * 1.1f, -f.h * .1f, q)
            if (k < pop) {
                val wob = .045f * sin(f.t * 5 + i)
                bubble(c, f, x, y(k), size * smooth(0f, .08f, k), wob, i * 50f + f.t * 30)
            } else {
                // Pop: the film breaks into droplets.
                val b = (k - pop) / (speed * .55f)
                if (b < 1) for (d in 0 until 16) {
                    val a = d / 16f * TAU + rnd(seed, d)
                    trail(c, b, .16f + f.shutter * 2, 3, if (d % 2 == 0) p.v1 else p.v2, 1 - b, size * .07f) { q ->
                        val e = easeOut(q.coerceAtLeast(0f))
                        at(x + cos(a) * size * (1 + .9f * e), y(pop) + sin(a) * size * (1 + .9f * e) + size * .7f * q * q)
                    }
                }
            }
        }
        val r = f.r * f.pop
        core(c, f, r)
        film(c, f, f.cx, f.cy, r, .02f * sin(f.t * 3), f.t * 34, 1f)
        gauge(c, f, r * .86f, f.r * .045f)
    }

    private fun bubble(c: Canvas, f: Frame, x: Float, y: Float, r: Float, wob: Float, spin: Float) {
        if (r < 1) return
        fill.color = WHITE
        fill.shader = RadialGradient(x, y, r, intArrayOf(f.palette.v1.withAlpha(.10f), f.palette.v1.withAlpha(.16f), f.palette.v2.withAlpha(.62f)), floatArrayOf(0f, .62f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(x, y, r, fill)
        fill.shader = null
        film(c, f, x, y, r, wob, spin, .95f)
    }

    /** The swirling rainbow skin and window-shaped highlights. */
    private fun film(c: Canvas, f: Frame, x: Float, y: Float, r: Float, wob: Float, spin: Float, alpha: Float) {
        if (r < 1) return
        val p = f.palette
        c.save()
        c.scale(1 + wob, 1 - wob, x, y)
        c.rotate(spin, x, y)
        val aqua = mixColor(p.v1, 0xFF7CFFE0.toInt(), .6f)
        val gold = mixColor(p.v2, 0xFFFFE27A.toInt(), .6f)
        for (k in 0 until 3) {
            line.shader = SweepGradient(x, y, intArrayOf(p.v1, p.v2, gold, aqua, p.v1), floatArrayOf(0f, .28f, .5f, .75f, 1f))
            c.drawCircle(x, y, r * (.97f - .06f * k), stroke(WHITE, alpha * (1f - k * .34f), r * (.05f + .03f * k)))
        }
        line.shader = null
        c.rotate(-spin, x, y)
        rect.set(x - r * .78f, y - r * .78f, x + r * .78f, y + r * .78f)
        c.drawArc(rect, 205f, 48f, false, stroke(WHITE, .85f * alpha, r * .075f))
        c.drawArc(rect, 262f, 8f, false, stroke(WHITE, .85f * alpha, r * .06f))
        c.drawArc(rect, 32f, 26f, false, stroke(WHITE, .45f * alpha, r * .035f))
        c.restore()
    }
}

class Frost : Renderer() {
    override fun draw(c: Canvas, f: Frame) {
        val p = f.palette
        val ice = mixColor(p.v1, WHITE, .55f)
        glow(c, f.cx, f.cy, f.r * 2.7f, p.v1, .42f * f.intro)
        snow(c, f, 0)
        val grow = easeOut((f.t / 1.8f).coerceIn(0f, 1f)) * (1 + .02f * sin(f.t * 1.4f))
        c.save()
        c.rotate(f.t * 4, f.cx, f.cy)
        for (arm in 0 until 6) {
            c.save()
            c.rotate(arm * 60f, f.cx, f.cy)
            crystal(c, f, f.r * .88f, f.r * 1.30f * grow, ice, grow, true)
            c.rotate(30f, f.cx, f.cy)
            crystal(c, f, f.r * .88f, f.r * .62f * smooth(.3f, 1f, grow), mixColor(ice, p.v2, .4f), grow, false)
            c.restore()
        }
        c.restore()
        // Glints jumping from crystal to crystal
        for (i in 0 until count(14, f)) {
            val clock = f.t * (.7f + .5f * rnd(i, 1)) + rnd(i)
            val seed = clock.toInt() * 19 + i
            val g = sin(fract(clock) * TAU / 2).pow(4) * grow
            val a = Math.toRadians((rnd(seed, 2) * 6).toInt() * 60.0 + f.t * 4 - 90).toFloat()
            val d = f.r * (.95f + 1.15f * rnd(seed, 3))
            val x = f.cx + cos(a) * d
            val y = f.cy + sin(a) * d
            val s = f.r * .22f * g
            c.drawLine(x - s, y, x + s, y, light(WHITE, g, f.r * .010f))
            c.drawLine(x, y - s, x, y + s, light(WHITE, g, f.r * .010f))
            glow(c, x, y, s * 1.4f, p.v1, g)
        }
        snow(c, f, 1)
        core(c, f, f.r * .88f * f.pop)
        gauge(c, f, f.r * .90f, f.r * .05f)
    }

    /** One arm of the snowflake, pointing up, with side branches that sprout as it grows. */
    private fun crystal(c: Canvas, f: Frame, from: Float, len: Float, col: Int, grow: Float, big: Boolean) {
        if (len < 1) return
        val x = f.cx
        val y0 = f.cy - from
        val w = f.r * (if (big) .032f else .022f)
        c.drawLine(x, y0, x, y0 - len, light(f.palette.v1, .25f, w * 4))
        c.drawLine(x, y0, x, y0 - len, stroke(col, 1f, w))
        val n = if (big) 5 else 3
        for (i in 1..n) {
            val k = i / (n + 1f)
            val s = len * .34f * (1 - k * .62f) * smooth(k * .7f, k * .7f + .3f, grow)
            val y = y0 - len * k
            for (side in intArrayOf(-1, 1)) {
                val ex = x + side * s * .87f
                val ey = y - s * .5f
                c.drawLine(x, y, ex, ey, stroke(col, .95f, w * .72f))
                if (big && i < 4) for (t in 1..2) {
                    val q = t / 3f
                    c.drawLine(lerp(x, ex, q), lerp(y, ey, q), lerp(x, ex, q), lerp(y, ey, q) - s * .30f, stroke(col, .85f, w * .5f))
                    c.drawLine(lerp(x, ex, q), lerp(y, ey, q), lerp(x, ex, q) + side * s * .26f, lerp(y, ey, q) + s * .15f, stroke(col, .85f, w * .5f))
                }
            }
        }
        dot(c, x, y0 - len, w * 1.1f, WHITE, 1f)
    }

    private fun snow(c: Canvas, f: Frame, pass: Int) {
        for (i in 0 until count(if (pass == 0) 80 else 14, f)) {
            val id = i + pass * 300
            val z = if (pass == 0) .4f + .6f * rnd(id, 3) else 1.8f + rnd(id, 3)
            val speed = .10f * z
            val k = fract(rnd(id) + f.t * speed)
            fun x(q: Float) = f.w * (rnd(id, 1) * 1.2f - .1f) + noise(q * 5 + id, id) * f.r * .4f
            fun y(q: Float) = lerp(-f.h * .05f, f.h * 1.05f, q)
            val before = k - speed * f.shutter * 1.2f
            if (pass == 1) glow(c, x(k), y(k), f.r * .06f * z, WHITE, .55f * f.intro)
            c.drawLine(x(k), y(k), x(before), y(before), stroke(WHITE, (if (pass == 0) .85f else .4f) * f.intro, f.r * .026f * z))
        }
    }
}
