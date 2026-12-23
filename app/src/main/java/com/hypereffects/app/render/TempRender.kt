package com.hypereffects.app.render

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.hypereffects.app.core.TempBits
import com.hypereffects.app.core.TempCentre
import com.hypereffects.app.core.TempDesign
import com.hypereffects.app.core.TempEdge
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sin

private const val TEMP_TAU = (PI * 2).toFloat()

/** A repeatable random number in 0..1. */
private fun tempRnd(i: Int, k: Int): Float {
    val v = sin(i * 127.1f + k * 311.7f) * 43758.547f
    return v - floor(v)
}

/** The animation of one design. [fill] draws the dimmed background behind it. */
@Composable
fun TempCanvas(design: TempDesign, modifier: Modifier = Modifier, fill: Boolean = true) {
    val time = remember(design.id) { mutableFloatStateOf(0f) }
    LaunchedEffect(design.id) {
        var start = -1L
        while (true) withFrameNanos {
            if (start < 0) start = it
            time.floatValue = (it - start) / 1e9f
        }
    }
    Canvas(modifier.clipToBounds()) { drawTemp(design, time.floatValue, fill) }
}

fun DrawScope.drawTemp(d: TempDesign, seconds: Float, fill: Boolean) {
    val main = Color(d.main)
    val accent = Color(d.accent)
    val u = min(size.width, size.height) / 400f
    val t = seconds * d.speed
    // Frost and fire grow in over the first moments.
    val grow = (seconds * d.speed / 1.6f).coerceIn(0f, 1f).let { 1 - (1 - it) * (1 - it) }
    if (fill) drawRect(Color(d.back), alpha = d.dim)
    val pulse = if (d.edge == TempEdge.GLOW) .55f + .35f * sin(t * 3f) else .45f
    drawRect(
        Brush.radialGradient(
            listOf(Color.Transparent, accent.copy(alpha = pulse * grow)),
            Offset(size.width / 2, size.height / 2), maxOf(size.width, size.height) * .65f,
        ),
    )
    edge(d, t, grow, u, main, accent)
    bits(d, t, u, main, accent)
    centre(d, t, grow, u, main, accent)
}

private fun DrawScope.line(c: Color, a: Offset, b: Offset, w: Float) = drawLine(c, a, b, w, StrokeCap.Round)

private fun polar(o: Offset, angle: Float, r: Float) = Offset(o.x + cos(angle) * r, o.y + sin(angle) * r)

private fun DrawScope.branch(from: Offset, angle: Float, length: Float, width: Float, depth: Int, seed: Int, c: Color) {
    val to = polar(from, angle, length)
    line(c, from, to, width)
    if (depth == 0) return
    for (k in 1..2) {
        val at = Offset(from.x + (to.x - from.x) * k / 3f, from.y + (to.y - from.y) * k / 3f)
        for (side in intArrayOf(-1, 1)) {
            branch(at, angle + side * (.7f + .3f * tempRnd(seed, k)), length * .42f, width * .6f, depth - 1, seed * 3 + k, c)
        }
    }
}

private fun DrawScope.edge(d: TempDesign, t: Float, grow: Float, u: Float, main: Color, accent: Color) {
    val w = size.width
    val h = size.height
    val count = (14 * d.amount).toInt().coerceIn(4, 28)
    when (d.edge) {
        TempEdge.NONE, TempEdge.GLOW -> Unit
        TempEdge.FROST -> for (i in 0 until count) {
            val along = (i + tempRnd(i, 1)) / count * 2 * (w + h)
            val (from, angle) = when {
                along < w -> Offset(along, 0f) to TEMP_TAU / 4
                along < w + h -> Offset(w, along - w) to TEMP_TAU / 2
                along < 2 * w + h -> Offset(along - w - h, h) to -TEMP_TAU / 4
                else -> Offset(0f, along - 2 * w - h) to 0f
            }
            branch(from, angle + (tempRnd(i, 2) - .5f), (50 + 60 * tempRnd(i, 3)) * u * d.size * grow, 3f * u, 2, i + 1, main.copy(alpha = .75f))
        }
        TempEdge.ICICLES -> {
            val n = count + 4
            for (i in 0 until n) {
                val wide = w / n
                val long = (30 + 110 * tempRnd(i, 4)) * u * d.size * grow
                val path = Path().apply {
                    moveTo(i * wide - wide * .2f, 0f)
                    lineTo(i * wide + wide * 1.2f, 0f)
                    lineTo(i * wide + wide * (.3f + .4f * tempRnd(i, 5)), long)
                    close()
                }
                drawPath(path, Brush.verticalGradient(listOf(main.copy(alpha = .9f), accent.copy(alpha = .5f)), 0f, long + 1f))
                // A drip that forms at the tip and falls.
                val f = (t * .35f + tempRnd(i, 6)) % 1f
                if (i % 3 == 0) drawCircle(main.copy(alpha = 1 - f), 3.5f * u, Offset(i * wide + wide * .5f, long + f * f * h * .5f))
            }
        }
        TempEdge.ICE -> {
            val inset = 18 * u
            for (k in 0..2) {
                val g = inset * (k + .4f) * grow
                drawRoundRect(
                    main.copy(alpha = .55f - k * .16f), Offset(g, g), Size(w - 2 * g, h - 2 * g),
                    CornerRadius(46 * u), style = Stroke((14 - k * 4) * u * d.size),
                )
            }
            for (i in 0 until count) {
                val corner = Offset(if (i % 2 == 0) 0f else w, if (i / 2 % 2 == 0) 0f else h)
                val base = kotlin.math.atan2(h / 2 - corner.y, w / 2 - corner.x)
                val a = base + (tempRnd(i, 7) - .5f) * 1.4f
                val long = (60 + 120 * tempRnd(i, 8)) * u * d.size * grow
                val path = Path().apply {
                    moveTo(corner.x, corner.y)
                    val l = polar(corner, a - .16f, long * .6f)
                    val tip = polar(corner, a, long)
                    val r = polar(corner, a + .16f, long * .5f)
                    lineTo(l.x, l.y); lineTo(tip.x, tip.y); lineTo(r.x, r.y); close()
                }
                drawPath(path, main.copy(alpha = .28f))
                drawPath(path, main.copy(alpha = .8f), style = Stroke(1.5f * u))
            }
        }
        TempEdge.CRACKS -> for (i in 0 until count.coerceAtMost(12)) {
            var at = Offset(if (i % 2 == 0) 0f else w, tempRnd(i, 9) * h)
            var a = if (i % 2 == 0) 0f else TEMP_TAU / 2
            val steps = (7 * grow).toInt()
            for (s in 0 until steps) {
                a += (tempRnd(i * 13 + s, 10) - .5f) * 1.5f
                val next = polar(at, a, (22 + 20 * tempRnd(s, i)) * u * d.size)
                line(accent.copy(alpha = .5f), at, next, (9 - s) * u)
                line(main, at, next, (4 - s * .45f) * u)
                at = next
            }
        }
        TempEdge.FLAMES -> for (layer in 0..2) {
            val tall = (150 - layer * 38) * u * d.size * grow
            val n = 9 + layer * 3
            val path = Path().apply {
                moveTo(0f, h)
                lineTo(0f, h - tall * .4f)
                for (i in 0 until n) {
                    val wide = w / n
                    val flick = .65f + .35f * sin(t * (6 + 3 * tempRnd(i, layer)) + i * 2.1f)
                    val tip = h - tall * (.5f + .8f * tempRnd(i, layer + 11)) * flick
                    val x = i * wide
                    quadraticTo(x + wide * .1f, tip + tall * .4f, x + wide * .5f + sin(t * 4 + i) * wide * .3f, tip)
                    quadraticTo(x + wide * .9f, tip + tall * .4f, x + wide, h - tall * .3f)
                }
                lineTo(w, h)
                close()
            }
            drawPath(path, (if (layer == 2) main else accent).copy(alpha = .55f + layer * .15f))
        }
        TempEdge.WAVES -> for (i in 0 until count) {
            val y = h - ((t * .12f + i.toFloat() / count) % 1f) * h
            val path = Path().apply {
                moveTo(0f, y)
                var x = 0f
                while (x <= w) {
                    lineTo(x, y + sin(x / (38 * u) + t * 4 + i) * 9 * u * d.size)
                    x += 12 * u
                }
            }
            drawPath(path, (if (i % 2 == 0) main else accent).copy(alpha = .35f * (y / h).coerceIn(0f, 1f) + .08f), style = Stroke(5 * u))
        }
    }
}

private fun DrawScope.flake(at: Offset, r: Float, turn: Float, c: Color, width: Float) {
    for (k in 0 until 6) {
        val a = turn + k * TEMP_TAU / 6
        line(c, at, polar(at, a, r), width)
        val mid = polar(at, a, r * .6f)
        line(c, mid, polar(mid, a + .8f, r * .32f), width * .8f)
        line(c, mid, polar(mid, a - .8f, r * .32f), width * .8f)
    }
}

private fun DrawScope.bits(d: TempDesign, t: Float, u: Float, main: Color, accent: Color) {
    if (d.bits == TempBits.NONE) return
    val rising = d.bits == TempBits.EMBERS || d.bits == TempBits.SPARKS || d.bits == TempBits.SMOKE || d.bits == TempBits.BUBBLES
    val n = ((if (d.bits == TempBits.SMOKE) 18 else 55) * d.amount).toInt()
    for (i in 0 until n) {
        val rate = .06f + .14f * tempRnd(i, 20)
        val f = (t * rate * (if (d.bits == TempBits.DROPS || d.bits == TempBits.SPARKS) 3f else 1f) + tempRnd(i, 21)) % 1f
        val x = tempRnd(i, 22) * size.width + sin(t * (1 + tempRnd(i, 23)) + i) * 16 * u
        val y = (if (rising) 1 - f else f) * (size.height + 40 * u) - 20 * u
        val at = Offset(x, y)
        val r = (3 + 7 * tempRnd(i, 24)) * u * d.size
        val c = if (i % 3 == 0) accent else main
        when (d.bits) {
            TempBits.NONE -> Unit
            TempBits.SNOW -> drawCircle(c.copy(alpha = .85f), r * .6f, at)
            TempBits.CRYSTALS -> flake(at, r * 1.7f, t * (tempRnd(i, 25) - .5f) * 2, c.copy(alpha = .9f), 1.6f * u)
            TempBits.SHARDS -> {
                val a = t * (tempRnd(i, 25) - .5f) * 3 + i
                val path = Path().apply {
                    val p0 = polar(at, a, r * 2.2f)
                    val p1 = polar(at, a + 1.57f, r * .6f)
                    val p2 = polar(at, a + 3.14f, r * 2.2f)
                    val p3 = polar(at, a - 1.57f, r * .6f)
                    moveTo(p0.x, p0.y); lineTo(p1.x, p1.y); lineTo(p2.x, p2.y); lineTo(p3.x, p3.y); close()
                }
                drawPath(path, c.copy(alpha = .65f))
            }
            TempBits.BUBBLES -> {
                drawCircle(c.copy(alpha = .8f), r * 1.4f, at, style = Stroke(1.6f * u))
                drawCircle(Color.White.copy(alpha = .7f), r * .25f, at + Offset(-r * .5f, -r * .5f))
            }
            TempBits.DROPS -> line(c.copy(alpha = .7f), at, at + Offset(0f, r * 2.6f), 2.4f * u)
            TempBits.EMBERS -> {
                drawCircle(accent.copy(alpha = .3f * (1 - f)), r * 1.6f, at)
                drawCircle(main.copy(alpha = 1 - f), r * .55f, at)
            }
            TempBits.SPARKS -> line(c.copy(alpha = 1 - f), at, at + Offset((tempRnd(i, 26) - .5f) * 14 * u, r * 3), 2.2f * u)
            TempBits.SMOKE -> drawCircle(main.copy(alpha = .1f * (1 - f)), r * (4 + f * 7), at)
            TempBits.STARS -> {
                val still = Offset(tempRnd(i, 22) * size.width, tempRnd(i, 27) * size.height)
                val s = r * abs(sin(t * 2 + i))
                line(c, still - Offset(s, 0f), still + Offset(s, 0f), 1.5f * u)
                line(c, still - Offset(0f, s), still + Offset(0f, s), 1.5f * u)
            }
        }
    }
}

private fun DrawScope.centre(d: TempDesign, t: Float, grow: Float, u: Float, main: Color, accent: Color) {
    val o = Offset(size.width / 2, size.height * .42f)
    val r = 70 * u * d.size * (.4f + .6f * grow)
    when (d.centre) {
        TempCentre.NONE -> Unit
        TempCentre.SNOWFLAKE -> {
            flake(o, r * 1.15f, t * .4f, accent.copy(alpha = .5f), 13 * u)
            flake(o, r * 1.15f, t * .4f, main, 5 * u)
        }
        TempCentre.CUBE -> {
            val s = r * 1.3f
            val top = o - Offset(s / 2, s / 2 - sin(t * 2) * 6 * u)
            val lift = Offset(s * .25f, -s * .25f)
            drawRoundRect(accent.copy(alpha = .45f), top, Size(s, s), CornerRadius(12 * u))
            drawRoundRect(main, top, Size(s, s), CornerRadius(12 * u), style = Stroke(4 * u))
            val tr = top + Offset(s, 0f)
            val br = top + Offset(s, s)
            line(main, top, top + lift, 3 * u)
            line(main, tr, tr + lift, 3 * u)
            line(main, br, br + lift, 3 * u)
            line(main, top + lift, tr + lift, 3 * u)
            line(main, tr + lift, br + lift, 3 * u)
            line(Color.White.copy(alpha = .8f), top + Offset(s * .18f, s * .2f), top + Offset(s * .18f, s * .6f), 5 * u)
        }
        TempCentre.THERMOMETER -> {
            val tall = r * 2
            val wide = r * .36f
            val top = o - Offset(wide / 2, tall / 2)
            val bulb = o + Offset(0f, tall / 2)
            val level = if (d.mode == com.hypereffects.app.core.TempMode.HOT) .88f + .05f * sin(t * 5) else .14f + .03f * sin(t * 5)
            drawRoundRect(Color.White.copy(alpha = .18f), top, Size(wide, tall), CornerRadius(wide / 2))
            drawCircle(accent, wide * .9f, bulb)
            val filled = tall * (1 - (1 - level) * grow)
            drawRoundRect(accent, Offset(top.x + wide * .2f, top.y + tall - filled), Size(wide * .6f, filled), CornerRadius(wide * .3f))
            drawRoundRect(main, top, Size(wide, tall), CornerRadius(wide / 2), style = Stroke(3.5f * u))
            drawCircle(main, wide * .9f, bulb, style = Stroke(3.5f * u))
        }
        TempCentre.FLAME -> for (layer in 0..1) {
            val s = r * (1.2f - layer * .55f)
            val base = o + Offset(0f, r * .9f)
            val sway = sin(t * 7 + layer) * s * .12f
            val path = Path().apply {
                moveTo(base.x, base.y)
                cubicTo(base.x - s, base.y, base.x - s * .8f, base.y - s, base.x + sway, base.y - s * 1.9f)
                cubicTo(base.x + s * .15f, base.y - s * 1.1f, base.x + s, base.y - s, base.x + s * .75f, base.y - s * .4f)
                cubicTo(base.x + s * .6f, base.y - s * .05f, base.x + s * .3f, base.y, base.x, base.y)
                close()
            }
            drawPath(path, if (layer == 0) accent else main)
        }
        TempCentre.SUN -> {
            drawCircle(accent.copy(alpha = .35f), r * (.95f + .08f * sin(t * 4)), o)
            drawCircle(main, r * .6f, o)
            for (k in 0 until 12) {
                val a = t * .6f + k * TEMP_TAU / 12
                line(main, polar(o, a, r * .8f), polar(o, a, r * (1.05f + .15f * sin(t * 5 + k))), 7 * u)
            }
        }
        TempCentre.RING -> for (k in 0..2) {
            val s = r * (1.1f - k * .24f)
            drawArc(
                if (k == 1) accent else main, t * (90 + k * 50) * (if (k % 2 == 0) 1 else -1), 250f * grow, false,
                o - Offset(s, s), Size(s * 2, s * 2), style = Stroke(7 * u, cap = StrokeCap.Round),
            )
        }
    }
}
