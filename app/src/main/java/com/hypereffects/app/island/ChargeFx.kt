package com.hypereffects.app.island

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sin

/** The charging animations inside the island: 14 motions in 8 colourways. */
object ChargeFx {
    class Motion(val id: String, val name: String, val draw: Draw.() -> Unit)
    class Ink(val id: String, val name: String, val a: Int, val b: Int)
    class Preset(val motion: Motion, val ink: Ink) {
        val id = "${motion.id}:${ink.id}"
        val name = "${ink.name} ${motion.name}"
    }

    class Draw(val c: Canvas, val r: RectF, val t: Float, val level: Float, val d: Float, val ink: Ink, val p: Paint, val path: Path) {
        val cx get() = r.centerX()
        val cy get() = r.centerY()
        val rad get() = min(r.width(), r.height()) / 2
        fun fill(colour: Int, alpha: Float = 1f) {
            p.shader = null
            p.style = Paint.Style.FILL
            p.color = colour
            p.alpha = (alpha.coerceIn(0f, 1f) * 255).toInt()
        }
        fun stroke(colour: Int, width: Float, alpha: Float = 1f) {
            fill(colour, alpha)
            p.style = Paint.Style.STROKE
            p.strokeWidth = width * d
            p.strokeCap = Paint.Cap.ROUND
        }
        fun rnd(i: Int): Float {
            val v = sin(i * 127.1f + 41.3f) * 43758.547f
            return v - floor(v)
        }
        fun mix(i: Int) = if (i % 2 == 0) ink.a else ink.b
        fun bolt(x: Float, y: Float, s: Float) {
            path.rewind()
            path.moveTo(x + .1f * s, y - s)
            path.lineTo(x - .55f * s, y + .12f * s)
            path.lineTo(x - .04f * s, y + .12f * s)
            path.lineTo(x - .14f * s, y + s)
            path.lineTo(x + .55f * s, y - .18f * s)
            path.lineTo(x + .04f * s, y - .18f * s)
            path.close()
            c.drawPath(path, p)
        }
    }

    private const val TAU = (PI * 2).toFloat()

    private fun Draw.waves() {
        for (k in 0..1) {
            path.rewind()
            val top = r.bottom - r.height() * level.coerceIn(.08f, .95f)
            path.moveTo(r.left, r.bottom)
            var x = r.left
            while (x <= r.right + 6 * d) {
                path.lineTo(x, top + sin(x / (24 * d) + t * (3 - k) + k * 2) * 5 * d)
                x += 6 * d
            }
            path.lineTo(r.right, r.bottom)
            path.close()
            fill(mix(k), if (k == 0) .9f else .5f)
            c.drawPath(path, p)
        }
    }

    private fun Draw.bubbles() {
        for (i in 0 until 22) {
            val f = (t * (.15f + .25f * rnd(i)) + rnd(i + 50)) % 1f
            stroke(mix(i), 1.5f, 1 - f)
            c.drawCircle(r.left + rnd(i + 9) * r.width(), r.bottom - f * r.height(), (2 + 5 * rnd(i + 3)) * d, p)
        }
    }

    private fun Draw.ring() {
        val s = rad * .82f
        stroke(ink.a, 7f, .2f)
        c.drawCircle(cx, cy, s, p)
        for ((w, a) in listOf(13f to .25f, 6f to 1f)) {
            stroke(ink.a, w, a)
            c.drawArc(cx - s, cy - s, cx + s, cy + s, -90f, 360 * level, false, p)
        }
        stroke(ink.b, 3f)
        c.drawArc(cx - s, cy - s, cx + s, cy + s, t * 160, 40f, false, p)
        fill(ink.b)
        bolt(cx, cy, s * .5f)
    }

    private fun Draw.burst() {
        for (i in 0 until 34) {
            val f = (t * .7f + rnd(i)) % 1f
            val a = i * TAU / 34 + rnd(i + 7)
            fill(mix(i), 1 - f)
            c.drawCircle(cx + cos(a) * f * r.width() * .5f, cy + sin(a) * f * r.height() * .7f, (1.5f + 3 * (1 - f)) * d, p)
        }
        fill(ink.a)
        bolt(cx, cy, rad * .45f * (1 + .08f * sin(t * 9)))
    }

    private fun Draw.dots() {
        val n = 12
        for (i in 0 until n) {
            val on = i < level * n
            val bob = sin(t * 5 - i * .6f) * 5 * d
            fill(if (on) mix(i / 6) else 0xFF444448.toInt())
            c.drawCircle(r.left + (i + .5f) * r.width() / n, cy + if (on) bob else 0f, 4.5f * d, p)
        }
    }

    private fun Draw.pulse() {
        for (i in 0..3) {
            val f = (t * .6f + i / 4f) % 1f
            stroke(mix(i), 3f, 1 - f)
            c.drawCircle(cx, cy, rad * (.2f + 1.1f * f), p)
        }
        fill(ink.a)
        bolt(cx, cy, rad * .4f)
    }

    private fun Draw.gear(x: Float, y: Float, s: Float, turn: Float, teeth: Int, colour: Int) {
        stroke(colour, 5f)
        c.drawCircle(x, y, s * .65f, p)
        for (i in 0 until teeth) {
            val a = turn + i * TAU / teeth
            c.drawLine(x + cos(a) * s * .7f, y + sin(a) * s * .7f, x + cos(a) * s, y + sin(a) * s, p)
        }
        fill(colour)
        c.drawCircle(x, y, s * .18f, p)
    }

    private fun Draw.gears() {
        gear(cx - rad * .55f, cy, rad * .7f, t * 1.6f, 10, ink.a)
        gear(cx + rad * .55f, cy + rad * .2f, rad * .5f, -t * 2.2f, 8, ink.b)
    }

    private fun Draw.liquid() {
        val w = r.height() * 1.5f
        val box = RectF(cx - w / 2, r.top + 8 * d, cx + w / 2, r.bottom - 8 * d)
        stroke(0xFFFFFFFF.toInt(), 3f, .5f)
        c.drawRoundRect(box, 14 * d, 14 * d, p)
        c.drawLine(box.right + 6 * d, cy - 8 * d, box.right + 6 * d, cy + 8 * d, p)
        fill(ink.a)
        val inner = RectF(box).apply { inset(6 * d, 6 * d) }
        path.rewind()
        val edge = inner.left + inner.width() * level
        path.moveTo(inner.left, inner.top)
        var y = inner.top
        while (y <= inner.bottom) {
            path.lineTo(edge + sin(y / (8 * d) + t * 5) * 3 * d, y)
            y += 4 * d
        }
        path.lineTo(inner.left, inner.bottom)
        path.close()
        c.save()
        c.clipRect(inner)
        c.drawPath(path, p)
        c.restore()
    }

    private fun Draw.bars() {
        val n = 24
        for (i in 0 until n) {
            val h = r.height() * (.2f + .7f * abs(sin(t * (2 + rnd(i) * 4) + i))) * (.4f + .6f * level)
            stroke(mix(i), 4f)
            val x = r.left + (i + .5f) * r.width() / n
            c.drawLine(x, cy - h / 2, x, cy + h / 2, p)
        }
    }

    private fun Draw.orbit() {
        fill(ink.a)
        bolt(cx, cy, rad * .35f)
        for (i in 0..2) {
            val rx = rad * (.9f + i * .55f)
            stroke(mix(i), 1.5f, .3f)
            c.drawOval(cx - rx, cy - rad * .55f, cx + rx, cy + rad * .55f, p)
            val a = t * (2.4f - i * .5f) + i * 2
            fill(mix(i + 1))
            c.drawCircle(cx + cos(a) * rx, cy + sin(a) * rad * .55f, 5 * d, p)
        }
    }

    private fun Draw.rain() {
        for (i in 0 until 40) {
            val f = (t * (.8f + rnd(i)) + rnd(i + 20)) % 1f
            val x = r.left + rnd(i + 2) * r.width()
            stroke(mix(i), 2f, .9f)
            c.drawLine(x, r.top + f * r.height(), x - 3 * d, r.top + f * r.height() + 10 * d, p)
        }
    }

    private fun Draw.aurora() {
        for (i in 0..4) {
            path.rewind()
            path.moveTo(r.left, cy + sin(t + i) * 12 * d)
            path.cubicTo(r.left + r.width() * .3f, r.top + sin(t * 1.3f + i) * 30 * d, r.left + r.width() * .7f, r.bottom + sin(t * .9f + i * 2) * 30 * d, r.right, cy + cos(t + i) * 12 * d)
            stroke(mix(i), 12f - i * 2, .25f + i * .12f)
            c.drawPath(path, p)
        }
    }

    private fun Draw.sparks() {
        val head = r.left + r.width() * level
        stroke(0xFF3A3A3E.toInt(), 8f)
        c.drawLine(r.left + 8 * d, cy, r.right - 8 * d, cy, p)
        p.shader = LinearGradient(r.left, 0f, head + 1, 0f, ink.b, ink.a, Shader.TileMode.CLAMP)
        p.alpha = 255
        c.drawLine(r.left + 8 * d, cy, head.coerceIn(r.left + 8 * d, r.right - 8 * d), cy, p)
        for (i in 0 until 16) {
            val f = (t * (1 + rnd(i)) + rnd(i + 5)) % 1f
            fill(mix(i), 1 - f)
            c.drawCircle(head - f * 60 * d, cy + (rnd(i + 11) - .5f) * f * r.height(), 2.2f * d, p)
        }
    }

    private fun Draw.arrows() {
        for (i in 0 until 7) {
            val x = r.left + ((t * .35f + i / 7f) % 1f) * r.width()
            val glow = 1 - abs(x - cx) / (r.width() / 2)
            stroke(mix(i), 6f, glow)
            path.rewind()
            path.moveTo(x - 9 * d, cy - 16 * d)
            path.lineTo(x + 7 * d, cy)
            path.lineTo(x - 9 * d, cy + 16 * d)
            c.drawPath(path, p)
        }
    }

    val motions = listOf(
        Motion("waves", "Waves") { waves() }, Motion("bubbles", "Bubbles") { bubbles() }, Motion("ring", "Neon ring") { ring() },
        Motion("burst", "Particle burst") { burst() }, Motion("dots", "Dots") { dots() }, Motion("pulse", "Pulse") { pulse() },
        Motion("gears", "Gears") { gears() }, Motion("liquid", "Liquid cell") { liquid() }, Motion("bars", "Equaliser") { bars() },
        Motion("orbit", "Orbit") { orbit() }, Motion("rain", "Energy rain") { rain() }, Motion("aurora", "Aurora") { aurora() },
        Motion("sparks", "Fuse") { sparks() }, Motion("arrows", "Flow") { arrows() },
    )

    private fun ink(id: String, name: String, a: Long, b: Long) = Ink(id, name, a.toInt(), b.toInt())

    val inks = listOf(
        ink("lime", "Lime", 0xFF30D158, 0xFFB5FF6B), ink("ocean", "Ocean", 0xFF0A84FF, 0xFF64D2FF), ink("sunset", "Sunset", 0xFFFF9F0A, 0xFFFF375F),
        ink("violet", "Violet", 0xFFBF5AF2, 0xFF5E5CE6), ink("ember", "Ember", 0xFFFF453A, 0xFFFFD60A), ink("ice", "Ice", 0xFFFFFFFF, 0xFF9AD8FF),
        ink("candy", "Candy", 0xFFFF6FD8, 0xFF62F5E0), ink("gold", "Gold", 0xFFFFD60A, 0xFFFFF1B8),
    )

    val presets: List<Preset> = motions.flatMap { m -> inks.map { Preset(m, it) } }

    fun find(id: String) = presets.firstOrNull { it.id == id } ?: presets.first()

    fun draw(preset: Preset, c: Canvas, r: RectF, seconds: Float, level: Float, density: Float, paint: Paint, path: Path) {
        c.save()
        c.clipRect(r)
        preset.motion.draw(Draw(c, r, seconds, level, density, preset.ink, paint, path))
        paint.shader = null
        c.restore()
    }
}
