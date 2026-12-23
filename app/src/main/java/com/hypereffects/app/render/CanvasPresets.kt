package com.hypereffects.app.render

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/** Rounded polygon with [n] lobes, the Material 3 "cookie". */
private fun Renderer.lobes(p: android.graphics.Path, x: Float, y: Float, r: Float, n: Int, depth: Float, rot: Float) {
    p.rewind()
    for (i in 0..180) {
        val a = i / 180f * TAU
        val rr = r * (1 - depth + depth * cos(a * n))
        val px = x + cos(a + rot) * rr
        val py = y + sin(a + rot) * rr
        if (i == 0) p.moveTo(px, py) else p.lineTo(px, py)
    }
    p.close()
}

class MaterialYou : Renderer() {
    override fun draw(c: Canvas, f: Frame) {
        val p = f.palette
        val r = f.r * f.intro
        if (r < 1) return
        for (i in 0 until count(9, f)) {
            val life = fract(f.t * .09f + rnd(i))
            val x = f.w * rnd(i, 1) + sin(f.t * .4f + i) * f.r * .2f
            val y = lerp(f.h * 1.08f, -f.h * .08f, life)
            lobes(path, x, y, f.r * (.09f + .13f * rnd(i, 2)), 4 + i % 5, .10f, f.t * (rnd(i, 3) - .5f))
            fill.color = listOf(p.primary, p.tertiary, p.secondary)[i % 3].withAlpha(.24f * sin(life * TAU / 2))
            c.drawPath(path, fill)
        }
        lobes(path, f.cx, f.cy, r * 1.30f, 9, .055f, -f.t * .14f)
        fill.color = p.tertiaryContainer.withAlpha(.55f)
        c.drawPath(path, fill)
        lobes(path, f.cx, f.cy, r * 1.13f * (1 + .012f * sin(f.t * 2)), 12, .045f, f.t * .22f)
        fill.color = p.primaryContainer.withAlpha(1f)
        c.drawPath(path, fill)

        val rr = r * .84f
        val sweep = TAU * f.level * f.intro
        c.drawCircle(f.cx, f.cy, rr, stroke(p.onSurface, .14f, r * .05f))
        path.rewind()
        var a = 0f
        while (a <= sweep) {
            val w = rr + sin(a * 16 - f.t * 3) * r * .026f
            val x = f.cx + cos(a - TAU / 4) * w
            val y = f.cy + sin(a - TAU / 4) * w
            if (a == 0f) path.moveTo(x, y) else path.lineTo(x, y)
            a += .03f
        }
        c.drawPath(path, stroke(p.primary, 1f, r * .07f))
    }
}

class RippleBloom : Renderer() {
    override fun draw(c: Canvas, f: Frame) {
        val p = f.palette
        val far = hypot(f.w, f.h) * .62f
        glow(c, f.cx, f.cy, f.r * 2.2f * f.intro, p.primary, .30f + .06f * sin(f.t * 2))
        for (i in 0 until 4) {
            val age = f.t * .42f - i * .25f
            if (age < 0) continue
            val k = fract(age)
            val e = easeOut(k)
            val a = (1 - k) * (1 - k)
            val col = if (i % 2 == 0) p.primary else p.tertiary
            c.drawCircle(f.cx, f.cy, f.r * .55f + far * e, stroke(col, a * .22f, f.r * .55f * (1 - k) + 2))
            c.drawCircle(f.cx, f.cy, f.r * .55f + far * e, stroke(col, a * .85f, f.r * .05f * (1 - k) + 1))
            for (j in 0 until count(34, f)) {
                val ang = rnd(j, i + 9) * TAU
                val d = f.r * .55f + far * e * (.86f + .28f * rnd(j, i + 20))
                val tw = max(0f, sin((f.t * 1.7f + rnd(j, i + 31)) * TAU))
                dot(c, f.cx + cos(ang) * d, f.cy + sin(ang) * d, f.r * .014f * (1 + rnd(j, 5)), -1, a * tw)
            }
        }
        dot(c, f.cx, f.cy, f.r * .92f * f.intro, p.primaryContainer, .9f)
        rect.set(f.cx - f.r * .92f, f.cy - f.r * .92f, f.cx + f.r * .92f, f.cy + f.r * .92f)
        c.drawArc(rect, -90f, 360 * f.level * f.intro, false, stroke(p.primary, 1f, f.r * .04f))
    }
}

class Lightning : Renderer() {
    override fun draw(c: Canvas, f: Frame) {
        val p = f.palette
        val step = (f.t * 11).toInt()
        val flash = exp(-fract(f.t * .8f) * 5f)
        glow(c, f.cx, f.cy, f.r * (2.5f + flash * .7f), p.primary, .30f + .30f * flash)
        c.drawCircle(f.cx, f.cy, f.r * f.intro, stroke(p.primary, .35f, f.r * .015f))
        for (i in 0 until count(9, f)) {
            val seed = step / 2 + i * 131
            if (rnd(seed, 1) < .28f) continue
            val a0 = rnd(seed, 2) * TAU
            val long = i < 3
            val x0 = f.cx + cos(a0) * f.r
            val y0 = f.cy + sin(a0) * f.r
            val a1 = if (long) a0 + (rnd(seed, 3) - .5f) * .7f else a0 + .7f + rnd(seed, 3) * 1.5f
            val d1 = if (long) f.r * (1.9f + rnd(seed, 4) * 1.5f) else f.r
            bolt(x0, y0, f.cx + cos(a1) * d1, f.cy + sin(a1) * d1, seed + step * 7, f.r * if (long) .17f else .13f)
            val col = if (i % 3 == 1) p.tertiary else p.primary
            val a = f.intro * (.6f + .4f * rnd(step, i))
            c.drawPath(path, stroke(col, a * .20f, f.r * .11f))
            c.drawPath(path, stroke(col, a * .75f, f.r * .032f))
            c.drawPath(path, stroke(-1, a, f.r * .013f))
            glow(c, x0, y0, f.r * .28f, col, a * .8f)
        }
    }

    private fun bolt(x0: Float, y0: Float, x1: Float, y1: Float, seed: Int, jitter: Float) {
        path.rewind()
        path.moveTo(x0, y0)
        val n = 11
        val len = hypot(x1 - x0, y1 - y0).coerceAtLeast(1f)
        val nx = -(y1 - y0) / len
        val ny = (x1 - x0) / len
        for (i in 1..n) {
            val k = i / n.toFloat()
            val o = (rnd(seed, i) - .5f) * 2 * jitter * sin(k * TAU / 2)
            val x = lerp(x0, x1, k) + nx * o
            val y = lerp(y0, y1, k) + ny * o
            path.lineTo(x, y)
            if (i % 4 == 0) {
                path.lineTo(x + (x1 - x0) / len * jitter + nx * jitter * (rnd(seed, i + 40) - .5f) * 4, y + (y1 - y0) / len * jitter + ny * jitter * (rnd(seed, i + 40) - .5f) * 4)
                path.moveTo(x, y)
            }
        }
    }
}

class Aurora : Renderer() {
    override fun draw(c: Canvas, f: Frame) {
        val p = f.palette
        for (i in 0 until count(60, f)) {
            dot(c, f.w * rnd(i, 1), f.h * rnd(i, 2), f.r * (.006f + .009f * rnd(i, 3)), -1, (.25f + .35f * sin(f.t * (1 + rnd(i, 4)) + i)) * f.intro)
        }
        val cols = listOf(p.primary, p.tertiary, p.secondary)
        for (b in 0 until 3) {
            val base = f.h * (.62f - b * .10f)
            val height = f.h * (.42f + .06f * b) * f.intro
            val col = cols[b]
            line.shader = LinearGradient(0f, base - height, 0f, base, intArrayOf(col.withAlpha(0f), col.withAlpha(.20f), mixColor(col, -1, .25f).withAlpha(.50f), col.withAlpha(0f)), floatArrayOf(0f, .55f, .93f, 1f), Shader.TileMode.CLAMP)
            line.alpha = 255
            val n = 46
            val step = f.w / n
            line.strokeWidth = step * 1.9f
            line.strokeCap = Paint.Cap.BUTT
            for (i in -1..n + 1) {
                val x = i * step
                val u = i / n.toFloat()
                val off = noise(u * 2.6f + f.t * .13f + b * 9, b) * f.h * .11f + noise(u * 7 - f.t * .21f, b + 5) * f.h * .022f
                line.alpha = (150 + 105 * noise(u * 11 + f.t * .55f, b + 11)).toInt().coerceIn(20, 255)
                c.save()
                c.translate(0f, off)
                c.drawLine(x, base - height * (.75f + .25f * noise(u * 5 + f.t * .3f, b + 3)), x, base, line)
                c.restore()
            }
            line.shader = null
            line.strokeCap = Paint.Cap.ROUND
        }
        rect.set(f.cx - f.r, f.cy - f.r, f.cx + f.r, f.cy + f.r)
        c.drawArc(rect, -90f, 360f, false, stroke(-1, .14f * f.intro, f.r * .02f))
        c.drawArc(rect, -90f, 360f * f.level * f.intro, false, stroke(-1, .85f * f.intro, f.r * .025f))
    }
}

class Vortex : Renderer() {
    override fun draw(c: Canvas, f: Frame) {
        val p = f.palette
        glow(c, f.cx, f.cy, f.r * 1.9f, p.primary, .34f * f.intro)
        val far = max(f.w, f.h) * .62f
        for (i in 0 until count(230, f)) {
            val k = fract(rnd(i) + f.t * (.10f + .09f * rnd(i, 1)))
            val a0 = rnd(i, 2) * TAU
            val col = when (i % 3) { 0 -> p.primary; 1 -> p.tertiary; else -> p.secondary }
            fun at(q: Float): Pair<Float, Float> {
                val d = lerp(far, f.r * .86f, sqrt(q))
                val a = a0 + q * q * 7f
                return f.cx + cos(a) * d to f.cy + sin(a) * d
            }
            val (x, y) = at(k)
            val (x2, y2) = at((k - .022f).coerceAtLeast(0f))
            val al = sin(k * TAU / 2) * f.intro
            c.drawLine(x, y, x2, y2, stroke(col, al * .9f, f.r * (.010f + .020f * rnd(i, 4))))
        }
        dot(c, f.cx, f.cy, f.r * .86f * f.intro, p.surface, .82f)
        rect.set(f.cx - f.r * .86f, f.cy - f.r * .86f, f.cx + f.r * .86f, f.cy + f.r * .86f)
        c.drawArc(rect, -90f, 360f * f.level * f.intro, false, stroke(p.primary, 1f, f.r * .035f))
    }
}

class Tide : Renderer() {
    override fun draw(c: Canvas, f: Frame) {
        val p = f.palette
        val top = lerp(f.h * 1.05f, f.h * (1 - f.level * .94f), f.intro)
        for (l in 0 until 3) {
            val amp = f.r * (.13f - .03f * l)
            path.rewind()
            path.moveTo(0f, f.h)
            for (i in 0..48) {
                val u = i / 48f
                path.lineTo(u * f.w, top - (2 - l) * f.r * .09f + amp * (wave(u * (1.1f + .35f * l) + f.t * (.22f + .11f * l) + l * .3f) * .7f + wave(u * 2.7f - f.t * .3f + l) * .3f))
            }
            path.lineTo(f.w, f.h)
            path.close()
            val col = when (l) { 0 -> p.tertiary; 1 -> p.secondary; else -> p.primary }
            fill.shader = LinearGradient(0f, top, 0f, f.h, col.withAlpha(if (l == 2) .82f else .38f), mixColor(col, p.primaryContainer, .85f).withAlpha(if (l == 2) .92f else .4f), Shader.TileMode.CLAMP)
            fill.alpha = 255
            c.drawPath(path, fill)
            fill.shader = null
        }
        for (i in 0 until count(38, f)) {
            val k = fract(rnd(i) + f.t * (.08f + .12f * rnd(i, 1)))
            val y = lerp(f.h, top + f.r * .1f, k)
            val x = f.w * rnd(i, 2) + sin(f.t * 2 + i) * f.r * .05f
            val r = f.r * (.02f + .05f * rnd(i, 3))
            c.drawCircle(x, y, r, stroke(-1, .5f * sin(k * TAU / 2), r * .22f))
        }
    }
}

class HyperRing : Renderer() {
    override fun draw(c: Canvas, f: Frame) {
        val p = f.palette
        val n = 72
        val r = f.r * 1.05f
        glow(c, f.cx, f.cy, f.r * 2.1f, p.primary, .20f * f.intro)
        val lit = f.level * n * f.intro
        val head = fract(f.t * .33f) * n
        for (i in 0 until n) {
            val a = i / n.toFloat() * TAU - TAU / 4
            val on = i < lit
            val trail = exp(-abs(head - i) * .35f)
            val len = r * (if (i % 6 == 0) .17f else .11f)
            val col = if (on) mixColor(p.primary, p.tertiary, i / n.toFloat()) else p.onSurface
            c.drawLine(f.cx + cos(a) * r, f.cy + sin(a) * r, f.cx + cos(a) * (r + len), f.cy + sin(a) * (r + len), stroke(if (on) mixColor(col, -1, trail) else col, if (on) 1f else .16f, r * .024f))
        }
        for (k in 0 until 3) {
            val rr = r * (.90f - k * .055f)
            rect.set(f.cx - rr, f.cy - rr, f.cx + rr, f.cy + rr)
            val dir = if (k % 2 == 0) 1 else -1
            c.drawArc(rect, f.t * 40 * dir * (1 + k * .4f), 70f - k * 14, false, stroke(if (k == 1) p.tertiary else p.primary, .85f * f.intro, r * .013f))
            c.drawArc(rect, f.t * 40 * dir * (1 + k * .4f) + 180, 30f, false, stroke(p.onSurface, .35f * f.intro, r * .013f))
        }
        val rr = r * 1.30f
        rect.set(f.cx - rr, f.cy - rr, f.cx + rr, f.cy + rr)
        for (k in 0 until 4) c.drawArc(rect, k * 90f + 12 - f.t * 9, 66f, false, stroke(p.onSurface, .22f * f.intro, r * .008f))
    }
}

class Warp : Renderer() {
    override fun draw(c: Canvas, f: Frame) {
        val p = f.palette
        glow(c, f.cx, f.cy, f.r * 2f, p.primary, .28f * f.intro)
        val far = max(f.w, f.h)
        for (i in 0 until count(210, f)) {
            val k = fract(rnd(i) + f.t * (.20f + .25f * rnd(i, 1)))
            val a = rnd(i, 2) * TAU
            val z0 = k * k * k
            val z1 = (k - .035f).coerceAtLeast(0f).let { it * it * it }
            val lane = f.r * (.95f + .3f * rnd(i, 4))
            val col = when (i % 5) { 0 -> p.primary; 1 -> p.tertiary; else -> -1 }
            c.drawLine(
                f.cx + cos(a) * (lane + far * z0), f.cy + sin(a) * (lane + far * z0),
                f.cx + cos(a) * (lane + far * z1), f.cy + sin(a) * (lane + far * z1),
                stroke(col, (k * 1.6f).coerceAtMost(1f) * f.intro, f.r * (.004f + .024f * z0 + .006f * rnd(i, 3))),
            )
        }
        rect.set(f.cx - f.r * .88f, f.cy - f.r * .88f, f.cx + f.r * .88f, f.cy + f.r * .88f)
        c.drawArc(rect, -90f, 360f, false, stroke(p.onSurface, .15f, f.r * .02f))
        c.drawArc(rect, -90f, 360f * f.level * f.intro, false, stroke(p.primary, 1f, f.r * .035f))
    }
}

class DataRain : Renderer() {
    private val glyphs = "01ｱｲｳｴｵｶｷｸｹｺｻｼｽｾｿﾀﾁﾂﾃﾄﾅﾆﾇﾈﾉﾊﾋﾌﾍﾎ⚡+=%".map { it.toString() }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.MONOSPACE; textAlign = Paint.Align.CENTER }

    override fun draw(c: Canvas, f: Frame) {
        val p = f.palette
        val size = (f.w / (22 * sqrt(f.density).coerceIn(.6f, 1.4f))).coerceAtLeast(5f)
        text.textSize = size * .92f
        val cols = (f.w / size).toInt() + 1
        val rows = (f.h / size).toInt() + 2
        for (x in 0 until cols) {
            val v = 5f + 9f * rnd(x, 1)
            val len = 9 + (rnd(x, 2) * 13).toInt()
            val head = (f.t * v + rnd(x) * (rows + len)) % (rows + len)
            for (k in 0 until len) {
                val row = head.toInt() - k
                if (row < 0 || row > rows) continue
                val g = glyphs[(rnd(x * 97 + row, (f.t * (if (k == 0) 12 else 2) + rnd(x, row) * 5).toInt()) * glyphs.size).toInt() % glyphs.size]
                val fade = 1 - k / len.toFloat()
                val px = x * size + size / 2
                val py = row * size
                val near = ((hypot(px - f.cx, py - f.cy) - f.r * .85f) / (f.r * .5f)).coerceIn(.10f, 1f)
                text.color = (if (k == 0) -1 else if (x % 4 == 0) p.tertiary else p.primary).withAlpha(fade * fade * near * f.intro)
                c.drawText(g, px, py, text)
            }
        }
        rect.set(f.cx - f.r, f.cy - f.r, f.cx + f.r, f.cy + f.r)
        c.drawArc(rect, -90f, 360f * f.level * f.intro, false, stroke(p.primary, 1f, f.r * .03f))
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
        val beatNow = beat(fract(head * 2))
        glow(c, f.cx, f.cy, f.r * (1.9f + .35f * beatNow), p.primary, .22f + .22f * beatNow.coerceAtLeast(0f))
        val y0 = f.cy + f.r * 1.45f
        val n = 220
        for (i in 0 until n) {
            val u = i / n.toFloat()
            val age = fract(head - u)
            val a = (1 - age / .9f).coerceIn(0f, 1f)
            if (a <= 0) continue
            val u2 = (i + 1) / n.toFloat()
            val ya = y0 - beat(fract(u * 2)) * f.r * .75f
            val yb = y0 - beat(fract(u2 * 2)) * f.r * .75f
            c.drawLine(u * f.w, ya, u2 * f.w, yb, stroke(p.primary, a * a * .22f, f.r * .10f))
            c.drawLine(u * f.w, ya, u2 * f.w, yb, stroke(mixColor(p.primary, -1, a * a * .6f), a * a, f.r * .026f))
        }
        val hy = y0 - beat(fract(head * 2)) * f.r * .75f
        glow(c, head * f.w, hy, f.r * .35f, p.primary, .9f)
        dot(c, head * f.w, hy, f.r * .035f, -1, 1f)
        val rr = f.r * (.9f + .03f * beatNow)
        rect.set(f.cx - rr, f.cy - rr, f.cx + rr, f.cy + rr)
        c.drawArc(rect, -90f, 360f, false, stroke(p.onSurface, .14f, f.r * .035f))
        c.drawArc(rect, -90f, 360f * f.level * f.intro, false, stroke(p.primary, 1f, f.r * .05f))
    }
}

class Orbit : Renderer() {
    override fun draw(c: Canvas, f: Frame) {
        val p = f.palette
        for (i in 0 until count(70, f)) dot(c, f.w * rnd(i, 1), f.h * rnd(i, 2), f.r * .007f * (1 + rnd(i, 3)), -1, .15f + .35f * rnd(i, 4))
        glow(c, f.cx, f.cy, f.r * 1.7f, p.primary, .36f * f.intro)
        val cols = intArrayOf(p.primary, p.tertiary, p.secondary, p.onSurface)
        // Far halves first, then the core, then the near halves, so planets pass behind it.
        for (pass in 0..1) {
            if (pass == 1) dot(c, f.cx, f.cy, f.r * .72f * f.intro, p.primaryContainer, .96f)
            for (o in 0 until 4) {
                val a = f.r * (.98f + o * .24f) * f.intro
                val b = a * (.34f + .05f * o)
                c.save()
                c.rotate(-24f + o * 17f + sin(f.t * .2f + o) * 5, f.cx, f.cy)
                rect.set(f.cx - a, f.cy - b, f.cx + a, f.cy + b)
                c.drawArc(rect, if (pass == 0) 180f else 0f, 180f, false, stroke(cols[o], if (pass == 0) .22f else .5f, f.r * .010f))
                for (tail in 7 downTo 0) {
                    val ang = f.t * (1.25f - o * .2f) + o * 1.9f - tail * .055f
                    if ((sin(ang) >= 0) == (pass == 1)) {
                        val x = f.cx + cos(ang) * a
                        val y = f.cy + sin(ang) * b
                        val size = f.r * (.052f + .012f * o) * (1 + .3f * sin(ang))
                        if (tail == 0) glow(c, x, y, size * 3.4f, cols[o], .7f)
                        dot(c, x, y, size * (1 - tail * .1f), cols[o], if (tail == 0) 1f else .32f - tail * .04f)
                    }
                }
                c.restore()
            }
        }
        rect.set(f.cx - f.r * .72f, f.cy - f.r * .72f, f.cx + f.r * .72f, f.cy + f.r * .72f)
        c.drawArc(rect, -90f, 360f * f.level * f.intro, false, stroke(p.primary, 1f, f.r * .035f))
    }
}

class Fireworks : Renderer() {
    override fun draw(c: Canvas, f: Frame) {
        val p = f.palette
        val cols = intArrayOf(p.primary, p.tertiary, p.secondary, mixColor(p.primary, -1, .5f))
        for (s in 0 until 5) {
            val cycle = f.t * .5f + s * .2f
            val n = cycle.toInt()
            val k = fract(cycle)
            val seed = n * 17 + s * 101
            val x = f.w * (.14f + .72f * rnd(seed, 1))
            val y = f.h * (.12f + .58f * rnd(seed, 2))
            val col = cols[(rnd(seed, 3) * 4).toInt().coerceAtMost(3)]
            if (k < .28f) {
                val q = easeOut(k / .28f)
                val yy = lerp(f.h, y, q)
                c.drawLine(x, yy, x, yy + f.r * .5f * (1 - q), stroke(col, .8f, f.r * .018f))
                dot(c, x, yy, f.r * .025f, -1, 1f)
                continue
            }
            val b = (k - .28f) / .72f
            val e = easeOut(b)
            val fade = (1 - b) * (1 - b)
            glow(c, x, y, f.r * 1.3f, col, .7f * exp(-b * 9))
            val m = count(46, f)
            for (i in 0 until m) {
                val a = i / m.toFloat() * TAU + rnd(seed, 5)
                val d = f.r * (1.25f * (.55f + .45f * rnd(i, seed))) * e
                val g = f.r * .55f * b * b
                val back = .86f
                c.drawLine(x + cos(a) * d * back, y + sin(a) * d * back + g * back, x + cos(a) * d, y + sin(a) * d + g, stroke(if (i % 5 == 0) -1 else col, fade, f.r * .022f * (1 - b * .5f)))
            }
        }
        dot(c, f.cx, f.cy, f.r * .85f * f.intro, p.surface, .55f)
        rect.set(f.cx - f.r * .85f, f.cy - f.r * .85f, f.cx + f.r * .85f, f.cy + f.r * .85f)
        c.drawArc(rect, -90f, 360f * f.level * f.intro, false, stroke(p.primary, 1f, f.r * .04f))
    }
}

class PowerStream : Renderer() {
    override fun draw(c: Canvas, f: Frame) {
        val p = f.palette
        val bottom = f.h * 1.01f
        val end = f.cy + f.r * .92f
        glow(c, f.cx, bottom, f.r * 1.3f, p.primary, .7f * f.intro)
        val lanes = count(13, f)
        for (l in 0 until lanes) {
            val u = if (lanes == 1) 0f else l / (lanes - 1f) * 2 - 1
            fun x(k: Float) = f.cx + u * f.r * (.10f + .95f * sin(k * TAU / 2) + .02f * sin(k * 9 + f.t * 2 + l)) * (1 - .45f * k)
            fun y(k: Float) = lerp(bottom, end, k)
            val col = mixColor(p.primary, p.tertiary, abs(u))
            path.rewind()
            path.moveTo(x(0f), y(0f))
            for (i in 1..24) path.lineTo(x(i / 24f), y(i / 24f))
            c.drawPath(path, stroke(col, .16f * f.intro, f.r * .012f))
            for (b in 0 until 3) {
                val k = fract(f.t * (.38f + .16f * rnd(l, b)) + rnd(l, b + 9))
                if (f.t * .8f < k) continue
                path.rewind()
                for (i in 0..7) {
                    val kk = (k - i * .013f).coerceAtLeast(0f)
                    if (i == 0) path.moveTo(x(kk), y(kk)) else path.lineTo(x(kk), y(kk))
                }
                c.drawPath(path, stroke(col, .95f, f.r * .026f))
                glow(c, x(k), y(k), f.r * .13f, col, .9f)
            }
        }
        val hit = .5f + .5f * sin(f.t * 9)
        glow(c, f.cx, f.cy, f.r * 1.75f, p.primary, (.30f + .08f * hit) * f.intro)
        dot(c, f.cx, f.cy, f.r * .92f * f.intro, p.primaryContainer, .94f)
        rect.set(f.cx - f.r * .92f, f.cy - f.r * .92f, f.cx + f.r * .92f, f.cy + f.r * .92f)
        val half = 180 * f.level * f.intro
        c.drawArc(rect, 90 - half, half * 2, false, stroke(p.primary, 1f, f.r * .05f))
    }
}

class Minimal : Renderer() {
    override fun draw(c: Canvas, f: Frame) {
        val p = f.palette
        val half = f.r * 1.15f * f.intro
        val y = f.cy + f.r * .62f
        c.drawLine(f.cx - half, y, f.cx + half, y, stroke(p.onSurface, .16f, f.r * .035f))
        val x = f.cx - half + 2 * half * f.level * f.intro
        c.drawLine(f.cx - half, y, x, y, stroke(p.primary, 1f, f.r * .035f))
        glow(c, x, y, f.r * (.26f + .05f * sin(f.t * 2.4f)), p.primary, .75f)
    }
}
