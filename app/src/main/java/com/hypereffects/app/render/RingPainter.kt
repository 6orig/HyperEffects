package com.hypereffects.app.render

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import kotlin.math.cos
import kotlin.math.max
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
    private val shape = Path()
    private val box = RectF()
    private val stops = floatArrayOf(.75f, .85f, .90f, .93f, 1.03f, 1.05f, 1.10f, 1.15f, 1.20f, 1.25f, 1.30f, 1.40f, 1.50f, 1.60f, 1.75f)
    private val rest = floatArrayOf(0f, .25f, .70f, 1f, 1f, .80f, .45f, .22f, .08f, .02f, 0f, 0f, 0f, 0f, 0f)
    private val full = floatArrayOf(0f, .30f, .80f, 1f, 1f, .80f, .72f, .65f, .50f, .40f, .33f, .24f, .17f, .11f, 0f)

    /**
     * [restPx] is the resting radius in pixels, [radius] its current multiple, [release] 0..1 after
     * the finger lifts, [time] in seconds, [label] what to write inside the ring.
     */
    fun draw(
        c: Canvas, cx: Float, cy: Float, restPx: Float, radius: Float, sparkAlpha: Float, release: Float,
        time: Float, style: RingStyle, label: String? = null,
    ) {
        val kind = style.text("release")
        // "Fade" holds the ring at its size and lets it disappear instead of shrinking.
        val fading = kind == "fade" && release > 0f
        val grown = (if (fading) RingMotion.MAX_RADIUS else radius) - 1f
        val scale = 1f + grown * style.percent("growth")
        val energy = (grown / (RingMotion.MAX_RADIUS - 1f)).coerceIn(0f, 1f)
        val breathe = if (style.on("breathe") && energy == 0f) 1f + .035f * sin(time * 2.4f) else 1f
        val r = restPx * scale * breathe
        val tint = tint(style, time)
        var visible = style.percent("opacity")
        if (fading) visible *= 1f - release
        val glow = style.percent("glow")

        paint.shader = null
        paint.pathEffect = null
        paint.style = Paint.Style.FILL
        if (style.on("dim") && energy > 0f) {
            val d = .34f * energy * style.percent("dimAmount") * visible
            paint.color = Color.WHITE
            paint.shader = RadialGradient(
                cx, cy, r, intArrayOf(alpha(0xFF2A1220.toInt(), d), alpha(0xFF2A1220.toInt(), d * .82f), 0),
                floatArrayOf(0f, .65f, .93f), Shader.TileMode.CLAMP,
            )
            c.drawCircle(cx, cy, r, paint)
        }

        val outer = stops[stops.size - 1]
        val thick = style.percent("thick")
        val dashed = style.on("dashed")
        val colors = IntArray(stops.size) { i ->
            val core = stops[i] in .92f..1.04f
            var a = rest[i] + (full[i] - rest[i]) * energy
            if (!core) a *= glow
            // The solid core is stroked on its own, so its thickness and dashes can change.
            alpha(tint.light, (if (core) a * .35f else a) * visible)
        }
        paint.color = Color.WHITE
        paint.shader = RadialGradient(cx, cy, r * outer, colors, FloatArray(stops.size) { stops[it] / outer }, Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, r * outer, paint)

        paint.style = Paint.Style.STROKE
        if (style.on("fringe")) {
            val strength = (.28f + .27f * energy) * glow * visible
            edge(c, cx, cy, r * 1.085f, intArrayOf(tint.a, Color.WHITE, tint.b, Color.WHITE, tint.a), strength)
            edge(c, cx, cy, r * .915f, intArrayOf(tint.b, Color.WHITE, tint.a, Color.WHITE, tint.b), strength)
        }
        paint.shader = null
        paint.strokeWidth = r * .10f * thick
        paint.color = alpha(Color.WHITE, visible)
        if (dashed) paint.pathEffect = DashPathEffect(floatArrayOf(r * .22f, r * .12f), time * r * .3f)
        c.drawCircle(cx, cy, r, paint)
        paint.pathEffect = null

        if (style.on("echo")) {
            paint.strokeWidth = r * .03f
            paint.color = alpha(tint.a, .7f * visible)
            c.drawCircle(cx, cy, r * 1.3f, paint)
        }
        if (style.on("waves") && energy > 0f) {
            paint.strokeWidth = r * .025f
            for (i in 0 until 3) {
                val p = (time * 1.2f + i / 3f) % 1f
                paint.color = alpha(tint.light, (1f - p) * .6f * energy * visible)
                c.drawCircle(cx, cy, r * (1f + p * .8f), paint)
            }
        }
        if (style.on("orbit")) {
            paint.strokeWidth = r * .06f
            paint.strokeCap = Paint.Cap.ROUND
            paint.color = alpha(tint.b, visible)
            box.set(cx - r * 1.18f, cy - r * 1.18f, cx + r * 1.18f, cy + r * 1.18f)
            c.drawArc(box, time * 220f % 360f, 70f, false, paint)
            paint.strokeCap = Paint.Cap.BUTT
        }
        paint.style = Paint.Style.FILL
        if (style.on("core")) {
            paint.color = alpha(Color.WHITE, .85f * visible)
            c.drawCircle(cx, cy, r * .09f, paint)
        }
        if (label != null) {
            paint.color = alpha(Color.WHITE, visible)
            paint.textAlign = Paint.Align.CENTER
            paint.textSize = restPx * .42f
            c.drawText(label, cx, cy + paint.textSize * .35f, paint)
        }
        val word = when (style.text("text")) {
            "unlock" -> "Unlock"
            "hello" -> "Hello"
            "welcome" -> "Welcome"
            "ni" -> "你好"
            else -> null
        }
        if (word != null) {
            paint.color = alpha(Color.WHITE, visible)
            paint.textAlign = Paint.Align.CENTER
            paint.textSize = restPx * .36f
            c.drawText(word, cx, cy + r * 1.35f + paint.textSize, paint)
        }

        if (sparkAlpha > 0f) {
            val burst = if (kind == "burst") 1f + release * .7f else 1f
            val unit = restPx * (1f + (RingMotion.MAX_RADIUS - 1f) * max(style.percent("growth"), .3f))
            sparks(c, cx, cy, unit * style.percent("sparkReach") * burst, sparkAlpha * visible, time, style, tint)
        }
    }

    private fun edge(c: Canvas, cx: Float, cy: Float, radius: Float, colors: IntArray, strength: Float) {
        // Three strokes, wide and faint to narrow, give a soft edge without a blur filter.
        paint.color = Color.WHITE
        paint.shader = SweepGradient(cx, cy, IntArray(colors.size) { alpha(colors[it], strength * .45f) }, null)
        for (width in floatArrayOf(.11f, .07f, .035f)) {
            paint.strokeWidth = radius * width
            c.drawCircle(cx, cy, radius, paint)
        }
    }

    private fun sparks(c: Canvas, cx: Float, cy: Float, unit: Float, visible: Float, time: Float, style: RingStyle, tint: Tint) {
        paint.style = Paint.Style.FILL
        val count = SPARKS.size * style.number("sparks") / 100
        val kind = style.text("sparkShape")
        val spin = time * style.percent("sparkSpin") * 2f
        val size = style.percent("sparkSize")
        for (i in 0 until count) {
            val s = SPARKS[i % SPARKS.size]
            // The second set is the first one turned round, so extra sparks don't sit on top.
            val turn = (if (i < SPARKS.size) 0f else 2.4f) + spin
            val drift = 1f + .035f * sin(time * 5f + i)
            val x = (s.x * cos(turn) - s.y * sin(turn)) * unit * drift
            val y = (s.x * sin(turn) + s.y * cos(turn)) * unit * drift
            val half = s.length * unit * .5f * size
            val thick = s.width * unit * .62f * size
            val shine = if (style.on("twinkle")) visible * (.55f + .45f * sin(time * 11f + i * 1.7f)) else visible
            val color = if (tint.spark == 0) s.color else tint.spark
            paint.color = Color.WHITE
            paint.shader = RadialGradient(cx + x, cy + y, thick * 3.4f, alpha(color, shine * .4f), alpha(color, 0f), Shader.TileMode.CLAMP)
            c.drawCircle(cx + x, cy + y, thick * 3.4f, paint)
            paint.shader = null
            paint.color = alpha(color, shine * .95f)
            build(kind, half, thick)
            matrix.setRotate(s.angle + Math.toDegrees(turn.toDouble()).toFloat())
            matrix.postTranslate(cx + x, cy + y)
            shape.transform(matrix)
            c.drawPath(shape, paint)
        }
    }

    /** One spark of the chosen shape around the origin, pointing right. */
    private fun build(kind: String, half: Float, thick: Float) {
        shape.rewind()
        val d = thick * 1.5f
        when (kind) {
            "dot" -> shape.addCircle(0f, 0f, d * .8f, Path.Direction.CW)
            "square" -> shape.addRect(-d * .7f, -d * .7f, d * .7f, d * .7f, Path.Direction.CW)
            "line" -> shape.addRect(-half * 1.4f, -thick * .35f, half * 1.4f, thick * .35f, Path.Direction.CW)
            "star" -> {
                for (k in 0 until 10) {
                    val a = k * Math.PI.toFloat() / 5f
                    val rr = if (k % 2 == 0) d * 1.4f else d * .55f
                    if (k == 0) shape.moveTo(rr, 0f) else shape.lineTo(cos(a) * rr, sin(a) * rr)
                }
                shape.close()
            }
            "heart" -> {
                shape.moveTo(0f, d)
                shape.cubicTo(-d * 2f, -d * .3f, -d * .7f, -d * 1.6f, 0f, -d * .5f)
                shape.cubicTo(d * .7f, -d * 1.6f, d * 2f, -d * .3f, 0f, d)
                shape.close()
            }
            else -> {
                // A drop: round bright head, thin tail.
                shape.moveTo(-half, 0f)
                shape.lineTo(half - thick, -thick)
                shape.quadTo(half + thick, 0f, half - thick, thick)
                shape.close()
            }
        }
    }

    private fun tint(style: RingStyle, time: Float): Tint = when (style.text("color")) {
        "ice" -> Tint(0xFFD6F0FF.toInt(), 0xFF6FD3FF.toInt(), 0xFF3D6BFF.toInt(), 0xFFCDEBFF.toInt())
        "fire" -> Tint(0xFFFFD9B0.toInt(), 0xFFFF8A2A.toInt(), 0xFFFF2D3A.toInt(), 0xFFFFC27A.toInt())
        "neon" -> Tint(0xFFF2C8FF.toInt(), 0xFFFF2FD0.toInt(), 0xFF22E5FF.toInt(), 0xFFFF9BEA.toInt())
        "mint" -> Tint(0xFFD4FFE9.toInt(), 0xFF3DFFB0.toInt(), 0xFF27C4C4.toInt(), 0xFFB8FFD9.toInt())
        "ruby" -> Tint(0xFFFFC9D2.toInt(), 0xFFFF2655.toInt(), 0xFFB3003C.toInt(), 0xFFFF8DA3.toInt())
        "gold" -> Tint(0xFFFFF0BE.toInt(), 0xFFFFC933.toInt(), 0xFFFF8F00.toInt(), 0xFFFFE27A.toInt())
        "ocean" -> Tint(0xFFBDEBFF.toInt(), 0xFF00B8D9.toInt(), 0xFF0052CC.toInt(), 0xFF8FE3F5.toInt())
        "sunset" -> Tint(0xFFFFD6C2.toInt(), 0xFFFF7A59.toInt(), 0xFF8E44AD.toInt(), 0xFFFFB199.toInt())
        "violet" -> Tint(0xFFE4D4FF.toInt(), 0xFF9B6BFF.toInt(), 0xFF5B2BD9.toInt(), 0xFFCBB2FF.toInt())
        "lime" -> Tint(0xFFEEFFC2.toInt(), 0xFFB6FF1A.toInt(), 0xFF39C40A.toInt(), 0xFFDBFF80.toInt())
        "sakura" -> Tint(0xFFFFE3EE.toInt(), 0xFFFF9EC4.toInt(), 0xFFFF5C9A.toInt(), 0xFFFFC7DD.toInt())
        "aurora" -> Tint(0xFFCFFFF1.toInt(), 0xFF2BFFB2.toInt(), 0xFF7A5CFF.toInt(), 0xFFA8FFE4.toInt())
        "mono" -> Tint(0xFFFFFFFF.toInt(), 0xFFD0D0D0.toInt(), 0xFF8A8A8A.toInt(), 0xFFF2F2F2.toInt())
        "lava" -> Tint(0xFFFFC2A1.toInt(), 0xFFFF4D00.toInt(), 0xFF9E0000.toInt(), 0xFFFF9A5C.toInt())
        "sky" -> Tint(0xFFE0F4FF.toInt(), 0xFF87CEFA.toInt(), 0xFF4FA3FF.toInt(), 0xFFD4EEFF.toInt())
        "candy" -> Tint(0xFFFFE0F5.toInt(), 0xFFFF6FD8.toInt(), 0xFF3EDBF0.toInt(), 0xFFFFC2EC.toInt())
        "emerald" -> Tint(0xFFC8FFDC.toInt(), 0xFF00D26A.toInt(), 0xFF00804A.toInt(), 0xFF93F5BD.toInt())
        "peach" -> Tint(0xFFFFE7D6.toInt(), 0xFFFFB38A.toInt(), 0xFFFF7E67.toInt(), 0xFFFFD3B8.toInt())
        "toxic" -> Tint(0xFFE8FFB8.toInt(), 0xFFCCFF00.toInt(), 0xFF00FF6A.toInt(), 0xFFE4FF66.toInt())
        "rainbow" -> fromHue(time * 90f % 360f)
        "custom" -> fromHue(style.number("hue").toFloat())
        else -> Tint(Color.WHITE, 0xFFFF9C6B.toInt(), 0xFF6F9BFF.toInt(), 0)
    }

    private fun fromHue(h: Float): Tint {
        fun c(hue: Float, s: Float) = Color.HSVToColor(floatArrayOf(hue % 360f, s, 1f))
        return Tint(c(h, .2f), c(h, .8f), c(h + 40f, .85f), c(h, .4f))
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
