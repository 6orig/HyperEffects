package com.hypereffects.app.render

import android.graphics.Canvas
import kotlin.math.cos
import kotlin.math.sin

private const val GLOW_TAU = 6.2831855f

/** A glowing white ring with a soft halo and sparks drifting outward. */
class GlowRing : Renderer() {
    override fun draw(c: Canvas, f: Frame) {
        val p = f.palette
        val rad = f.r * .62f * f.pop
        val w = f.r * .045f
        glow(c, f.cx, f.cy, rad * 1.25f, p.v1, .45f)
        c.drawCircle(f.cx, f.cy, rad, stroke(WHITE, .35f, w * 3.2f))
        c.drawCircle(f.cx, f.cy, rad, stroke(WHITE, 1f, w))
        for (i in 0 until 16) {
            val a = i * GLOW_TAU / 16f + f.t * .25f
            val d = rad * (1.15f + fract(f.t * .35f + i * .0625f) * .45f)
            glow(c, f.cx + cos(a) * d, f.cy + sin(a) * d, w * 1.4f, WHITE, .55f)
        }
    }
}

/** Rings that expand out from a bright core, one after another. */
class GlowPulse : Renderer() {
    override fun draw(c: Canvas, f: Frame) {
        val p = f.palette
        val w = f.r * .04f
        glow(c, f.cx, f.cy, f.r * .5f, p.v2, .4f)
        for (i in 0 until 3) {
            val k = fract(f.t * .4f + i / 3f)
            c.drawCircle(f.cx, f.cy, f.r * (.35f + k * .9f), stroke(WHITE, (1 - k) * .8f, w * (1 + k)))
        }
        c.drawCircle(f.cx, f.cy, f.r * .34f * f.pop, stroke(WHITE, 1f, w * 1.5f))
    }
}

/** A white ring with a bright light sweeping around it. */
class GlowStreak : Renderer() {
    override fun draw(c: Canvas, f: Frame) {
        val p = f.palette
        val rad = f.r * .6f * f.pop
        val w = f.r * .045f
        glow(c, f.cx, f.cy, rad * 1.2f, p.v1, .35f)
        c.drawCircle(f.cx, f.cy, rad, stroke(WHITE, .9f, w))
        rect.set(f.cx - rad, f.cy - rad, f.cx + rad, f.cy + rad)
        c.drawArc(rect, (f.t * 240f) % 360f, 80f, false, light(p.v1, .9f, w * 2.2f))
        c.drawArc(rect, (f.t * 240f) % 360f, 40f, false, stroke(WHITE, 1f, w))
    }
}
