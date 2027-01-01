package com.hypereffects.app.island

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path

/** Small icons drawn on a 24 by 24 grid, so they stay sharp at any island size. */
object Glyphs {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    fun draw(c: Canvas, g: Glyph, x: Float, y: Float, size: Float, colour: Int, alpha: Float = 1f) {
        c.save()
        c.translate(x - size / 2, y - size / 2)
        c.scale(size / 24, size / 24)
        p.color = colour
        p.alpha = (alpha.coerceIn(0f, 1f) * 255).toInt()
        p.strokeWidth = 2.2f
        p.strokeCap = Paint.Cap.ROUND
        p.strokeJoin = Paint.Join.ROUND
        path.rewind()
        fun line(vararg v: Float) {
            p.style = Paint.Style.STROKE
            for (i in 0 until v.size / 2 - 1) c.drawLine(v[i * 2], v[i * 2 + 1], v[i * 2 + 2], v[i * 2 + 3], p)
        }
        fun ring(cx: Float, cy: Float, r: Float) { p.style = Paint.Style.STROKE; c.drawCircle(cx, cy, r, p) }
        fun dot(cx: Float, cy: Float, r: Float) { p.style = Paint.Style.FILL; c.drawCircle(cx, cy, r, p) }
        fun box(l: Float, t: Float, r: Float, b: Float, round: Float, filled: Boolean = false) {
            p.style = if (filled) Paint.Style.FILL else Paint.Style.STROKE
            c.drawRoundRect(l, t, r, b, round, round, p)
        }
        fun shape(vararg v: Float, filled: Boolean = true) {
            path.moveTo(v[0], v[1])
            for (i in 1 until v.size / 2) path.lineTo(v[i * 2], v[i * 2 + 1])
            path.close()
            p.style = if (filled) Paint.Style.FILL else Paint.Style.STROKE
            c.drawPath(path, p)
        }
        fun arc(cx: Float, cy: Float, r: Float, from: Float, sweep: Float) {
            p.style = Paint.Style.STROKE
            c.drawArc(cx - r, cy - r, cx + r, cy + r, from, sweep, false, p)
        }
        when (g) {
            Glyph.BOLT -> shape(14f, 1f, 4f, 14f, 11f, 14f, 9f, 23f, 20f, 9f, 13f, 9f)
            Glyph.CLOCK -> { ring(12f, 12f, 9.5f); line(12f, 6.5f, 12f, 12f, 16f, 14f) }
            Glyph.STOPWATCH -> { ring(12f, 13.5f, 8.5f); line(12f, 9f, 12f, 13.5f); line(9f, 2f, 15f, 2f); line(19f, 5f, 21f, 7f) }
            Glyph.BELL -> { shape(5f, 17f, 7f, 14f, 7f, 9f, 9f, 5f, 12f, 4f, 15f, 5f, 17f, 9f, 17f, 14f, 19f, 17f); dot(12f, 20f, 2f) }
            Glyph.PHONE -> { p.style = Paint.Style.STROKE; path.moveTo(5f, 4f); path.quadTo(3f, 7f, 8f, 14f); path.quadTo(14f, 21f, 19f, 20f); c.drawPath(path, p); line(5f, 4f, 9f, 8f); line(16f, 15f, 19f, 20f) }
            Glyph.THERMO -> { box(9.5f, 2f, 14.5f, 16f, 2.5f); dot(12f, 18f, 4.5f); line(12f, 9f, 12f, 17f) }
            Glyph.BATTERY -> { box(2f, 7f, 19f, 17f, 3f); box(5f, 10f, 12f, 14f, 1f, true); line(22f, 10f, 22f, 14f) }
            Glyph.PLUG -> { line(8f, 2f, 8f, 8f); line(16f, 2f, 16f, 8f); box(5f, 8f, 19f, 15f, 4f, true); line(12f, 15f, 12f, 22f) }
            Glyph.LEAF -> { p.style = Paint.Style.FILL; path.moveTo(4f, 20f); path.quadTo(3f, 5f, 21f, 3f); path.quadTo(20f, 20f, 4f, 20f); c.drawPath(path, p) }
            Glyph.CALENDAR -> { box(3f, 5f, 21f, 21f, 3f); line(3f, 10f, 21f, 10f); line(8f, 2f, 8f, 6f); line(16f, 2f, 16f, 6f); dot(8f, 15f, 1.6f) }
            Glyph.GLOBE -> { ring(12f, 12f, 9.5f); line(3f, 12f, 21f, 12f); p.style = Paint.Style.STROKE; c.drawOval(8f, 2.5f, 16f, 21.5f, p) }
            Glyph.CHAT -> { box(3f, 4f, 21f, 17f, 6f, true); shape(6f, 15f, 5f, 21f, 12f, 16f) }
            Glyph.MAIL -> { box(2f, 5f, 22f, 19f, 3f); line(3f, 7f, 12f, 14f, 21f, 7f) }
            Glyph.ARROW -> shape(12f, 2f, 21f, 21f, 12f, 17f, 3f, 21f)
            Glyph.DOWNLOAD -> { line(12f, 3f, 12f, 15f); line(7f, 11f, 12f, 16f, 17f, 11f); line(4f, 21f, 20f, 21f) }
            Glyph.NOTE -> { dot(7f, 18f, 3.5f); dot(17f, 16f, 3.5f); line(10.5f, 18f, 10.5f, 5f, 20.5f, 3f, 20.5f, 16f) }
            Glyph.SPEAKER -> { shape(3f, 9f, 7f, 9f, 13f, 4f, 13f, 20f, 7f, 15f, 3f, 15f); arc(13f, 12f, 4f, -55f, 110f); arc(13f, 12f, 8f, -55f, 110f) }
            Glyph.MUTE -> { shape(3f, 9f, 7f, 9f, 13f, 4f, 13f, 20f, 7f, 15f, 3f, 15f); line(16f, 9f, 22f, 15f); line(22f, 9f, 16f, 15f) }
            Glyph.HEADPHONES -> { arc(12f, 13f, 9f, 180f, 180f); box(3f, 13f, 7.5f, 21f, 2f, true); box(16.5f, 13f, 21f, 21f, 2f, true) }
            Glyph.TORCH -> { shape(7f, 2f, 17f, 2f, 17f, 6f, 15f, 9f, 15f, 22f, 9f, 22f, 9f, 9f, 7f, 6f) }
            Glyph.VIBRATE -> { box(8f, 4f, 16f, 20f, 2f); line(4f, 8f, 4f, 16f); line(20f, 8f, 20f, 16f); line(1f, 10f, 1f, 14f); line(23f, 10f, 23f, 14f) }
            Glyph.MOON -> { p.style = Paint.Style.FILL; path.moveTo(15f, 3f); path.cubicTo(1f, 2f, -1f, 21f, 13f, 21f); path.quadTo(19f, 21f, 21f, 15f); path.cubicTo(11f, 19f, 8f, 8f, 15f, 3f); c.drawPath(path, p) }
            Glyph.WIFI -> { arc(12f, 19f, 14f, 228f, 84f); arc(12f, 19f, 8.5f, 228f, 84f); dot(12f, 18.5f, 2f) }
            Glyph.LOCK -> { box(5f, 11f, 19f, 21f, 3f, true); arc(12f, 9f, 5f, 180f, 180f); line(7f, 9f, 7f, 11f); line(17f, 9f, 17f, 11f) }
            Glyph.PLANE -> shape(12f, 2f, 14f, 9f, 22f, 14f, 22f, 16f, 14f, 13f, 13.5f, 19f, 16f, 21f, 16f, 22f, 12f, 21f, 8f, 22f, 8f, 21f, 10.5f, 19f, 10f, 13f, 2f, 16f, 2f, 14f, 10f, 9f)
            Glyph.RAIN -> { dot(8f, 9f, 5f); dot(14f, 8f, 6f); box(4f, 8f, 20f, 14f, 3f, true); for (k in 0..2) line(8f + k * 4.5f, 17f, 6.5f + k * 4.5f, 21f) }
            Glyph.PLAY -> shape(6f, 3f, 21f, 12f, 6f, 21f)
            Glyph.PAUSE -> { box(5f, 3f, 10f, 21f, 1.5f, true); box(14f, 3f, 19f, 21f, 1.5f, true) }
            Glyph.NEXT -> { shape(3f, 5f, 12f, 12f, 3f, 19f); shape(12f, 5f, 21f, 12f, 12f, 19f) }
            Glyph.PREVIOUS -> { shape(21f, 5f, 12f, 12f, 21f, 19f); shape(12f, 5f, 3f, 12f, 12f, 19f) }
        }
        c.restore()
    }

}
