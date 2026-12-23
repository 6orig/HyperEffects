package com.hypereffects.app.render

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Rounded polygon with [n] lobes, the Material 3 "cookie". Fractional [n] morphs between shapes. */
private fun cookie(p: Path, x: Float, y: Float, r: Float, a: Int, b: Int, morph: Float, depth: Float, rot: Float) {
    p.rewind()
    for (i in 0..200) {
        val u = i / 200f * TAU
        // The lobes sink into a circle before the other shape rises, so there's no lumpy half-way.
        val rr = r * (1 - depth + depth * if (morph < .5f) cos(u * a) * (1 - 2 * morph) else cos(u * b) * (2 * morph - 1))
        val px = x + cos(u + rot) * rr
        val py = y + sin(u + rot) * rr
        if (i == 0) p.moveTo(px, py) else p.lineTo(px, py)
    }
    p.close()
}

class MaterialYou : Renderer() {
    override fun draw(c: Canvas, f: Frame) {
        val p = f.palette
        val r = f.r * f.pop
        if (r < 1) return
        val cols = intArrayOf(p.primary, p.tertiary, p.secondary, p.v1, p.v2)
        for (i in 0 until count(14, f)) {
            val life = fract(f.t * (.07f + .05f * rnd(i, 4)) + rnd(i))
            val x = f.w * rnd(i, 1) + sin(f.t * .6f + i) * f.r * .3f
            val y = lerp(f.h * 1.1f, -f.h * .1f, life)
            val size = f.r * (.07f + .13f * rnd(i, 2)) * smooth(0f, .15f, life) * smooth(1f, .85f, life)
            val col = cols[i % 5]
            cookie(path, x, y, size, 4 + i % 5, 5 + i % 4, smooth(.35f, .65f, .5f + .5f * sin(f.t + i)), .11f, f.t * (rnd(i, 3) - .5f) * 2.4f)
            c.drawPath(path, vertical(y - size, y + size, mixColor(col, WHITE, .2f), mixColor(col, BLACK, .3f)))
            fill.shader = null
        }
        glow(c, f.cx, f.cy, r * 2.5f, p.v1, .34f)
        val morph = smooth(.38f, .62f, .5f + .5f * sin(f.t * .7f))
        cookie(path, f.cx, f.cy, r * 1.40f, 8, 11, morph, .055f, -f.t * .22f)
        c.drawPath(path, vertical(f.cy - r * 1.4f, f.cy + r * 1.4f, mixColor(p.v2, p.tertiaryContainer, .45f), p.tertiaryContainer))
        cookie(path, f.cx, f.cy, r * 1.17f * (1 + .015f * sin(f.t * 2)), 12, 9, morph, .045f, f.t * .3f)
        c.drawPath(path, vertical(f.cy - r * 1.2f, f.cy + r * 1.2f, mixColor(p.primaryContainer, p.v1, .45f), p.deep))
        fill.shader = null
        c.drawPath(path, stroke(WHITE, .22f, r * .012f))

        val rr = r * .86f
        val sweep = TAU * f.level * f.intro
        c.drawCircle(f.cx, f.cy, rr, stroke(BLACK, .25f, r * .085f))
        path.rewind()
        var a = 0f
        while (a <= sweep) {
            val w = rr + sin(a * 16 - f.t * 4) * r * .032f * smooth(0f, .3f, a) * smooth(sweep, sweep - .3f, a)
            val x = f.cx + cos(a - TAU / 4) * w
            val y = f.cy + sin(a - TAU / 4) * w
            if (a == 0f) path.moveTo(x, y) else path.lineTo(x, y)
            a += .03f
        }
        c.drawPath(path, light(p.v1, .3f, r * .17f))
        c.drawPath(path, stroke(p.primary, 1f, r * .075f))
        val e = sweep - TAU / 4
        glow(c, f.cx + cos(e) * rr, f.cy + sin(e) * rr, r * .3f, p.v2, .8f)
        dot(c, f.cx + cos(e) * rr, f.cy + sin(e) * rr, r * .055f, WHITE, 1f)
    }
}

class RippleBloom : Renderer() {
    override fun draw(c: Canvas, f: Frame) {
        val p = f.palette
        val far = hypot(f.w, f.h) * .62f
        glow(c, f.cx, f.cy, f.r * 2.6f * f.intro, p.v1, .42f + .08f * sin(f.t * 2))
        for (i in 0 until 5) {
            val age = f.t * .38f - i * .2f
            if (age < 0) continue
            val k = fract(age)
            val e = easeOut(k)
            val a = (1 - k) * (1 - k)
            val col = when (i % 3) { 0 -> p.v1; 1 -> p.v2; else -> p.v3 }
            val d = f.r * .7f + far * e
            // Fast rings smear outwards, slow ones sharpen.
            val smear = far * (easeOut(k) - easeOut((k - f.shutter * .38f).coerceAtLeast(0f)))
            halo(c, f.cx, f.cy, d - smear * .4f, col, (a * .85f).coerceAtMost(1f), f.r * .34f * (1 - k) + smear)
            c.drawCircle(f.cx, f.cy, d, stroke(mixColor(col, WHITE, .55f), a, f.r * .035f * (1 - k) + 1))
            for (j in 0 until count(30, f)) {
                val ang = rnd(j, i + 9) * TAU
                val rate = .82f + .34f * rnd(j, i + 20)
                val tw = .35f + .65f * max(0f, sin((f.t * 1.7f + rnd(j, i + 31)) * TAU))
                trail(c, k, .05f + f.shutter * .6f, 3, if (j % 3 == 0) WHITE else col, a * tw, f.r * .022f * (1 + rnd(j, 5))) { q ->
                    val dd = f.r * .7f + far * easeOut(q.coerceAtLeast(0f)) * rate
                    at(f.cx + cos(ang + q * .5f) * dd, f.cy + sin(ang + q * .5f) * dd)
                }
            }
        }
        core(c, f, f.r * .93f * f.pop)
        gauge(c, f, f.r * .93f * f.pop, f.r * .06f)
    }
}

class Lightning : Renderer() {
    private val xs = FloatArray(14)
    private val ys = FloatArray(14)

    override fun draw(c: Canvas, f: Frame) {
        val p = f.palette
        val strike = exp(-fract(f.t * .75f) * 6f)
        glow(c, f.cx, f.cy, f.r * (2.9f + strike), p.v1, .32f + .45f * strike)
        core(c, f, f.r * .88f * f.pop)
        // Each bolt lives for a few flickers: it strikes white, then cools and thins.
        for (i in 0 until count(9, f)) {
            val rate = 3.2f + 1.4f * rnd(i, 7)
            val clock = f.t * rate + rnd(i, 8)
            val seed = clock.toInt() * 13 + i * 131
            val age = fract(clock)
            if (rnd(seed, 1) < .18f) continue
            val long = i < 4
            val a = f.intro * (1 - age).pow(1.6f) * (.75f + .25f * rnd((f.t * 40).toInt(), i))
            val a0 = rnd(seed, 2) * TAU
            val a1 = if (long) a0 + (rnd(seed, 3) - .5f) * .8f else a0 + (.5f + rnd(seed, 3) * .9f) * if (i % 2 == 0) 1 else -1
            val d1 = if (long) f.r * (2f + rnd(seed, 4) * 1.6f) else f.r * 1.12f
            val col = if (i % 3 == 1) p.v2 else p.v1
            val shape = seed + (f.t * 24).toInt() / 3
            bolt(f.cx + cos(a0) * f.r * .9f, f.cy + sin(a0) * f.r * .9f, f.cx + cos(a1) * d1, f.cy + sin(a1) * d1, shape, f.r * if (long) .20f else .12f, if (long) 3 else 1)
            neon(c, col, a, f.r * (if (long) .024f else .018f) * (1.3f - .6f * age), 1f)
            glow(c, xs[0], ys[0], f.r * .42f, col, a)
            if (long) glow(c, xs[12], ys[12], f.r * .3f, col, a * .7f)
        }
        // Sparks thrown off the ring
        for (i in 0 until count(26, f)) {
            val k = fract(f.t * (.9f + rnd(i, 1)) + rnd(i))
            val seed = (f.t * (.9f + rnd(i, 1)) + rnd(i)).toInt() * 31 + i
            val a0 = rnd(seed, 2) * TAU
            trail(c, k, .06f + f.shutter * 1.5f, 3, if (i % 3 == 0) p.v2 else p.v1, (1 - k) * f.intro, f.r * .018f) { q ->
                val s = q.coerceAtLeast(0f)
                val d = f.r * (.95f + .85f * easeOut(s) * (.4f + rnd(seed, 3)))
                at(f.cx + cos(a0) * d, f.cy + sin(a0) * d + f.r * .5f * s * s)
            }
        }
        gauge(c, f, f.r * .95f, f.r * .045f)
    }

    private fun bolt(x0: Float, y0: Float, x1: Float, y1: Float, seed: Int, jitter: Float, forks: Int) {
        val len = hypot(x1 - x0, y1 - y0).coerceAtLeast(1f)
        val ux = (x1 - x0) / len
        val uy = (y1 - y0) / len
        path.rewind()
        for (i in 0..12) {
            val k = i / 12f
            val o = ((rnd(seed, i) - .5f) * 1.7f + noise(k * 3, seed) * .8f) * jitter * sin(k * TAU / 2)
            xs[i] = lerp(x0, x1, k) - uy * o
            ys[i] = lerp(y0, y1, k) + ux * o
            if (i == 0) path.moveTo(xs[0], ys[0]) else path.lineTo(xs[i], ys[i])
        }
        for (b in 0 until forks) {
            val from = 3 + (rnd(seed, b + 50) * 7).toInt()
            val side = if (rnd(seed, b + 60) < .5f) -1 else 1
            var x = xs[from]
            var y = ys[from]
            path.moveTo(x, y)
            for (j in 1..4) {
                val turn = side * (.7f + .5f * (rnd(seed, b * 9 + j + 70) - .5f))
                val step = len * .07f * (1.2f - j * .15f)
                x += (ux * cos(turn) - uy * sin(turn)) * step + (rnd(seed, b * 9 + j + 90) - .5f) * jitter * .7f
                y += (ux * sin(turn) + uy * cos(turn)) * step + (rnd(seed, b * 9 + j + 110) - .5f) * jitter * .7f
                path.lineTo(x, y)
            }
        }
    }
}

class Vortex : Renderer() {
    override fun draw(c: Canvas, f: Frame) {
        val p = f.palette
        val far = max(f.w, f.h) * .62f
        glow(c, f.cx, f.cy, f.r * 2.4f, p.v1, .5f * f.intro)
        for (i in 0 until count(210, f)) {
            val speed = .10f + .10f * rnd(i, 1)
            val k = fract(rnd(i) + f.t * speed)
            val a0 = rnd(i, 2) * TAU
            val col = when (i % 7) { 0, 3 -> p.v1; 1, 4 -> p.v2; 6 -> WHITE; else -> p.v3 }
            // Faster near the centre, so trails stretch as particles fall in.
            trail(c, k, speed * (.10f + f.shutter * 2.2f), 4, col, half(sin(k * TAU / 2)) * f.intro * .95f, f.r * (.012f + .026f * rnd(i, 4) * (.5f + k))) { q ->
                val s = q.coerceAtLeast(0f)
                val d = lerp(far, f.r * .92f, sqrt(s))
                val a = a0 + s * s * 7.5f
                at(f.cx + cos(a) * d, f.cy + sin(a) * d * .96f)
            }
        }
        core(c, f, f.r * .88f * f.pop)
        gauge(c, f, f.r * .90f, f.r * .055f)
    }
}

class Tide : Renderer() {
    private fun surface(u: Float, l: Int, f: Frame, top: Float): Float {
        val amp = f.r * (.17f - .03f * l) * (1 + 1.6f * exp(-f.t * 1.4f))
        return top - (2 - l) * f.r * .11f +
            amp * (wave(u * (1.1f + .35f * l) + f.t * (.26f + .11f * l) + l * .3f) * .7f + wave(u * 2.7f - f.t * .34f + l) * .3f)
    }

    override fun draw(c: Canvas, f: Frame) {
        val p = f.palette
        val top = lerp(f.h * 1.08f, f.h * (1 - f.level * .94f), f.intro)
        glow(c, f.w * .5f, top, f.w * .9f, p.v1, .30f)
        for (l in 0 until 3) {
            path.rewind()
            path.moveTo(0f, f.h)
            for (i in 0..64) path.lineTo(i / 64f * f.w, surface(i / 64f, l, f, top))
            path.lineTo(f.w, f.h)
            path.close()
            val col = when (l) { 0 -> p.v2; 1 -> p.v3; else -> p.v1 }
            val body = if (l == 2) vertical(top, f.h, mixColor(col, p.primaryContainer, .25f), p.deep)
            else vertical(top, f.h, mixColor(col, p.deep, .45f - .1f * l), p.deep)
            c.drawPath(path, body)
            fill.shader = null
            path.rewind()
            for (i in 0..64) {
                val y = surface(i / 64f, l, f, top)
                if (i == 0) path.moveTo(0f, y) else path.lineTo(i / 64f * f.w, y)
            }
            c.drawPath(path, light(col, .35f, f.r * .11f))
            c.drawPath(path, stroke(mixColor(col, WHITE, .65f), if (l == 2) .95f else .6f, f.r * .022f))
        }
        // Light shafts reaching down from the surface
        for (i in 0 until 6) {
            val x = f.w * (i + .5f) / 6 + sin(f.t * .5f + i * 2) * f.r * .3f
            val a = (.10f + .06f * sin(f.t * .9f + i * 1.7f)) * f.intro
            path.rewind()
            path.moveTo(x - f.r * .08f, top + f.r * .1f)
            path.lineTo(x + f.r * .08f, top + f.r * .1f)
            path.lineTo(x + f.r * .55f, top + f.h * .55f)
            path.lineTo(x + f.r * .10f, top + f.h * .55f)
            path.close()
            fill.color = WHITE
            fill.shader = LinearGradient(0f, top, 0f, top + f.h * .5f, WHITE.withAlpha(a), 0xFFFFFF, Shader.TileMode.CLAMP)
            c.drawPath(path, fill)
            fill.shader = null
        }
        for (i in 0 until count(46, f)) {
            val k = fract(rnd(i) + f.t * (.08f + .14f * rnd(i, 1)))
            val y = lerp(f.h, top + f.r * .1f, k)
            val x = f.w * rnd(i, 2) + sin(f.t * 2.4f + i) * f.r * .07f
            val r = f.r * (.015f + .06f * rnd(i, 3) * rnd(i, 3)) * (.6f + .6f * k)
            val a = sin(k * TAU / 2)
            dot(c, x, y, r, p.primary, .22f * a)
            c.drawCircle(x, y, r, stroke(WHITE, .6f * a, r * .16f))
            dot(c, x - r * .35f, y - r * .35f, r * .22f, WHITE, .9f * a)
        }
        // Droplets thrown up as the wave arrives
        if (f.t < 2.2f) for (i in 0 until count(24, f)) {
            val t0 = .45f + rnd(i, 1) * .4f
            val s = f.t - t0
            if (s < 0 || s > 1.4f) continue
            val x0 = f.w * rnd(i, 2)
            trail(c, s, f.shutter, 3, p.v1, 1 - s / 1.4f, f.r * (.02f + .04f * rnd(i, 3))) { q ->
                at(x0 + (rnd(i, 4) - .5f) * f.r * 1.4f * q, top - f.r * (2.6f * rnd(i, 5) + 1f) * q + f.r * 2.6f * q * q)
            }
        }
    }
}

class HyperRing : Renderer() {
    override fun draw(c: Canvas, f: Frame) {
        val p = f.palette
        val n = 90
        val r = f.r * 1.06f * lerp(.7f, 1f, f.pop)
        glow(c, f.cx, f.cy, f.r * 2.5f, p.v1, .38f * f.intro)
        core(c, f, r * .93f)
        val lit = f.level * n * f.intro
        val head = fract(f.t * .30f) * lit
        for (i in 0 until n) {
            val a = i / n.toFloat() * TAU - TAU / 4
            val on = i < lit
            val d = head - i
            val flare = if (on && d >= 0) exp(-d * (.22f / (1 + f.shutter * 8))) else 0f
            val len = r * ((if (i % 5 == 0) .19f else .13f) + .09f * flare)
            val col = if (on) mixColor(p.v1, p.v2, i / n.toFloat()) else p.onSurface
            val x0 = f.cx + cos(a) * r
            val y0 = f.cy + sin(a) * r
            val x1 = f.cx + cos(a) * (r + len)
            val y1 = f.cy + sin(a) * (r + len)
            if (on) c.drawLine(x0, y0, x1, y1, light(col, .22f + .4f * flare, r * .055f))
            c.drawLine(x0, y0, x1, y1, stroke(if (on) mixColor(col, WHITE, .15f + .85f * flare) else col, if (on) 1f else .22f, r * .021f))
        }
        for (k in 0 until 3) {
            val rr = r * (.88f - k * .07f)
            val dir = if (k % 2 == 0) 1 else -1
            val spin = f.t * 58 * dir * (1 + k * .5f)
            // A rotating arc with a fading tail: motion blur without extra passes.
            val steps = 8
            for (s in 0 until steps) {
                val fade = 1 - s / steps.toFloat()
                rect.set(f.cx - rr, f.cy - rr, f.cx + rr, f.cy + rr)
                c.drawArc(rect, spin - dir * s * 11f, 11.5f, false, light(if (k == 1) p.v2 else p.v1, fade * fade * f.intro, r * .018f))
                c.drawArc(rect, spin + 180 - dir * s * 7f, 7.5f, false, light(WHITE, .5f * fade * fade * f.intro, r * .010f))
            }
        }
        val rr = r * 1.36f
        rect.set(f.cx - rr, f.cy - rr, f.cx + rr, f.cy + rr)
        for (k in 0 until 4) {
            c.drawArc(rect, k * 90f + 14 - f.t * 12, 62f, false, stroke(p.onSurface, .4f * f.intro, r * .009f))
            val a = Math.toRadians((k * 90 + 14 - f.t * 12).toDouble()).toFloat()
            spark(c, f.cx + cos(a) * rr, f.cy + sin(a) * rr, r * .016f, p.v2, f.intro)
        }
    }
}

class Warp : Renderer() {
    override fun draw(c: Canvas, f: Frame) {
        val p = f.palette
        val far = hypot(f.w, f.h) * .75f
        // Starts at full speed and settles into a cruise.
        val rush = 1 + 2.6f * exp(-f.t * 1.6f)
        val travel = f.t + 2.6f / 1.6f * (1 - exp(-f.t * 1.6f))
        glow(c, f.cx, f.cy, f.r * 2.8f, p.v1, .45f * f.intro)
        for (i in 0 until count(200, f)) {
            val speed = .22f + .3f * rnd(i, 2)
            val k = fract(rnd(i) + travel * speed)
            val a = rnd(i, 1) * TAU + f.t * .05f
            val lane = f.r * (.9f + .35f * rnd(i, 4))
            val col = when (i % 6) { 0, 4 -> p.v1; 1 -> p.v2; 2 -> p.v3; else -> WHITE }
            val z0 = k * k * k
            val z1 = (k - speed * rush * (.05f + f.shutter)).coerceAtLeast(0f).let { it * it * it }
            val x0 = f.cx + cos(a) * (lane + far * z0)
            val y0 = f.cy + sin(a) * (lane + far * z0)
            val x1 = f.cx + cos(a) * (lane + far * z1)
            val y1 = f.cy + sin(a) * (lane + far * z1)
            val al = smooth(0f, .35f, k) * f.intro
            val w = f.r * (.006f + .034f * z0 + .007f * rnd(i, 3))
            c.drawLine(x0, y0, x1, y1, light(col, al * .35f, w * 2.6f))
            c.drawLine(x0, y0, lerp(x0, x1, .6f), lerp(y0, y1, .6f), stroke(mixColor(col, WHITE, .4f), al, w))
        }
        for (i in 0 until 3) {
            val k = fract(f.t * .45f + i / 3f)
            halo(c, f.cx, f.cy, f.r * (.95f + 2.4f * k * k), p.v2, (1 - k) * .7f * f.intro, f.r * (.05f + .22f * k))
        }
        core(c, f, f.r * .9f * f.pop)
        gauge(c, f, f.r * .92f, f.r * .055f)
    }
}

class DataRain : Renderer() {
    private val glyphs = "01ｱｲｳｴｵｶｷｸｹｺｻｼｽｾｿﾀﾁﾂﾃﾄﾅﾆﾇﾈﾉﾊﾋﾌﾍﾎ+=%".map { it.toString() }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.MONOSPACE; textAlign = Paint.Align.CENTER }

    override fun draw(c: Canvas, f: Frame) {
        // A far, dim, slow layer behind a near, bright, fast one
        layer(c, f, 26f, .42f, .55f, 40)
        layer(c, f, 15f, 1f, 1f, 0)
        core(c, f, f.r * .9f * f.pop)
        gauge(c, f, f.r * .92f, f.r * .05f)
    }

    private fun layer(c: Canvas, f: Frame, across: Float, alpha: Float, speed: Float, salt: Int) {
        val p = f.palette
        val size = (f.w / (across * sqrt(f.density).coerceIn(.6f, 1.4f))).coerceAtLeast(5f)
        text.textSize = size * .95f
        val cols = (f.w / size).toInt() + 1
        val rows = (f.h / size).toInt() + 2
        for (x in 0 until cols) {
            val s = x + salt
            if (rnd(s, 7) < .18f) continue
            val v = (5f + 10f * rnd(s, 1)) * speed
            val len = 8 + (rnd(s, 2) * 12).toInt()
            val head = (f.t * v + rnd(s) * (rows + len)) % (rows + len)
            val base = when (s % 5) { 0 -> p.v2; 3 -> p.v3; else -> p.v1 }
            val gx = x * size + size / 2
            for (k in 0 until len) {
                val row = head.toInt() - k
                if (row < 0 || row > rows) continue
                val g = glyphs[(rnd(s * 97 + row, (f.t * (if (k == 0) 14 else 2) + rnd(s, row) * 5).toInt()) * glyphs.size).toInt() % glyphs.size]
                val fade = 1 - k / len.toFloat()
                val gy = row * size
                val hot = if (k == 0) 1f else if (k == 1) .5f else 0f
                text.color = mixColor(base, WHITE, hot).withAlpha(fade * fade.pow(.4f) * alpha * f.intro)
                c.drawText(g, gx, gy, text)
                if (k == 0) {
                    // The falling head leaves a smear above itself.
                    glow(c, gx, gy - size * .35f, size * 1.5f, base, .75f * alpha * f.intro)
                    c.drawLine(gx, gy - size * .4f, gx, gy - size * (1.2f + v * f.shutter * 2), light(base, .4f * alpha * f.intro, size * .34f))
                }
            }
        }
    }
}

class Pulse : Renderer() {
    private fun beat(x: Float): Float {
        fun bump(c: Float, w: Float) = exp(-((x - c) / w) * ((x - c) / w))
        return .14f * bump(.22f, .035f) - .16f * bump(.35f, .014f) + 1f * bump(.39f, .017f) - .32f * bump(.43f, .016f) + .24f * bump(.60f, .05f)
    }

    override fun draw(c: Canvas, f: Frame) {
        val p = f.palette
        val head = fract(f.t * .34f)
        val phase = fract(head * 2)
        val beatNow = beat(phase).coerceAtLeast(0f)
        val after = if (phase > .39f) exp(-(phase - .39f) * 7) else exp(-(phase + .61f) * 7)
        glow(c, f.cx, f.cy, f.r * (2.2f + .5f * after), p.v1, .30f + .40f * after)
        // Every beat sends a shock ring out.
        for (i in 0 until 2) {
            val k = fract(phase - .39f + 1).let { if (i == 0) it else it + 1 } / 2
            halo(c, f.cx, f.cy, f.r * (.95f + 2.1f * easeOut(k)), if (i == 0) p.v1 else p.v2, (1 - k) * (1 - k) * .95f * f.intro, f.r * (.24f * (1 - k) + .02f))
        }
        val y0 = f.cy + f.r * 1.75f
        val n = 240
        fun y(u: Float) = y0 - beat(fract(u * 2)) * f.r * .62f
        for (i in 0 until n) {
            val u = i / n.toFloat()
            val age = fract(head - u)
            val a = (1 - age / .92f).coerceIn(0f, 1f)
            if (a <= 0) continue
            val u2 = (i + 1) / n.toFloat()
            c.drawLine(u * f.w, y(u), u2 * f.w, y(u2), light(p.v1, a * a * .30f, f.r * .15f))
            c.drawLine(u * f.w, y(u), u2 * f.w, y(u2), stroke(mixColor(mixColor(p.v2, p.v1, a), WHITE, a.pow(6) * .8f), a.pow(1.5f), f.r * .034f))
        }
        val hy = y(head)
        glow(c, head * f.w, hy, f.r * .5f, p.v1, 1f)
        dot(c, head * f.w, hy, f.r * .045f, WHITE, 1f)
        val rr = f.r * (.93f + .06f * after) * f.pop
        core(c, f, rr)
        gauge(c, f, rr, f.r * .06f)
    }
}

class Orbit : Renderer() {
    override fun draw(c: Canvas, f: Frame) {
        val p = f.palette
        for (i in 0 until count(80, f)) {
            val tw = .35f + .65f * (.5f + .5f * sin(f.t * (1 + 2 * rnd(i, 5)) + i))
            dot(c, f.w * rnd(i, 1), f.h * rnd(i, 2), f.r * .008f * (1 + 1.5f * rnd(i, 3)), WHITE, tw * f.intro)
        }
        glow(c, f.cx, f.cy, f.r * 2.1f, p.v1, .5f * f.intro)
        val cols = intArrayOf(p.v1, p.v2, mixColor(p.v1, p.v2, .5f), p.v3)
        // Far halves first, then the core, then the near halves, so planets pass behind it.
        for (pass in 0..1) {
            if (pass == 1) {
                core(c, f, f.r * .74f * f.pop)
                gauge(c, f, f.r * .74f * f.pop, f.r * .045f)
            }
            for (o in 0 until 4) {
                val a = f.r * (1.02f + o * .25f) * f.intro
                val b = a * (.32f + .05f * o)
                c.save()
                c.rotate(-24f + o * 17f + sin(f.t * .25f + o) * 6, f.cx, f.cy)
                rect.set(f.cx - a, f.cy - b, f.cx + a, f.cy + b)
                c.drawArc(rect, if (pass == 0) 180f else 0f, 180f, false, stroke(cols[o], if (pass == 0) .28f else .65f, f.r * .009f))
                val spin = 1.5f - o * .24f
                val ang = f.t * spin + o * 1.9f
                if ((sin(ang) >= 0) == (pass == 1)) {
                    val size = f.r * (.075f + .022f * o) * (1 + .3f * sin(ang))
                    trail(c, ang, .5f + f.shutter * 5, 10, cols[o], .8f, size * 1.1f) { q -> at(f.cx + cos(q) * a, f.cy + sin(q) * b) }
                    glow(c, px, py, size * 3.6f, cols[o], .7f)
                    val x = px
                    val y = py
                    orb(c, x, y, size, cols[o])
                    if (o == 2) {
                        rect.set(x - size * 1.9f, y - size * .5f, x + size * 1.9f, y + size * .5f)
                        c.drawArc(rect, 0f, 180f, false, stroke(mixColor(cols[o], WHITE, .5f), .95f, size * .2f))
                    }
                }
                c.restore()
            }
        }
    }
}

class Fireworks : Renderer() {
    override fun draw(c: Canvas, f: Frame) {
        val p = f.palette
        val cols = intArrayOf(p.v1, p.v2, p.v3, mixColor(p.v1, p.v2, .5f))
        for (s in 0 until 6) {
            val cycle = f.t * .46f + s * .167f + .2f
            val k = fract(cycle)
            val seed = cycle.toInt() * 17 + s * 101
            val x = f.w * (.12f + .76f * rnd(seed, 1))
            val y = f.h * (.10f + .60f * rnd(seed, 2))
            val col = cols[(rnd(seed, 3) * 4).toInt().coerceAtMost(3)]
            val alt = cols[(rnd(seed, 4) * 4).toInt().coerceAtMost(3)]
            if (k < .28f) {
                trail(c, k / .28f, .16f + f.shutter * 2, 6, col, 1f, f.r * .034f) { q ->
                    val e = easeOut(q.coerceAtLeast(0f))
                    at(x + sin(q * 9) * f.r * .03f + (1 - e) * f.r * .3f * (rnd(seed, 6) - .5f), lerp(f.h * 1.02f, y, e))
                }
                glow(c, px, py, f.r * .22f, col, .8f)
                continue
            }
            val b = (k - .28f) / .72f
            val fade = (1 - b).pow(1.5f)
            glow(c, x, y, f.r * 2.4f, col, exp(-b * 10))
            glow(c, x, y, f.r * .9f, WHITE, exp(-b * 18))
            val m = count(58, f)
            for (i in 0 until m) {
                val a = i / m.toFloat() * TAU + rnd(seed, 5)
                // Points on a sphere seen from the side, so the burst has depth.
                val spread = half(1 - (rnd(i, seed) * 2 - 1).pow(2)) * .75f + .25f
                val twinkle = if (b > .5f) .45f + .55f * rnd(i, (f.t * 22).toInt()) else 1f
                val pc = if (i % 7 == 0) WHITE else if (i % 3 == 0) alt else col
                trail(c, b, .09f + f.shutter * .9f, 4, pc, fade * twinkle, f.r * .026f * (1 - b * .55f)) { q ->
                    val s2 = q.coerceAtLeast(0f)
                    val d = f.r * 1.75f * spread * (1 - (1 - s2).pow(4))
                    at(x + cos(a) * d, y + sin(a) * d + f.r * .85f * s2 * s2)
                }
            }
        }
        core(c, f, f.r * .86f * f.pop)
        gauge(c, f, f.r * .88f, f.r * .055f)
    }
}

class PowerStream : Renderer() {
    override fun draw(c: Canvas, f: Frame) {
        val p = f.palette
        val bottom = f.h * 1.02f
        val end = f.cy + f.r * .94f
        glow(c, f.cx, bottom, f.r * 2.2f, p.v1, .95f * f.intro)
        glow(c, f.cx, bottom, f.r * .9f, WHITE, .5f * f.intro)
        val lanes = count(15, f)
        for (l in 0 until lanes) {
            val u = if (lanes == 1) 0f else l / (lanes - 1f) * 2 - 1
            fun x(k: Float) = f.cx + u * f.r * (.10f + 1.05f * sin(k * TAU / 2) + .05f * sin(k * 9 + f.t * 2.4f + l)) * (1 - .45f * k)
            fun y(k: Float) = lerp(bottom, end, k)
            val col = mixColor(p.v1, p.v2, abs(u))
            path.rewind()
            path.moveTo(x(0f), y(0f))
            for (i in 1..28) path.lineTo(x(i / 28f), y(i / 28f))
            c.drawPath(path, light(col, .16f * f.intro, f.r * .05f))
            c.drawPath(path, stroke(col, .42f * f.intro, f.r * .010f))
            for (b in 0 until 3) {
                val speed = .44f + .22f * rnd(l, b)
                val k = fract(f.t * speed + rnd(l, b + 9))
                if (f.t * .9f < k) continue
                val s = k * k * .5f + k * .5f
                trail(c, s, speed * (.13f + f.shutter * 2.4f), 7, col, 1f, f.r * .036f) { q -> at(x(q.coerceAtLeast(0f)), y(q.coerceAtLeast(0f))) }
                glow(c, px, py, f.r * .17f, col, .9f)
            }
        }
        val hit = .5f + .5f * sin(f.t * 9)
        glow(c, f.cx, f.cy, f.r * 2.1f, p.v1, (.42f + .12f * hit) * f.intro)
        glow(c, f.cx, f.cy + f.r * .9f, f.r * .9f, p.v2, (.6f + .3f * hit) * f.intro)
        core(c, f, f.r * .93f * f.pop)
        // Fills from the bottom, where the current arrives.
        rect.set(f.cx - f.r * .93f, f.cy - f.r * .93f, f.cx + f.r * .93f, f.cy + f.r * .93f)
        val half = 180 * f.level * f.intro
        c.drawCircle(f.cx, f.cy, f.r * .93f, stroke(p.onSurface, .18f, f.r * .06f))
        c.drawArc(rect, 90 - half, half * 2, false, light(p.v1, .22f, f.r * .18f))
        line.shader = LinearGradient(0f, f.cy + f.r, 0f, f.cy - f.r, p.v1, p.v2, Shader.TileMode.CLAMP)
        c.drawArc(rect, 90 - half, half * 2, false, stroke(WHITE, 1f, f.r * .06f))
        line.shader = null
        for (s in intArrayOf(-1, 1)) {
            val a = Math.toRadians(90.0 + s * half).toFloat()
            spark(c, f.cx + cos(a) * f.r * .93f, f.cy + sin(a) * f.r * .93f, f.r * .03f, p.v2, f.intro)
        }
    }
}

class Minimal : Renderer() {
    override fun draw(c: Canvas, f: Frame) {
        val p = f.palette
        val half = f.r * 1.2f * f.pop
        val y = f.cy + f.r * .64f
        val w = f.r * .045f
        c.drawLine(f.cx - half, y, f.cx + half, y, stroke(BLACK, .3f, w * 1.3f))
        c.drawLine(f.cx - half, y, f.cx + half, y, stroke(p.onSurface, .24f, w))
        val x = f.cx - half + 2 * half * f.level * f.intro
        c.drawLine(f.cx - half, y, x, y, light(p.v1, .25f, w * 3.4f))
        line.shader = LinearGradient(f.cx - half, 0f, x.coerceAtLeast(f.cx - half + 1), 0f, p.v1, p.v2, Shader.TileMode.CLAMP)
        c.drawLine(f.cx - half, y, x, y, stroke(WHITE, 1f, w))
        line.shader = null
        // One quiet glint travelling along the charge
        val k = fract(f.t * .4f) * 1.4f - .1f
        for (i in 0 until 12) {
            val g = k - i * .02f
            if (g > 0 && g < 1) glow(c, lerp(f.cx - half, x, g), y, w * 1.7f, WHITE, .5f * (1 - i / 12f))
        }
        glow(c, x, y, f.r * (.34f + .06f * sin(f.t * 2.4f)), p.v2, .9f)
        dot(c, x, y, w * .8f, WHITE, 1f)
        // Its reflection, so the line sits on something.
        fill.color = WHITE
        fill.shader = RadialGradient(f.cx, y, half.coerceAtLeast(1f), p.v1.withAlpha(.16f), 0, Shader.TileMode.CLAMP)
        rect.set(f.cx - half, y + w, f.cx + half, y + f.r * .5f)
        c.drawOval(rect, fill)
        fill.shader = null
    }
}
