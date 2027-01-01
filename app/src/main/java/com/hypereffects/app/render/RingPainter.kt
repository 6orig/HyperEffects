package com.hypereffects.app.render

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.SweepGradient
import kotlin.math.cos
import kotlin.math.sin

/**
 * Draws the fingerprint ring with plain Android drawing, so the app's preview, its overlay and the
 * SystemUI hook all show the same picture. Glow strengths and spark places come from the recording.
 */
class RingPainter {
    private class Spark(val x: Float, val y: Float, val angle: Float, val length: Float, val width: Float, val color: Int)

    /** light = glow, a and b = the two edge tints, spark = 0 keeps the recorded colours. */
    private class Tint(val light: Int, val a: Int, val b: Int, val spark: Int)

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private val matrix = Matrix()
    private val drop = Path()
    private val stops = floatArrayOf(.75f, .85f, .90f, .93f, 1.03f, 1.05f, 1.10f, 1.15f, 1.20f, 1.25f, 1.30f, 1.40f, 1.50f, 1.60f, 1.75f)
    private val rest = floatArrayOf(0f, .25f, .70f, 1f, 1f, .80f, .45f, .22f, .08f, .02f, 0f, 0f, 0f, 0f, 0f)
    private val full = floatArrayOf(0f, .30f, .80f, 1f, 1f, .80f, .72f, .65f, .50f, .40f, .33f, .24f, .17f, .11f, 0f)

    /**
     * [rest] is the resting radius in pixels, [radius] its current multiple, [energy] 0..1.
     * [time] is in seconds and only makes the sparks drift a little.
     */
    fun draw(c: Canvas, cx: Float, cy: Float, restPx: Float, radius: Float, energy: Float, sparkAlpha: Float, time: Float, style: RingStyle) {
        val tint = tint(style.color)
        val r = restPx * radius
        val glow = style.glow.coerceIn(0, 150) / 100f
        paint.style = Paint.Style.FILL
        if (style.dim && energy > 0f) {
            paint.shader = RadialGradient(
                cx, cy, r,
                intArrayOf(alpha(0xFF2A1220.toInt(), .34f * energy), alpha(0xFF2A1220.toInt(), .28f * energy), 0),
                floatArrayOf(0f, .65f, .93f), Shader.TileMode.CLAMP,
            )
            c.drawCircle(cx, cy, r, paint)
        }

        val outer = stops[stops.size - 1]
        val colors = IntArray(stops.size) { i ->
            var a = rest[i] + (full[i] - rest[i]) * energy
            val core = stops[i] in .92f..1.04f
            if (!core) a *= glow
            alpha(if (core) Color.WHITE else tint.light, a)
        }
        paint.shader = RadialGradient(cx, cy, r * outer, colors, FloatArray(stops.size) { stops[it] / outer }, Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, r * outer, paint)

        // Coloured edges: angle 0 is the right side, 90 the bottom.
        paint.style = Paint.Style.STROKE
        val strength = (.28f + .27f * energy) * glow
        edge(c, cx, cy, r * 1.085f, intArrayOf(tint.a, Color.WHITE, tint.b, Color.WHITE, tint.a), strength)
        edge(c, cx, cy, r * .915f, intArrayOf(tint.b, Color.WHITE, tint.a, Color.WHITE, tint.b), strength)

        paint.shader = null
        if (sparkAlpha > 0f) sparks(c, cx, cy, restPx * RingMotion.MAX_RADIUS, sparkAlpha, time, style, tint)
    }

    private fun edge(c: Canvas, cx: Float, cy: Float, radius: Float, colors: IntArray, strength: Float) {
        // Three strokes, wide and faint to narrow, give a soft edge without a blur filter.
        paint.shader = SweepGradient(cx, cy, IntArray(colors.size) { alpha(colors[it], strength * .45f) }, null)
        for (width in floatArrayOf(.11f, .07f, .035f)) {
            paint.strokeWidth = radius * width
            c.drawCircle(cx, cy, radius, paint)
        }
    }

    private fun sparks(c: Canvas, cx: Float, cy: Float, unit: Float, visible: Float, time: Float, style: RingStyle, tint: Tint) {
        paint.style = Paint.Style.FILL
        val count = SPARKS.size * style.sparks.coerceIn(0, 200) / 100
        for (i in 0 until count) {
            val s = SPARKS[i % SPARKS.size]
            // The second set is the first one turned round, so extra sparks don't sit on top.
            val turn = if (i < SPARKS.size) 0f else 2.4f
            val drift = 1f + .035f * sin(time * 5f + i)
            val x = (s.x * cos(turn) - s.y * sin(turn)) * unit * drift
            val y = (s.x * sin(turn) + s.y * cos(turn)) * unit * drift
            val half = s.length * unit * .5f
            val thick = s.width * unit * .62f
            // A drop shape: round bright head, thin tail.
            drop.rewind()
            drop.moveTo(-half, 0f)
            drop.lineTo(half - thick, -thick)
            drop.quadTo(half + thick, 0f, half - thick, thick)
            drop.close()
            matrix.setRotate(s.angle + Math.toDegrees(turn.toDouble()).toFloat())
            matrix.postTranslate(cx + x, cy + y)
            drop.transform(matrix)
            val color = if (tint.spark == 0) s.color else tint.spark
            paint.shader = RadialGradient(cx + x, cy + y, thick * 3.4f, alpha(color, visible * .4f), alpha(color, 0f), Shader.TileMode.CLAMP)
            c.drawCircle(cx + x, cy + y, thick * 3.4f, paint)
            paint.shader = null
            paint.color = alpha(color, visible * .95f)
            c.drawPath(drop, paint)
        }
    }

    private fun tint(name: String) = when (name) {
        "ice" -> Tint(0xFFD6F0FF.toInt(), 0xFF6FD3FF.toInt(), 0xFF3D6BFF.toInt(), 0xFFCDEBFF.toInt())
        "fire" -> Tint(0xFFFFD9B0.toInt(), 0xFFFF8A2A.toInt(), 0xFFFF2D3A.toInt(), 0xFFFFC27A.toInt())
        "neon" -> Tint(0xFFF2C8FF.toInt(), 0xFFFF2FD0.toInt(), 0xFF22E5FF.toInt(), 0xFFFF9BEA.toInt())
        "mint" -> Tint(0xFFD4FFE9.toInt(), 0xFF3DFFB0.toInt(), 0xFF27C4C4.toInt(), 0xFFB8FFD9.toInt())
        else -> Tint(Color.WHITE, 0xFFFF9C6B.toInt(), 0xFF6F9BFF.toInt(), 0)
    }

    private fun alpha(color: Int, a: Float) = (color and 0x00FFFFFF) or ((a.coerceIn(0f, 1f) * 255).toInt() shl 24)

    private companion object {
        val SPARKS = arrayOf(
        Spark(0.621f, -1.678f, 178f, 0.036f, 0.009f, 0xFFFCD1AD.toInt()),
        Spark(1.134f, -1.643f, 30f, 0.211f, 0.026f, 0xFFF3816B.toInt()),
        Spark(0.105f, -1.55f, 35f, 0.093f, 0.032f, 0xFFEBBEFD.toInt()),
        Spark(-0.151f, -1.547f, 28f, 0.093f, 0.038f, 0xFFECDEE8.toInt()),
        Spark(-0.394f, -1.515f, 16f, 0.086f, 0.024f, 0xFFECA8DC.toInt()),
        Spark(-0.632f, -1.422f, 10f, 0.095f, 0.04f, 0xFFDDD3FF.toInt()),
        Spark(1.011f, -1.332f, 66f, 0.098f, 0.025f, 0xFFEDC9E4.toInt()),
        Spark(0.9f, -1.339f, 68f, 0.055f, 0.025f, 0xFFFFBFC5.toInt()),
        Spark(-0.909f, -1.333f, 178f, 0.138f, 0.038f, 0xFFFFECE6.toInt()),
        Spark(1.162f, -1.246f, 73f, 0.1f, 0.039f, 0xFFDBB9FF.toInt()),
        Spark(0.882f, -1.204f, 71f, 0.121f, 0.033f, 0xFFFFEEF6.toInt()),
        Spark(-0.326f, -1.169f, 37f, 0.028f, 0.012f, 0xFFF4D3D8.toInt()),
        Spark(-0.296f, -1.158f, 7f, 0.031f, 0.013f, 0xFFF6DEE1.toInt()),
        Spark(0.49f, -1.09f, 52f, 0.028f, 0.016f, 0xFFFAF4F8.toInt()),
        Spark(-0.905f, -1.076f, 175f, 0.102f, 0.023f, 0xFFFBCBC4.toInt()),
        Spark(-1.258f, -0.833f, 156f, 0.063f, 0.018f, 0xFFDDBAF7.toInt()),
        Spark(-1.249f, -0.624f, 166f, 0.082f, 0.043f, 0xFFFAE3E7.toInt()),
        Spark(1.599f, -0.544f, 102f, 0.153f, 0.042f, 0xFFFFFAF3.toInt()),
        Spark(1.768f, -0.521f, 104f, 0.108f, 0.049f, 0xFFFFEFFA.toInt()),
        Spark(1.423f, -0.476f, 104f, 0.103f, 0.029f, 0xFFE1B6EF.toInt()),
        Spark(-1.321f, -0.476f, 156f, 0.08f, 0.045f, 0xFFF8E4E0.toInt()),
        Spark(1.614f, -0.144f, 121f, 0.064f, 0.033f, 0xFFD6A2D0.toInt()),
        Spark(-1.836f, -0.093f, 123f, 0.118f, 0.03f, 0xFFFFD9EA.toInt()),
        Spark(-1.616f, -0.05f, 126f, 0.074f, 0.027f, 0xFFD3B0F3.toInt()),
        Spark(1.247f, 0.154f, 134f, 0.151f, 0.034f, 0xFFF5DEE0.toInt()),
        Spark(-1.386f, 0.31f, 115f, 0.14f, 0.039f, 0xFFF1E7FF.toInt()),
        Spark(-1.754f, 0.348f, 107f, 0.124f, 0.041f, 0xFFFBECFF.toInt()),
        Spark(-1.823f, 0.391f, 108f, 0.11f, 0.044f, 0xFFDCDAFF.toInt()),
        Spark(-1.248f, 0.504f, 107f, 0.167f, 0.043f, 0xFFF6EBFF.toInt()),
        Spark(1.519f, 0.542f, 142f, 0.108f, 0.041f, 0xFFDCB5EB.toInt()),
        Spark(-0.708f, 1.053f, 73f, 0.151f, 0.04f, 0xFFFFF6FF.toInt()),
        Spark(1.224f, 1.016f, 163f, 0.127f, 0.032f, 0xFFF9E1F2.toInt()),
        Spark(-0.623f, 1.194f, 66f, 0.159f, 0.048f, 0xFFF6F1FF.toInt()),
        Spark(1.205f, 1.199f, 166f, 0.135f, 0.036f, 0xFFFFF1F5.toInt()),
        Spark(0.329f, 1.236f, 24f, 0.178f, 0.027f, 0xFFFFE0E9.toInt()),
        Spark(0.736f, 1.244f, 5f, 0.141f, 0.041f, 0xFFD6BCEA.toInt()),
        )
    }
}
