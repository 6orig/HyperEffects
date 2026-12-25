package com.hypereffects.app.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

const val TAU = 6.2831855f

const val SPAN_X = 1.515f
const val SPAN_Y = 3.3f

/** Everything a renderer needs for one frame. Reused between frames. */
class Frame(var palette: Palette) {
    var w = 0f
    var h = 0f
    /** Seconds since the animation appeared, already scaled by the speed setting. */
    var t = 0f
    /** Battery level, 0..1. */
    var level = .5f
    /** Particle amount setting, around 1. */
    var density = 1f
    var scale = 1f
    var centerX = .5f
    var centerY = .46f
    /** How opaque a preset's own backdrop is: 0 when the screen behind shows through. */
    var backdrop = 1f
    /** Motion blur: how many seconds of movement each particle smears over. */
    var shutter = .05f

    val cx get() = w * centerX
    val cy get() = h * centerY
    val r get() = min(w, h * .62f) * .33f * scale
    /** What 100% sideways and 100% up mean: half the width and height of a tall phone, whatever the picture is drawn on, so parts stay together. */
    val spanX get() = r * SPAN_X
    val spanY get() = r * SPAN_Y
    /** Opening ease, 0..1 over the first second. */
    val intro get() = easeOut((t / .9f).coerceIn(0f, 1f))
    /** Like [intro] but springy: overshoots once, then settles on 1. */
    val pop get() = if (t <= 0f) 0f else 1 - exp(-5.5f * t) * cos(8f * t)
}

/**
 * Draws one preset. Drawing is a pure function of [Frame], so an animation can be previewed at any
 * size and never drifts, however many frames are dropped. That also makes motion blur cheap: a
 * particle's trail is simply where it was a moment ago.
 *
 * Shapes are drawn solid; only light (glows, trails) is added on top of what's behind.
 */
abstract class Renderer {
    protected val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    protected val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val lightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        xfermode = ADD
    }
    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        xfermode = ADD
    }
    private val glowPaint = Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode = ADD }
    private val maskPaint = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
    protected val path = Path()
    protected val rect = RectF()

    /** Where the last call to a position function put its point. */
    protected var px = 0f
    protected var py = 0f

    /** Draws the animation, filling the frame. */
    protected abstract fun draw(c: Canvas, f: Frame)

    /** Draws at the size the user chose. Down to 80% only the middle shrinks, so rain or water still reach the edges; below that the whole picture does. */
    open fun render(c: Canvas, f: Frame) {
        val size = f.scale
        val whole = size / .8f
        if (whole >= 1) return draw(c, f)
        f.scale = .8f
        c.save()
        c.scale(whole, whole, f.cx, f.cy)
        c.saveLayer(0f, 0f, f.w, f.h, null)
        draw(c, f)
        // What used to run off the screen now ends in mid-air, so it fades out instead of being cut.
        val edge = WHITE.withAlpha(1 - ((1 - whole) / .1f).coerceAtMost(1f))
        val fade = intArrayOf(edge, WHITE, WHITE, edge)
        val stops = floatArrayOf(0f, .16f, .84f, 1f)
        maskPaint.shader = LinearGradient(0f, 0f, f.w, 0f, fade, stops, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, f.w, f.h, maskPaint)
        maskPaint.shader = LinearGradient(0f, 0f, 0f, f.h, fade, stops, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, f.w, f.h, maskPaint)
        c.restore()
        c.restore()
        f.scale = size
    }

    protected fun count(base: Int, f: Frame) = (base * f.density).toInt().coerceAtLeast(4)

    protected fun at(x: Float, y: Float) {
        px = x
        py = y
    }

    /** Soft round light. Tints one shared bitmap, so hundreds per frame stay cheap. */
    protected fun glow(c: Canvas, x: Float, y: Float, r: Float, color: Int, alpha: Float) {
        if (alpha <= .004f || r <= 0f) return
        glowPaint.color = color.withAlpha(alpha)
        rect.set(x - r, y - r, x + r, y + r)
        c.drawBitmap(GLOW, null, rect, glowPaint)
    }

    protected fun dot(c: Canvas, x: Float, y: Float, r: Float, color: Int, alpha: Float) {
        if (r <= 0f) return
        fill.color = color.withAlpha(alpha)
        c.drawCircle(x, y, r, fill)
    }

    /** A point of light with a hot centre. */
    protected fun spark(c: Canvas, x: Float, y: Float, r: Float, color: Int, alpha: Float) {
        glow(c, x, y, r * 4.5f, color, alpha * .75f)
        dot(c, x, y, r, mixColor(color, WHITE, .75f), alpha)
    }

    protected fun stroke(color: Int, alpha: Float, width: Float): Paint {
        line.color = color.withAlpha(alpha)
        line.strokeWidth = width
        return line
    }

    /** Like [stroke] but added to what's behind, for anything that shines. */
    protected fun light(color: Int, alpha: Float, width: Float): Paint {
        lightPaint.color = color.withAlpha(alpha)
        lightPaint.strokeWidth = width
        lightPaint.strokeCap = Paint.Cap.ROUND
        return lightPaint
    }

    /** Draws [path] as a glowing tube: wide haze, coloured body, white-hot centre. */
    protected fun neon(c: Canvas, color: Int, alpha: Float, width: Float, heat: Float = .8f) {
        c.drawPath(path, light(color, alpha * .13f, width * 6f))
        c.drawPath(path, light(color, alpha * .28f, width * 2.8f))
        c.drawPath(path, stroke(mixColor(color, WHITE, heat * .35f), alpha, width))
        c.drawPath(path, stroke(WHITE, alpha * heat, width * .38f))
    }

    /**
     * A moving particle with real motion blur. [pos] gives its position at a time by calling [at];
     * the trail runs back [blur] seconds from [t], thinning and fading.
     */
    protected fun trail(c: Canvas, t: Float, blur: Float, steps: Int, color: Int, alpha: Float, width: Float, cap: Boolean = true, pos: (Float) -> Unit) {
        if (alpha <= .01f) return
        pos(t)
        val hx = px
        val hy = py
        var x = hx
        var y = hy
        for (i in 1..steps) {
            pos(t - blur * i / steps)
            val k = 1 - (i - 1f) / steps
            val p = light(color, alpha * k * k, width * (.35f + .65f * k))
            p.strokeCap = Paint.Cap.BUTT
            c.drawLine(x, y, px, py, p)
            x = px
            y = py
        }
        // A thin trail gets a bright head; a wide one just rounds off.
        if (cap) dot(c, hx, hy, width * .62f, mixColor(color, WHITE, .7f), alpha)
        at(hx, hy)
    }

    /** A ring of light with soft edges, [width] across at half strength. */
    protected fun halo(c: Canvas, x: Float, y: Float, r: Float, color: Int, alpha: Float, width: Float) {
        if (alpha <= .01f || r <= 0f) return
        val half = width * 1.2f
        val end = r + half
        val from = ((r - half) / end).coerceAtLeast(0f)
        val mid = r / end
        haloPaint.shader = RadialGradient(
            x, y, end,
            intArrayOf(color.withAlpha(0f), color.withAlpha(alpha * .22f), color.withAlpha(alpha), color.withAlpha(alpha * .22f), color.withAlpha(0f)),
            floatArrayOf(from, lerp(from, mid, .55f), mid, lerp(mid, 1f, .45f), 1f), Shader.TileMode.CLAMP,
        )
        haloPaint.strokeWidth = half * 2
        c.drawCircle(x, y, (r).coerceAtLeast(half), haloPaint)
    }

    /** A lit ball: highlight towards the top left, shade at the far edge, light bouncing off the rim. */
    protected fun orb(c: Canvas, x: Float, y: Float, r: Float, color: Int, shade: Float = .72f) {
        if (r < .5f) return
        fill.color = WHITE
        fill.shader = RadialGradient(
            x - r * .35f, y - r * .4f, r * 1.55f,
            intArrayOf(mixColor(color, WHITE, .72f), color, mixColor(color, BLACK, shade), mixColor(color, BLACK, shade * .6f)),
            floatArrayOf(0f, .34f, .86f, 1f), Shader.TileMode.CLAMP,
        )
        c.drawCircle(x, y, r, fill)
        fill.shader = null
    }

    /** The solid disc behind the numbers, with a lit rim so it reads as an object rather than a hole. */
    protected fun core(c: Canvas, f: Frame, r: Float, x: Float = f.cx, y: Float = f.cy) {
        if (r < 1) return
        val p = f.palette
        fill.color = WHITE
        fill.shader = RadialGradient(
            x, y - r * .25f, r * 1.3f,
            intArrayOf(mixColor(p.deep, p.primaryContainer, .55f), p.deep, mixColor(p.deep, BLACK, .45f)),
            floatArrayOf(0f, .6f, 1f), Shader.TileMode.CLAMP,
        )
        c.drawCircle(x, y, r, fill)
        fill.shader = RadialGradient(x, y, r, intArrayOf(0, 0, p.v1.withAlpha(.42f)), floatArrayOf(0f, .74f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(x, y, r, fill)
        fill.shader = null
        rect.set(x - r * .985f, y - r * .985f, x + r * .985f, y + r * .985f)
        c.drawArc(rect, 205f, 80f, false, stroke(WHITE, .38f, r * .012f))
    }

    /** Battery ring: track, gradient fill, a pulse of light running along it and a bright tip. */
    protected fun gauge(c: Canvas, f: Frame, r: Float, width: Float, track: Float = .18f) {
        val p = f.palette
        val sweep = (360 * f.level * f.intro).coerceIn(.1f, 360f)
        rect.set(f.cx - r, f.cy - r, f.cx + r, f.cy + r)
        c.drawCircle(f.cx, f.cy, r, stroke(BLACK, .30f, width * 1.25f))
        c.drawCircle(f.cx, f.cy, r, stroke(p.onSurface, track, width))
        c.save()
        c.rotate(-90f, f.cx, f.cy)
        c.drawArc(rect, 0f, sweep, false, light(p.v1, .10f, width * 3.4f))
        c.drawArc(rect, 0f, sweep, false, light(p.v1, .16f, width * 2f))
        line.shader = SweepGradient(
            f.cx, f.cy, intArrayOf(p.v1, mixColor(p.v1, p.v2, .5f), p.v2, p.v1, p.v1),
            floatArrayOf(0f, f.level * .5f, (f.level * .97f).coerceIn(.02f, .94f), .955f, 1f),
        )
        c.drawArc(rect, 0f, sweep, false, stroke(WHITE, 1f, width))
        line.shader = null
        val head = fract(f.t * .42f) * (sweep + 70)
        for (i in 0 until 16) {
            val a = head - i * 3.5f
            if (a > 4 && a + 4 < sweep) {
                // Fades in at the start of the ring, out at its tip and away behind the head.
                val fade = smooth(0f, 30f, a) * smooth(sweep, sweep - 24, a) * sin((i + .5f) / 16f * TAU / 2)
                val l = light(WHITE, .5f * fade, width * .62f)
                l.strokeCap = Paint.Cap.BUTT
                c.drawArc(rect, a, 3.7f, false, l)
            }
        }
        c.restore()
        val a = Math.toRadians(sweep - 90.0).toFloat()
        val x = f.cx + cos(a) * r
        val y = f.cy + sin(a) * r
        glow(c, x, y, width * (3.6f + .7f * sin(f.t * 3)), p.v2, .85f * f.intro)
        dot(c, x, y, width * .42f, WHITE, 1f)
    }

    /** A gradient from [a] at the top to [b] at the bottom, for the next [fill] draw. */
    protected fun vertical(y0: Float, y1: Float, a: Int, b: Int): Paint {
        fill.color = WHITE
        fill.shader = LinearGradient(0f, y0, 0f, y1, a, b, Shader.TileMode.CLAMP)
        return fill
    }

    protected companion object {
        const val WHITE = -1
        const val BLACK = 0xFF000000.toInt()
        private val ADD = PorterDuffXfermode(PorterDuff.Mode.ADD)

        private val GLOW: Bitmap by lazy {
            Bitmap.createBitmap(128, 128, Bitmap.Config.ALPHA_8).also { b ->
                val p = Paint(Paint.ANTI_ALIAS_FLAG)
                p.shader = RadialGradient(
                    64f, 64f, 64f,
                    intArrayOf(-1, 0x8CFFFFFF.toInt(), 0x33FFFFFF, 0x0DFFFFFF, 0x00FFFFFF),
                    floatArrayOf(0f, .18f, .42f, .7f, 1f), Shader.TileMode.CLAMP,
                )
                Canvas(b).drawCircle(64f, 64f, 64f, p)
            }
        }
    }
}

/** The moment the charger goes in: light shoots up from the port and bursts around the battery. */
class Opening : Renderer() {
    /** Always starts at the bottom edge, where the charger is. */
    override fun render(c: Canvas, f: Frame) = draw(c, f)

    override fun draw(c: Canvas, f: Frame) {
        if (f.t > 1.5f) return
        val p = f.palette
        val rise = easeOut((f.t / .28f).coerceIn(0f, 1f))
        val fade = (1 - f.t / .55f).coerceIn(0f, 1f)
        if (fade > 0) {
            val tail = easeOut(((f.t - .09f) / .30f).coerceIn(0f, 1f))
            val y0 = lerp(f.h * 1.02f, f.cy, tail)
            val y1 = lerp(f.h * 1.02f, f.cy, rise)
            c.drawLine(f.cx, y0, f.cx, y1, light(p.v1, .22f * fade, f.r * .34f))
            c.drawLine(f.cx, y0, f.cx, y1, light(p.v1, .55f * fade, f.r * .12f))
            c.drawLine(f.cx, y0, f.cx, y1, light(WHITE, .95f * fade, f.r * .04f))
            glow(c, f.cx, y1, f.r * .8f, p.v1, fade)
            glow(c, f.cx, f.h, f.r * 1.8f, p.v1, .8f * fade)
        }
        val b = (f.t - .20f) / 1.2f
        if (b <= 0f || b >= 1f) return
        val far = hypot(f.w, f.h) * .60f
        glow(c, f.cx, f.cy, f.r * 3.2f, p.v1, exp(-b * 9))
        halo(c, f.cx, f.cy, f.r * .5f + far * easeOut(b), p.v1, (1 - b).pow(2.2f) * .9f, f.r * (.65f * (1 - b) + .03f))
        halo(c, f.cx, f.cy, f.r * .4f + far * .72f * easeOut(b), p.v2, (1 - b).pow(2.6f) * .8f, f.r * (.32f * (1 - b) + .02f))
        for (i in 0 until count(46, f)) {
            val a = rnd(i, 61) * TAU
            trail(c, b, .10f + f.shutter * 2, 4, if (i % 3 == 0) WHITE else if (i % 3 == 1) p.v1 else p.v2, (1 - b).pow(1.6f), f.r * (.018f + .03f * rnd(i, 62))) { q ->
                val d = f.r * .6f + far * (.35f + .65f * rnd(i, 63)) * easeOut(q.coerceAtLeast(0f))
                at(f.cx + cos(a) * d, f.cy + sin(a) * d)
            }
        }
    }
}

fun Int.withAlpha(a: Float) = (this and 0xFFFFFF) or ((a.coerceIn(0f, 1f) * 255).toInt() shl 24)

fun mixColor(a: Int, b: Int, k: Float): Int {
    val t = k.coerceIn(0f, 1f)
    fun ch(s: Int) = ((a shr s and 255) + ((b shr s and 255) - (a shr s and 255)) * t).toInt() shl s
    return (0xFF shl 24) or ch(16) or ch(8) or ch(0)
}

fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t
fun fract(x: Float) = x - floor(x)
fun easeOut(x: Float) = 1 - (1 - x).pow(3)
fun smooth(a: Float, b: Float, x: Float): Float {
    val t = ((x - a) / (b - a)).coerceIn(0f, 1f)
    return t * t * (3 - 2 * t)
}

/** Stable pseudo-random 0..1 for item [i], stream [s]. */
fun rnd(i: Int, s: Int = 0): Float {
    var x = i * 374761393 + s * 668265263
    x = (x xor (x ushr 13)) * 1274126177
    return ((x xor (x ushr 16)) and 0xFFFFFF) / 16777216f
}

/** Smooth 1D noise, -1..1. */
fun noise(x: Float, seed: Int = 0): Float {
    val i = floor(x).toInt()
    val u = x - i
    val k = u * u * (3 - 2 * u)
    return lerp(rnd(i, seed), rnd(i + 1, seed), k) * 2 - 1
}

fun wave(x: Float) = sin(x * TAU)
fun half(x: Float) = sqrt(x.coerceAtLeast(0f))
