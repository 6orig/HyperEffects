package com.hypereffects.app.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

const val TAU = (2 * PI).toFloat()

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
    var centerY = .46f
    /** How opaque full-screen backgrounds should be; low when the screen behind shows through. */
    var backdrop = 1f

    val cx get() = w / 2
    val cy get() = h * centerY
    val r get() = min(w, h * .62f) * .33f * scale
    /** Opening ease, 0..1 over the first second. */
    val intro get() = easeOut((t / .9f).coerceIn(0f, 1f))
}

/**
 * Draws one preset. Drawing is a pure function of [Frame], so an animation can be previewed at any
 * size and never drifts, however many frames are dropped.
 */
abstract class Renderer {
    protected val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    protected val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    protected val path = Path()
    protected val rect = RectF()
    private val glowPaint = Paint(Paint.FILTER_BITMAP_FLAG)

    abstract fun draw(c: Canvas, f: Frame)

    protected fun count(base: Int, f: Frame) = (base * f.density).toInt().coerceAtLeast(4)

    /** Soft round light. Tints one shared bitmap, so hundreds per frame stay cheap. */
    protected fun glow(c: Canvas, x: Float, y: Float, r: Float, color: Int, alpha: Float) {
        glowPaint.color = color.withAlpha(alpha)
        rect.set(x - r, y - r, x + r, y + r)
        c.drawBitmap(GLOW, null, rect, glowPaint)
    }

    protected fun dot(c: Canvas, x: Float, y: Float, r: Float, color: Int, alpha: Float) {
        fill.color = color.withAlpha(alpha)
        c.drawCircle(x, y, r, fill)
    }

    protected fun stroke(color: Int, alpha: Float, width: Float): Paint {
        line.color = color.withAlpha(alpha)
        line.strokeWidth = width
        return line
    }

    companion object {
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

fun Int.withAlpha(a: Float) = (this and 0xFFFFFF) or ((a.coerceIn(0f, 1f) * 255).toInt() shl 24)

fun mixColor(a: Int, b: Int, k: Float): Int {
    val t = k.coerceIn(0f, 1f)
    fun ch(s: Int) = ((a shr s and 255) + ((b shr s and 255) - (a shr s and 255)) * t).toInt() shl s
    return (0xFF shl 24) or ch(16) or ch(8) or ch(0)
}

fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t
fun fract(x: Float) = x - floor(x)
fun easeOut(x: Float) = 1 - (1 - x).pow(3)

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
