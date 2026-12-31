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
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

private const val LEAVE = .3f

/** A value that springs from one state to the next and can be asked about any moment. */
class Glide(private var from: Float) {
    var to = from
        private set
    private var at = 0f

    fun go(target: Float, now: Float) {
        if (target == to) return
        from = value(now, .3f)
        to = target
        at = now
    }

    fun value(now: Float, bounce: Float): Float = lerp(from, to, IslandPainter.spring(now - at, bounce))
}

/** Where the island is in its life, in seconds on the same clock as the drawing. */
class IslandLife(var shownAt: Float) {
    /** 1 when it is the big card. */
    val card = Glide(0f)
    /** 1 when it has shrunk to a bead. */
    val bead = Glide(0f)
    var leavingAt = -1f
}

/** Draws the island. Everything follows from the settings, the readings and the time, so a preview looks the same as the real one. */
class IslandPainter {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG)
    private val body = Path()
    private val path = Path()
    private val faces = HashMap<String, Typeface>()
    private val icons = HashMap<String, Path>()

    /** The outline as points, with the distance walked at each, for lights that run along it. */
    private var px = FloatArray(200)
    private var py = FloatArray(200)
    private var walked = FloatArray(201)
    private var n = 0

    /** Size of one dp, and of the island in its three forms, set by [measure]. */
    private var d = 1f
    var restW = 0f
        private set
    var restH = 0f
        private set
    var cardW = 0f
        private set
    var cardH = 0f
        private set
    var beadD = 0f
        private set

    /** Size at the moment last drawn. */
    var nowW = 0f
        private set
    var nowH = 0f
        private set

    /** Buttons on the card as last drawn: what they do, then left, top, right and bottom from the island's middle. */
    val buttons = ArrayList<Pair<String, FloatArray>>()

    private lateinit var v: Values
    private lateinit var pal: Palette
    private lateinit var data: IslandData
    private var t = 0f
    private var leftW = 0f
    private var rightW = 0f

    companion object {
        /** Room around the island for its glow, sparks and movement, in dp. */
        const val MARGIN = 34f
        private const val WHITE = -1
        private const val BLACK = 0xFF000000.toInt()

        fun spring(t: Float, bounce: Float) = if (t <= 0f) 0f else 1 - exp(-lerp(16f, 7f, bounce) * t) * cos(lerp(3f, 16f, bounce) * t)

        /** Seconds the island needs to close. */
        fun leaveTime(v: Values) = LEAVE / v.f("leave_speed")
    }

    private fun face(id: String, bold: Boolean): Typeface = faces.getOrPut("$id$bold") {
        val family = when (id) {
            "light" -> "sans-serif-light"
            "condensed" -> "sans-serif-condensed"
            "serif" -> "serif"
            "mono" -> "monospace"
            "cursive" -> "cursive"
            else -> "sans-serif-medium"
        }
        Typeface.create(family, if (bold) Typeface.BOLD else Typeface.NORMAL)
    }

    private fun type(size: Float) {
        text.typeface = face(v.s("font"), v.b("bold"))
        text.letterSpacing = v.f("spacing")
        text.textSize = size
        text.textAlign = Paint.Align.LEFT
    }

    /** Works out how big the island is in each of its three forms. */
    fun measure(v: Values, data: IslandData, density: Float) {
        this.v = v
        this.data = data
        d = density * v.f("size")
        restH = v.f("height") * d
        val gap = v.f("gap") * d
        val icon = if (v.s("icon") == "none") 0f else v.f("icon_size") * d + if (v.b("ring")) 5 * d else 0f
        val size = v.f("text_size") * d
        type(size)
        leftW = text.measureText(Island.say(v.s("say_left"), data, v))
        type(size * v.f("under_size"))
        leftW = max(leftW, text.measureText(Island.say(v.s("say_under"), data, v)))
        type(size * v.f("right_size"))
        rightW = text.measureText(Island.say(v.s("say_right"), data, v))
        if (v.b("turns")) for (k in listOf("turn_a", "turn_b")) rightW = max(rightW, text.measureText(Island.say(v.s(k), data, v)))
        val parts = listOf(icon, leftW, rightW).filter { it > 0 }
        val wide = v.f("width") * d
        restW = max(if (v.b("fit")) min(2 * v.f("pad") * d + parts.sum() + gap * (parts.size - 1).coerceAtLeast(0) + 2 * d, wide) else wide, min(restH, wide))
        cardW = max(v.f("card_width") * d, restW)
        cardH = restH + 8 * d
        if (v.b("card_bar")) cardH += 22 * d
        cardH += (Island.cells(data, v).size + columns() - 1) / columns() * 44 * d
        if (v.b("card_graph")) cardH += 62 * d
        if (v.b("card_buttons")) cardH += 46 * d
        beadD = restH.coerceAtMost(72 * d) * v.f("bead_size")
    }

    private fun columns() = v.f("card_columns").toInt().coerceAtLeast(1)

    private fun levelHue(): Float {
        val q = data.level / 100f
        val low = v.f("low_at")
        return when {
            q <= low -> v.f("low_hue")
            q < .55f -> lerp(v.f("low_hue"), v.f("mid_hue"), smooth(low, max(.55f, low + .05f), q) * .6f + .4f)
            else -> lerp(v.f("mid_hue"), v.f("full_hue"), smooth(.55f, .95f, q))
        }
    }

    private fun colour(what: String, second: Boolean = false): Int {
        val how = v.s("${what}_colour")
        val c = when (how) {
            "theme" -> pal.v1
            "theme2" -> pal.v2
            "own" -> hsv(v.f("${what}_hue"), .78f, 1f)
            "level" -> hsv(levelHue(), .8f, 1f)
            "rainbow" -> hsv((t * 60 + if (second) 90 else 0) % 360, .75f, 1f)
            "white" -> WHITE
            "black" -> BLACK
            else -> if (dark()) mixColor(pal.onSurface, WHITE, .4f) else 0xFF16161C.toInt()
        }
        return if (!second) c else if (how == "theme") pal.v2 else if (how == "rainbow") c else mixColor(c, BLACK, .35f)
    }

    /** Whether light text is the readable choice on this background. */
    private fun dark() = when (v.s("back")) {
        "white" -> false
        "own", "blend", "rainbow" -> v.f("back_light") < .72f || v.f("back_sat") > .6f && v.f("back_light") < .85f
        else -> true
    }

    private fun add(x: Float, y: Float) {
        if (n == px.size) { px = px.copyOf(n * 2); py = py.copyOf(n * 2); walked = FloatArray(n * 2 + 1) }
        px[n] = x
        py[n++] = y
    }

    /** One corner of the box, walked from its first straight edge to the next. [sx] and [sy] point out of the box. */
    private fun corner(cx: Float, cy: Float, sx: Int, sy: Int, first: Boolean, r: Float, kind: String) {
        if (r < .5f) return add(cx, cy)
        for (i in 0..14) {
            // 0 is on the level edge, 1 on the upright one.
            val k = if (first) i / 14f else 1 - i / 14f
            val s = sin(k * TAU / 4)
            val c = cos(k * TAU / 4).coerceAtLeast(0f)
            when (kind) {
                "cut" -> add(cx - sx * r * (1 - k), cy - sy * r * k)
                "scoop" -> add(cx - sx * r * c, cy - sy * r * s)
                "smooth" -> add(cx - sx * r * (1 - s.pow(.62f)), cy - sy * r * (1 - c.pow(.62f)))
                else -> add(cx - sx * r * (1 - s), cy - sy * r * (1 - c))
            }
        }
    }

    private fun bite(x: Float, y: Float, side: Int) {
        val r = 7 * d
        for (i in 0..12) { val a = i / 12f * TAU / 2; add(x - side * r * sin(a), y - side * r * cos(a)) }
    }

    /** Fills the points with the island's shape inside the given box, clockwise from the middle of the top. */
    private fun trace(l: Float, tp: Float, r: Float, b: Float, card: Float) {
        n = 0
        val h = b - tp
        val shape = v.s("shape")
        val most = min(r - l, h) / 2
        val rad = lerp(v.f("corner") * most, min(v.f("card_corner") * d, most), card.coerceIn(0f, 1f)).coerceIn(0f, most)
        val mid = (tp + b) / 2
        add((l + r) / 2, tp)
        when (shape) {
            "arrow" -> {
                val k = min(h / 2, (r - l) / 4) * (.4f + .6f * v.f("corner")) * (1 - card.coerceIn(0f, 1f) * .7f)
                add(r - k, tp); add(r, mid); add(r - k, b); add(l + k, b); add(l, mid); add(l + k, tp)
            }
            "notch" -> {
                val e = min(10 * d, h * .3f)
                val rr = min(rad, h - e - 1)
                for (i in 0..8) { val a = i / 8f * TAU / 4; add(r + e - e * sin(a), tp + e - e * cos(a)) }
                corner(r, b, 1, 1, false, rr, "round")
                corner(l, b, -1, 1, true, rr, "round")
                for (i in 0..8) { val a = i / 8f * TAU / 4; add(l - e + e * cos(a), tp + e - e * sin(a)) }
            }
            else -> {
                val small = if (shape == "leaf") rad * .2f else rad
                corner(r, tp, 1, -1, true, small, shape)
                if (shape == "ticket") bite(r, mid, 1)
                corner(r, b, 1, 1, false, rad, shape)
                corner(l, b, -1, 1, true, small, shape)
                if (shape == "ticket") bite(l, mid, -1)
                corner(l, tp, -1, -1, false, rad, shape)
            }
        }
        walked[0] = 0f
        for (i in 0 until n) { val j = (i + 1) % n; walked[i + 1] = walked[i] + hypot(px[j] - px[i], py[j] - py[i]) }
    }

    private fun whole(p: Path) {
        p.rewind()
        for (i in 0 until n) if (i == 0) p.moveTo(px[0], py[0]) else p.lineTo(px[i], py[i])
        p.close()
    }

    private var spotX = 0f
    private var spotY = 0f

    /** Puts [spotX], [spotY] at [q] of the way round. */
    private fun along(q: Float) {
        val at = fract(q) * walked[n]
        var lo = 0
        var hi = n - 1
        while (lo < hi) { val m = (lo + hi + 1) / 2; if (walked[m] <= at) lo = m else hi = m - 1 }
        val j = (lo + 1) % n
        val k = ((at - walked[lo]) / (walked[lo + 1] - walked[lo]).coerceAtLeast(.001f)).coerceIn(0f, 1f)
        spotX = lerp(px[lo], px[j], k)
        spotY = lerp(py[lo], py[j], k)
    }

    /** Part of the outline, from [a] to [b] of the way round. */
    private fun part(a: Float, b: Float) {
        path.rewind()
        val steps = ((b - a) * 90).toInt().coerceIn(2, 120)
        for (i in 0..steps) { along(lerp(a, b, i / steps.toFloat()).coerceAtMost(a + .9999f)); if (i == 0) path.moveTo(spotX, spotY) else path.lineTo(spotX, spotY) }
    }

    // What the opening, closing and resting moves do to the island: shift, stretch, turn and fade.
    private var dx = 0f
    private var dy = 0f
    private var sx = 1f
    private var sy = 1f
    private var turn = 0f
    private var fade = 1f

    private fun scale(x: Float, y: Float = x) { sx *= x; sy *= y }

    /** [q] is how much of the island is still missing: 1 is gone, 0 is in place, a little below 0 is the bounce. */
    private fun pose(style: String, q: Float) {
        val far = 30 * d * q
        when (style) {
            "drop" -> { dy -= far; scale(1 - .45f * q) }
            "rise" -> { dy += far; scale(1 - .45f * q) }
            "left" -> { dx -= far; scale(1 - .3f * q) }
            "right" -> { dx += far; scale(1 - .3f * q) }
            "grow" -> scale(1 - q)
            "pop" -> scale(1 + .22f * q)
            "unfold" -> scale(1 - q, 1f)
            "flip" -> scale(1f, 1 - q)
            "spin" -> { scale(1 - q); turn -= 200 * q }
            "stretch" -> scale(1 + .15f * q, 1 - .92f * q)
        }
        fade *= ((1 - q.coerceIn(0f, 1f)) * if (style == "fade" || style == "pop") 1.2f else 3f).coerceAtMost(1f)
    }

    private fun open(life: IslandLife, now: Float): Float {
        if (!v.b("bead_first")) return 1f
        val o = spring((now - life.shownAt) * v.f("enter_speed") - .16f, v.f("bounce"))
        val c = if (life.leavingAt < 0) 0f else ((now - life.leavingAt) * v.f("leave_speed") / .2f).coerceIn(0f, 1f)
        return (o * (1 - c * c)).coerceIn(0f, 1.06f)
    }

    private fun shapeAt(life: IslandLife, now: Float) {
        val b = v.f("bounce")
        val card = life.card.value(now, b * .8f)
        val bead = life.bead.value(now, b * .8f)
        nowW = max(lerp(lerp(lerp(restH, restW, open(life, now)), cardW, card), beadD, bead), 4 * d)
        nowH = max(lerp(lerp(restH, cardH, card), beadD, bead), 4 * d)
        dx = 0f; dy = 0f; sx = 1f; sy = 1f; turn = v.f("tilt"); fade = 1f
        pose(v.s("enter"), 1 - spring((now - life.shownAt) * v.f("enter_speed"), b))
        if (life.leavingAt >= 0) { val k = ((now - life.leavingAt) * v.f("leave_speed") / LEAVE).coerceIn(0f, 1f); pose(v.s("leave"), k * k) }
        val i = now * v.f("idle_speed")
        val a = v.f("idle_size")
        when (v.s("idle")) {
            "float" -> dy += sin(i * 1.7f) * 9 * a * d
            "breathe" -> scale(1 + sin(i * 2.2f) * .08f * a)
            "sway" -> turn += sin(i * 1.9f) * 6 * a
            "jelly" -> { val k = sin(i * 3.4f) * .09f * a; scale(1 + k, 1 - k * 1.6f) }
            "shake" -> { val k = fract(i * .45f); if (k < .22f) dx += sin(k * 90) * 7 * a * d * (1 - k / .22f) }
            "circle" -> { dx += cos(i * 2) * 6 * a * d; dy += sin(i * 2) * 6 * a * d }
        }
    }

    /** [place] is told the size and answers with the middle, so the island can grow away from an edge. */
    fun draw(c: Canvas, v: Values, palette: Palette, data: IslandData, life: IslandLife, now: Float, density: Float, place: (Float, Float) -> Pair<Float, Float>) {
        if (now < life.shownAt) return
        pal = palette
        t = now - life.shownAt
        measure(v, data, density)
        val shutter = v.f("motion_blur") * .09f
        shapeAt(life, now)
        val w1 = nowW * sx
        val h1 = nowH * sy
        val x1 = dx
        val y1 = dy
        shapeAt(life, now - shutter)
        // Motion blur: where it was a moment ago, faint, under where it is now.
        if (shutter > 0 && maxOf(abs(w1 - nowW * sx), abs(h1 - nowH * sy), abs(x1 - dx), abs(y1 - dy)) > 3 * d) for (g in 5 downTo 1) {
            shapeAt(life, now - shutter * g / 5)
            enter(c, place)
            trace(-nowW / 2, -nowH / 2, nowW / 2, nowH / 2, life.card.value(now, 0f))
            whole(body)
            fill.shader = null
            fill.color = pal.v1.withAlpha(.12f * fade)
            c.drawPath(body, fill)
            c.restore()
        }
        shapeAt(life, now)
        val card = life.card.value(now, v.f("bounce") * .8f).coerceIn(0f, 1f)
        val bead = life.bead.value(now, 0f).coerceIn(0f, 1f)
        val w = nowW
        val h = nowH
        val l = -w / 2
        val top = -h / 2
        enter(c, place)
        val see = fade * v.f("opacity")
        val far = (MARGIN + 14) * d
        val layered = see < .995f
        if (layered) c.saveLayerAlpha(l - far, top - far, -l + far, -top + far, (see * 255).toInt())

        rings(c, l, top, card)
        trace(l, top, -l, -top, card)
        whole(body)
        halo(c)
        val effect = v.s("sparks")
        if (effect != "none" && effect != "snow" && effect != "rain") sparks(c, effect, l, top, w, h)

        ground(c, l, top, w, h)
        c.save()
        c.clipPath(body)
        level(c, l, top, w, h, data.level / 100f * (1 - exp(-3.6f / v.f("fill_time") * (t - .15f).coerceAtLeast(0f))), lerp(1f, .55f, card))
        if (effect == "snow" || effect == "rain") inside(c, effect == "snow", l, top, w, h)
        light(c, l, top, w, h)
        c.restore()
        edge(c, l, top, w, h, card)

        row(c, l, top, w, h, open(life, now).coerceIn(0f, 1f) * (1 - bead), bead, card)
        buttons.clear()
        if (card > .4f) details(c, l, top, w, ((card - .4f) / .6f).coerceIn(0f, 1f))
        if (layered) c.restore()
        c.restore()
    }

    private fun enter(c: Canvas, place: (Float, Float) -> Pair<Float, Float>) {
        val (x, y) = place(nowW, nowH)
        c.save()
        c.translate(x + dx, y + dy)
        c.rotate(turn)
        c.scale(max(sx, .001f), max(sy, .001f))
    }

    private fun stroke(k: Int, wide: Float) {
        line.shader = null
        line.color = k
        line.strokeWidth = wide
    }

    private fun flat(k: Int) {
        fill.shader = null
        fill.color = k
    }

    private fun gradient(s: Shader) {
        fill.color = WHITE
        fill.shader = s
    }

    private fun rings(c: Canvas, l: Float, top: Float, card: Float) {
        for (i in 0 until v.f("rings").toInt()) {
            val k = (t - .12f - i * .2f) / .9f
            if (k <= 0 || k >= 1) continue
            val g = easeOut(k) * 26 * d
            trace(l - g, top - g, -l + g, -top + g, card)
            whole(path)
            stroke(pal.v1.withAlpha((1 - k) * .8f), (1 - k) * 4 * d)
            c.drawPath(path, line)
        }
    }

    private fun halo(c: Canvas) {
        val s = v.f("shadow")
        if (s > 0) {
            c.save()
            c.translate(0f, 4 * d)
            for (i in 1..6) { stroke(BLACK.withAlpha(.085f * s), i * 4.4f * d); c.drawPath(body, line) }
            c.restore()
        }
        val g = v.f("glow")
        if (g > 0) {
            val beat = if (v.b("glow_beat")) .72f + .28f * sin(t * 3.2f) else 1f
            val k = colour("glow")
            // Ever wider, ever fainter strokes add up to a soft light.
            for (i in 1..9) { val u = i / 9f; stroke(k.withAlpha(.20f * g * beat * (1 - u * .82f)), u * u * 2 * v.f("glow_size") * d); c.drawPath(body, line) }
        }
    }

    private fun ground(c: Canvas, l: Float, top: Float, w: Float, h: Float) {
        val sat = v.f("back_sat")
        val bright = v.f("back_light")
        val main = hsv(v.f("back_hue"), sat, bright)
        val run = t * v.f("back_run")
        fun slope(colours: IntArray): LinearGradient {
            val a = v.f("back_turn") * TAU / 360
            val r = (abs(cos(a)) * w + abs(sin(a)) * h) / 2
            return LinearGradient(l + w / 2 - cos(a) * r, top + h / 2 - sin(a) * r, l + w / 2 + cos(a) * r, top + h / 2 + sin(a) * r, colours, null, Shader.TileMode.CLAMP)
        }
        when (v.s("back")) {
            "theme" -> flat(pal.surface)
            "black" -> flat(BLACK)
            "white" -> flat(0xFFF8F8FC.toInt())
            "own" -> flat(main)
            "blend" -> {
                val other = hsv(v.f("back_hue2"), sat, bright)
                val k = .5f - .5f * cos(run * 1.5f)
                gradient(slope(intArrayOf(mixColor(main, other, k), mixColor(main, other, .5f), mixColor(other, main, k))))
            }
            "rainbow" -> gradient(slope(IntArray(7) { hsv((it * 60 + 360 - run * 60 % 360) % 360, sat, bright) }))
            "glass" -> gradient(LinearGradient(0f, top, 0f, top + h, main.withAlpha(.42f), main.withAlpha(.24f), Shader.TileMode.CLAMP))
            else -> return
        }
        c.drawPath(body, fill)
        fill.shader = null
    }

    /** Draws the level with x running the way it fills, whichever side that starts from. */
    private fun level(c: Canvas, l: Float, top: Float, w: Float, h: Float, q: Float, strength: Float) {
        val style = v.s("fill")
        if (style == "none") return
        val a = v.f("fill_alpha") * strength
        val from = v.s("fill_from")
        c.save()
        when {
            // A bar always runs sideways; "bottom" and "top" say which edge it lies on.
            from == "left" || style == "line" && (from == "up" || from == "down") -> { c.translate(l, top); fillTo(c, style, w, h, q, a) }
            from == "right" -> { c.translate(l + w, top); c.scale(-1f, 1f); fillTo(c, style, w, h, q, a) }
            from == "middle" -> {
                c.translate(l + w / 2, top)
                fillTo(c, style, w / 2, h, q, a)
                c.scale(-1f, 1f)
                fillTo(c, style, w / 2, h, q, a)
            }
            from == "down" -> { c.translate(l, top + h); c.rotate(-90f); fillTo(c, style, h, w, q, a) }
            else -> { c.translate(l + w, top); c.rotate(90f); fillTo(c, style, h, w, q, a) }
        }
        c.restore()
    }

    private fun fillTo(c: Canvas, style: String, len: Float, wide: Float, q: Float, a: Float) {
        // Rounding the last bit up keeps a sliver from showing when it is full.
        val end = if (q > .985f) len + 6 * d else len * q
        val run = t * v.f("wave_speed")
        val theme = v.s("fill_colour") == "theme"
        val c1 = if (theme) mixColor(pal.primaryContainer, pal.v1, .15f) else colour("fill", true)
        val c2 = if (theme) mixColor(pal.primaryContainer, pal.v2, .55f) else colour("fill")
        fun ink(k: Float) {
            if (v.b("fill_blend")) gradient(LinearGradient(0f, 0f, len, 0f, c1.withAlpha(a * k), c2.withAlpha(a * k), Shader.TileMode.CLAMP))
            else flat(c2.withAlpha(a * k))
        }
        when (style) {
            "liquid" -> {
                val size = v.f("wave_size") * .16f * min(wide, len) * (1 + 2.2f * exp(-1.6f * t)) * if (q > .985f) .2f else 1f
                val k = v.f("wave_count") * 5.2f
                val steps = (16 * v.f("wave_count")).toInt().coerceIn(16, 60)
                for (back in 1 downTo 0) {
                    path.rewind()
                    path.moveTo(0f, 0f)
                    for (i in 0..steps) {
                        val u = i / steps.toFloat()
                        path.lineTo(end + back * size * .7f + size * sin(u * k + run * 4.6f + back * 2) + size * .4f * sin(u * k * 2.1f - run * 7 + back), wide * u)
                    }
                    path.lineTo(0f, wide)
                    path.close()
                    ink(if (back == 1) .38f else 1f)
                    c.drawPath(path, fill)
                }
            }
            "flat" -> { ink(1f); c.drawRect(0f, 0f, end, wide, fill) }
            "charge" -> {
                ink(1f)
                c.drawRect(0f, 0f, end, wide, fill)
                c.save()
                c.clipRect(0f, 0f, end, wide)
                for (i in 0..2) {
                    val x = fract(run * .45f + i / 3f) * (len * 1.3f) - len * .15f
                    val r = len * .16f
                    gradient(LinearGradient(x - r, 0f, x + r * .25f, 0f, WHITE.withAlpha(0f), WHITE.withAlpha(.45f * a), Shader.TileMode.CLAMP))
                    c.drawRect(x - r, 0f, x + r * .25f, wide, fill)
                }
                c.restore()
            }
            "stripes" -> {
                ink(1f)
                c.drawRect(0f, 0f, end, wide, fill)
                c.save()
                c.clipRect(0f, 0f, end, wide)
                flat(WHITE.withAlpha(.2f * a))
                val step = 18 * d
                val lean = min(wide * .6f, 60 * d)
                var x = -lean - step + fract(run * .8f) * step
                while (x < end) {
                    path.rewind()
                    path.moveTo(x, wide); path.lineTo(x + lean, 0f); path.lineTo(x + lean + step / 2, 0f); path.lineTo(x + step / 2, wide)
                    path.close()
                    c.drawPath(path, fill)
                    x += step
                }
                c.restore()
            }
            "segments" -> {
                val count = v.f("segments").toInt()
                val step = len / count
                val gap = min(step * .22f, 4 * d)
                for (i in 0 until count) {
                    ink(.10f + .90f * (q * count - i).coerceIn(0f, 1f))
                    c.drawRoundRect(i * step + gap / 2, 4 * d, (i + 1) * step - gap / 2, wide - 4 * d, 3 * d, 3 * d, fill)
                }
            }
            "dots" -> {
                val step = 8.5f * d
                val rows = (wide / step).toInt().coerceAtLeast(1)
                val cols = (len / step).toInt().coerceAtLeast(1)
                for (i in 0 until cols) {
                    val x = (i + .5f) * len / cols
                    ink(lerp(.14f, .65f + .35f * sin(x / (14 * d) - run * 5), smooth(end + step, end - step, x)))
                    for (j in 0 until rows) c.drawCircle(x, (j + .5f) * wide / rows, 1.7f * d, fill)
                }
            }
            "line" -> {
                val th = v.f("bar") * d
                val y = if (v.s("fill_from") == "up") 0f else wide - th
                ink(.2f)
                c.drawRect(0f, y, len, y + th, fill)
                ink(1f)
                c.drawRoundRect(-th, y, end, y + th, th / 2, th / 2, fill)
            }
        }
        if (style == "liquid" || style == "flat" || style == "charge" || style == "stripes") for (i in 0 until v.f("bubbles").toInt()) {
            val k = fract(t * (.16f + .18f * rnd(i, 4)) + rnd(i, 1))
            flat(WHITE.withAlpha(.5f * a.coerceAtLeast(.5f) * sin(k * TAU / 2)))
            c.drawCircle(end * k, wide * (.12f + .76f * rnd(i, 2)) + sin(t * 2 + i) * 2 * d, (1 + 2.6f * rnd(i, 3)) * d, fill)
        }
        fill.shader = null
    }

    private fun light(c: Canvas, l: Float, top: Float, w: Float, h: Float) {
        val g = v.f("gloss")
        if (g > 0) {
            gradient(LinearGradient(0f, top, 0f, top + h * .55f, WHITE.withAlpha(.5f * g), WHITE.withAlpha(.04f * g), Shader.TileMode.CLAMP))
            c.drawRect(l, top, l + w, top + h * .55f, fill)
        }
        if (v.b("sweep")) {
            val every = v.f("sweep_every")
            val k = (t % every) / min(every, 1.7f)
            if (k < 1) {
                val r = min(h, 60 * d)
                val s = l - r + (w + 2 * r) * k
                gradient(LinearGradient(s - r * .7f, top, s + r * .7f, top + r * .5f, intArrayOf(0x00FFFFFF, WHITE.withAlpha(v.f("sweep_power")), 0x00FFFFFF), null, Shader.TileMode.CLAMP))
                c.drawRect(l, top, l + w, top + h, fill)
            }
        }
        fill.shader = null
    }

    private fun edge(c: Canvas, l: Float, top: Float, w: Float, h: Float, card: Float) {
        val style = v.s("line")
        if (style == "none") return
        val g = v.f("line_gap") * d
        trace(l - g, top - g, l + w + g, top + h + g, card)
        whole(path)
        val k = colour("line")
        val a = v.f("line_alpha")
        val run = t * v.f("line_speed")
        val wide = v.f("line_width") * d
        when (style) {
            "solid" -> { stroke(k.withAlpha(a), wide); c.drawPath(path, line) }
            "pulse" -> { stroke(k.withAlpha(a * (.35f + .65f * (.5f + .5f * sin(run * 4)))), wide); c.drawPath(path, line) }
            "double" -> {
                stroke(k.withAlpha(a), wide)
                c.drawPath(path, line)
                val e = g - 3 * d - wide
                trace(l - e, top - e, l + w + e, top + h + e, card)
                whole(path)
                stroke(k.withAlpha(a * .45f), wide * .7f)
                c.drawPath(path, line)
            }
            "level" -> {
                stroke(k.withAlpha(a * .2f), wide)
                c.drawPath(path, line)
                part(0f, data.level / 100f * easeOut((t / 1.2f).coerceIn(0f, 1f)))
                stroke(k.withAlpha(a), wide)
                c.drawPath(path, line)
            }
            "run" -> {
                stroke(k.withAlpha(a * .18f), wide)
                c.drawPath(path, line)
                for (side in 0..1) for (i in 0..7) {
                    val at = run * .28f + side * .5f + i * .022f
                    part(at, at + .025f)
                    stroke(k.withAlpha(a * (i + 1) / 8f), wide)
                    c.drawPath(path, line)
                }
            }
            "dash" -> {
                val count = (walked[n] / (11 * d)).toInt().coerceIn(6, 140)
                stroke(k.withAlpha(a), wide)
                for (i in 0 until count) { val at = (i + fract(run * .6f)) / count; part(at, at + .5f / count); c.drawPath(path, line) }
            }
        }
        trace(l, top, l + w, top + h, card)
    }

    private fun shapeOf(id: String): Path = icons.getOrPut(id) {
        val o = Outlines.make(id, if (id == "star" || id == "flower") 5 else 6, .5f, 0f)
        Path().apply { for (i in 0 until o.n) if (i == 0) moveTo(o.x[0], o.y[0]) else lineTo(o.x[i], o.y[i]); close() }
    }

    private fun mark(c: Canvas, id: String, x: Float, y: Float, r: Float, deg: Float, k: Int, wide: Float = 1f) {
        c.save()
        c.translate(x, y)
        c.rotate(deg)
        c.scale(r * wide, r)
        flat(k)
        c.drawPath(shapeOf(id), fill)
        c.restore()
    }

    private fun icon(c: Canvas, x: Float, y: Float, size: Float, a: Float, ringed: Boolean) {
        val id = v.s("icon")
        if (id == "none" || a <= .01f) return
        val k = colour("icon").let { if (v.s("icon_colour") == "theme") mixColor(it, WHITE, .35f) else it }
        val s = t * v.f("icon_speed")
        var r = size / 2
        var deg = 0f
        var up = 0f
        var wide = 1f
        var see = a
        when (v.s("icon_move")) {
            "beat" -> r *= 1 + .1f * sin(s * 5.5f)
            "spin" -> deg = s * 120
            "swing" -> deg = sin(s * 3) * 16
            "bounce" -> up = abs(sin(s * 3.4f)) * size * .2f
            "flip" -> wide = cos(s * 2.6f).let { if (abs(it) < .08f) .08f else it }
            "blink" -> see *= .35f + .65f * (.5f + .5f * sin(s * 5))
            "shake" -> { val q = fract(s * .6f); if (q < .3f) deg = sin(q * 70) * 14 * (1 - q / .3f) }
        }
        val glow = v.f("icon_glow")
        if (glow > 0) {
            val g = size * 1.05f * (r / (size / 2))
            gradient(RadialGradient(x, y, g, k.withAlpha(glow * a), k.withAlpha(0f), Shader.TileMode.CLAMP))
            c.drawCircle(x, y, g, fill)
        }
        val plate = v.s("plate")
        val disc = size * .78f
        if (plate != "none") { flat(k.withAlpha(a * if (plate == "solid") 1f else .2f)); c.drawCircle(x, y, disc, fill) }
        if (ringed) {
            val rr = disc + v.f("ring_width") * d * .5f
            stroke(k.withAlpha(.22f * a), v.f("ring_width") * d)
            c.drawCircle(x, y, rr, line)
            stroke(k.withAlpha(a), v.f("ring_width") * d)
            c.drawArc(x - rr, y - rr, x + rr, y + rr, -90f, 360f * data.level / 100 * easeOut((t / 1.2f).coerceIn(0f, 1f)), false, line)
        }
        val ink = if (plate == "solid") (if (k == BLACK) WHITE else BLACK) else k
        if (id == "meter") {
            c.save()
            c.translate(x, y - up)
            c.rotate(deg)
            c.scale(wide, 1f)
            val hw = r * 1.02f
            val hh = r * .56f
            stroke(ink.withAlpha(see * .8f), r * .15f)
            c.drawRoundRect(-hw, -hh, hw * .86f, hh, hh * .5f, hh * .5f, line)
            flat(ink.withAlpha(see))
            c.drawRoundRect(hw * .98f, -hh * .4f, hw * 1.14f, hh * .4f, hh * .16f, hh * .16f, fill)
            val g = r * .2f
            c.drawRoundRect(-hw + g, -hh + g, lerp(-hw + g * 1.8f, hw * .86f - g, data.level / 100f * easeOut((t / 1.2f).coerceIn(0f, 1f))), hh - g, hh * .22f, hh * .22f, fill)
            c.restore()
        } else mark(c, id, x, y - up, r, deg, ink.withAlpha(see), wide)
    }

    /** One piece of text in the space given to it. */
    private fun words(c: Canvas, s: String, x: Float, y: Float, room: Float, size: Float, k: Int, a: Float) {
        if (s.isEmpty() || a <= .01f || room <= 2 * d) return
        type(size)
        text.color = k.withAlpha(a)
        val shadow = v.f("text_shadow")
        if (shadow > 0) text.setShadowLayer(4 * d * shadow + .5f, 0f, d, BLACK.withAlpha(.75f * shadow * a)) else text.clearShadowLayer()
        val w = text.measureText(s)
        val how = v.s("long_text")
        val limit = room + 1.5f * d
        if (w <= limit) return c.drawText(s, x, y, text)
        if (how == "scroll") {
            val gap = 28 * d
            val at = ((t - 1.2f).coerceAtLeast(0f) * 34 * d) % (w + gap)
            c.save()
            c.clipRect(x, y - size * 1.2f, x + room, y + size * .5f)
            c.drawText(s, x - at, y, text)
            c.drawText(s, x - at + w + gap, y, text)
            c.restore()
            return
        }
        if (how == "shrink") {
            val k2 = max(room / w, .62f)
            type(size * k2)
            if (text.measureText(s) <= limit) return c.drawText(s, x, y - size * (1 - k2) * .3f, text)
        }
        var end = s.length
        while (end > 1 && text.measureText(s.substring(0, end).trimEnd() + "…") > room) end--
        c.drawText(s.substring(0, end).trimEnd() + "…", x, y, text)
    }

    /** The icon and the words. [o] is how far the island has opened from a bead. */
    private fun row(c: Canvas, l: Float, top: Float, w: Float, h: Float, o: Float, bead: Float, card: Float) {
        val y = top + lerp(h, restH, card) / 2
        val hasIcon = v.s("icon") != "none"
        val ringed = v.b("ring")
        val size = v.f("icon_size") * d
        val extra = if (ringed) 2.5f * d else 0f
        val pad = lerp(v.f("pad"), max(v.f("pad"), 18f), card) * d
        val gap = v.f("gap") * d
        val right = v.s("icon_side") == "right"
        val home = if (leftW + rightW == 0f) 0f else (w / 2 - pad - size / 2 - extra) * if (right) 1 else -1
        val beadText = bead > .01f && (v.s("bead_show") == "percent" || !hasIcon)
        icon(c, lerp(0f, home, o), y, lerp(size, min(size, beadD * .62f), bead), if (beadText) 1 - bead else 1f, ringed || bead > .5f && v.s("bead_show") == "ring")
        val ink = colour("text")
        if (beadText) {
            type(beadD * .34f)
            val s = Island.say("percent", data, v)
            words(c, s, -text.measureText(s) / 2, y + beadD * .12f, beadD, beadD * .34f, ink, bead)
        }

        val a = ((o - .62f) / .38f).coerceIn(0f, 1f)
        if (a <= 0f) return
        val reveal = v.s("reveal")
        val shown = ((t * v.f("enter_speed") - .32f) / .5f).coerceIn(0f, 1f)
        val side = pad + if (hasIcon) size + gap + extra * 2 else 0f
        val from = l + if (right) pad else side
        val to = l + w - if (right) side else pad
        val base = v.f("text_size") * d
        c.save()
        when (reveal) {
            "slide" -> c.translate(-(1 - a) * 14 * d, 0f)
            "rise" -> c.translate(0f, (1 - a) * 14 * d)
            "pop" -> c.scale(.6f + .4f * a, .6f + .4f * a, 0f, y)
        }
        fun typed(s: String) = if (reveal == "type") s.take((s.length * shown).roundToInt()) else s

        // The right side first: the left gets what is left over.
        val rs = base * v.f("right_size")
        val rightRoom = min(rightW, max(to - from, 0f))
        val turns = if (v.b("turns")) listOf("say_right", "turn_a", "turn_b").map(v::s).filter { it != "none" } else listOf(v.s("say_right"))
        if (turns.isNotEmpty()) {
            val every = v.f("turn_every")
            val i = (t / every).toInt()
            val k = if (turns.size > 1 && i > 0) smooth(0f, .35f, t - i * every) else 1f
            for (old in 0..1) {
                if (old == 1 && k >= 1f) break
                val count = (data.level * (1 - (1 - ((t - .25f) / .9f).coerceIn(0f, 1f)).pow(3))).roundToInt()
                val s = typed(Island.say(turns[(i - old).coerceAtLeast(0) % turns.size], data, v, if (v.b("count_up")) count else data.level))
                type(rs)
                val sw = min(text.measureText(s), rightRoom)
                words(c, s, to - sw, y + rs * .36f + if (old == 1) -k * 12 * d else (1 - k) * 12 * d, rightRoom + 1, rs, ink, a * if (old == 1) 1 - k else k)
            }
        }
        val room = to - from - if (rightW > 0) rightW + gap else 0f
        val first = Island.say(v.s("say_left"), data, v)
        val second = Island.say(v.s("say_under"), data, v)
        val us = base * v.f("under_size")
        if (first.isEmpty() || second.isEmpty()) words(c, typed(first.ifEmpty { second }), from, y + base * .36f, room, base, ink, a)
        else {
            val at = y - (base + us * 1.12f) / 2 + base * .84f
            words(c, typed(first), from, at, room, base, ink, a)
            words(c, typed(second), from, at + us * 1.2f, room, us, ink, a * .72f)
        }
        text.clearShadowLayer()
        c.restore()
    }

    private fun details(c: Canvas, l: Float, top: Float, w: Float, a: Float) {
        val pad = 18 * d
        val x = l + pad
        val wide = w - 2 * pad
        var y = top + restH + 2 * d + (1 - a) * 12 * d
        val ink = colour("text")
        val accent = colour("fill").let { if (v.s("fill_colour") == "black") ink else it }
        c.save()
        c.clipPath(body)
        if (v.b("card_bar")) {
            flat(ink.withAlpha(.16f * a))
            c.drawRoundRect(x, y, x + wide, y + 8 * d, 4 * d, 4 * d, fill)
            flat(accent.withAlpha(a))
            c.drawRoundRect(x, y, x + max(wide * data.level / 100 * a, 8 * d), y + 8 * d, 4 * d, 4 * d, fill)
            y += 22 * d
        }
        val cells = Island.cells(data, v)
        val col = wide / columns()
        cells.forEachIndexed { i, (name, value) ->
            val cx = x + i % columns() * col
            val cy = y + i / columns() * 44 * d
            words(c, name, cx, cy + 11 * d, col - 6 * d, 11 * d, ink, a * .66f)
            words(c, value, cx, cy + 29 * d, col - 6 * d, 15 * d, ink, a)
        }
        y += (cells.size + columns() - 1) / columns() * 44 * d
        if (v.b("card_graph")) {
            graph(c, x, y, wide, 48 * d, accent, ink, a)
            y += 62 * d
        }
        if (v.b("card_buttons")) {
            val bw = (wide - 2 * 8 * d) / 3
            listOf("hide" to "Hide", "full" to "Animation", "app" to "App").forEachIndexed { i, (id, name) ->
                val bx = x + i * (bw + 8 * d)
                flat(ink.withAlpha(.14f * a))
                c.drawRoundRect(bx, y, bx + bw, y + 34 * d, 17 * d, 17 * d, fill)
                type(13 * d)
                words(c, name, bx + (bw - min(text.measureText(name), bw - 10 * d)) / 2, y + 21.5f * d, bw - 10 * d, 13 * d, ink, a)
                buttons += id to floatArrayOf(bx, y - 4 * d, bx + bw, y + 38 * d)
            }
        }
        text.clearShadowLayer()
        c.restore()
    }

    private fun graph(c: Canvas, x: Float, y: Float, w: Float, h: Float, k: Int, ink: Int, a: Float) {
        val all = if (data.power.size > 1) data.power else listOf(data.watts, data.watts)
        val top = max(all.max() * 1.5f, 1f)
        fun gx(i: Int) = x + w * i / (all.size - 1)
        fun gy(i: Int) = y + h - h * (all[i] / top).coerceIn(0f, 1f)
        flat(ink.withAlpha(.08f * a))
        c.drawRoundRect(x - 4 * d, y - 4 * d, x + w + 4 * d, y + h + 4 * d, 10 * d, 10 * d, fill)
        path.rewind()
        path.moveTo(gx(0), gy(0))
        for (i in 1 until all.size) { val m = (gx(i - 1) + gx(i)) / 2; path.cubicTo(m, gy(i - 1), m, gy(i), gx(i), gy(i)) }
        stroke(k.withAlpha(a), 2 * d)
        c.drawPath(path, line)
        path.lineTo(x + w, y + h)
        path.lineTo(x, y + h)
        path.close()
        gradient(LinearGradient(0f, y, 0f, y + h, k.withAlpha(.4f * a), k.withAlpha(0f), Shader.TileMode.CLAMP))
        c.drawPath(path, fill)
        words(c, "%.1f W".format(all.last()), x + 6 * d, y + 13 * d, w, 10 * d, ink, a * .8f)
    }

    /** Things that fly around the island. */
    private fun sparks(c: Canvas, style: String, l: Float, top: Float, w: Float, h: Float) {
        val size = v.f("spark_size") * d
        val run = t * v.f("spark_speed")
        val count = v.f("spark_count").toInt()
        for (i in 0 until count) {
            val k = if (v.s("spark_colour") == "rainbow") hsv(rnd(i, 9) * 360, .8f, 1f) else mixColor(colour("spark"), WHITE, .35f * rnd(i, 8))
            when (style) {
                "sparks" -> {
                    val life = run * (.6f + .7f * rnd(i, 2)) + rnd(i, 1)
                    val q = fract(life)
                    along(rnd(i + life.toInt() * 97, 3))
                    val flat = w / h
                    val far = hypot(spotX / flat, spotY).coerceAtLeast(1f)
                    val ux = spotX / flat / far
                    val uy = spotY / far
                    val go = easeOut(q) * 26 * d
                    val tail = go + 6 * size * (1 - q)
                    stroke(k.withAlpha(1 - q), 1.8f * size * (1 - q * .5f))
                    c.drawLine(spotX + ux * go, spotY + uy * go, spotX + ux * tail, spotY + uy * tail, line)
                }
                "embers", "bubbles", "hearts" -> {
                    val life = run * (.35f + .4f * rnd(i, 2)) + rnd(i, 1)
                    val q = fract(life)
                    val x = l + h * .2f + (w - h * .4f) * rnd(i + life.toInt() * 131, 3) + sin(q * 6 + i) * 4 * d
                    val y = top + 4 * d - q * 30 * d
                    val a = sin(q * TAU / 2)
                    when (style) {
                        "hearts" -> mark(c, "heart", x, y, (3.4f + 2.4f * rnd(i, 5)) * size * (.5f + .5f * a), sin(q * 7 + i) * 18, k.withAlpha(a))
                        "bubbles" -> { stroke(k.withAlpha(a * .9f), 1.1f * d); c.drawCircle(x, y, (1.6f + 3 * rnd(i, 5)) * size, line) }
                        else -> { flat(k.withAlpha(a * .25f)); c.drawCircle(x, y, 3.6f * size, fill); flat(k.withAlpha(a)); c.drawCircle(x, y, (1 + rnd(i, 5)) * size, fill) }
                    }
                }
                "stars" -> {
                    along((i + rnd(i, 3) * .8f) / count)
                    val a = (.5f + .5f * sin(run * (2 + 3 * rnd(i, 2)) + i * 1.7f)).pow(2)
                    val out = (5 + 14 * rnd(i, 4)) * d
                    mark(c, "sparkle", spotX + out * (spotX / (w / 2)), spotY + if (spotY < 0) -out else out, (4f + 4f * rnd(i, 5)) * size * a, 0f, k.withAlpha(a))
                }
                "orbit" -> for (tail in 5 downTo 0) {
                    along(run * .16f + i / count.toFloat() - tail * .008f)
                    flat(k.withAlpha((1 - tail / 6f).pow(2)))
                    c.drawCircle(spotX + 6 * d * (spotX / (w / 2)).coerceIn(-1f, 1f), spotY + 6 * d * (spotY / (h / 2)).coerceIn(-1f, 1f), 2.4f * size * (1 - tail * .12f), fill)
                }
                "confetti" -> {
                    val q = (run * .75f - rnd(i, 1) * .12f) % 4
                    if (q !in 0f..1f) continue
                    along((i + rnd(i, 3)) / count)
                    val go = easeOut(q) * (14 + 20 * rnd(i, 4)) * d
                    mark(
                        c, if (i % 3 == 0) "capsule" else "slant", spotX + go * (spotX / (w / 2)), spotY + go * (if (spotY < 0) -1 else 1) * .8f + q * q * 16 * d,
                        3.4f * size, run * 300 * (rnd(i, 6) - .5f) + i * 40, k.withAlpha((1 - q) * 2), cos(run * 7 + i),
                    )
                }
            }
        }
    }

    /** Weather behind the words. */
    private fun inside(c: Canvas, snow: Boolean, l: Float, top: Float, w: Float, h: Float) {
        val size = v.f("spark_size") * d
        val run = t * v.f("spark_speed")
        val k = colour("spark")
        for (i in 0 until v.f("spark_count").toInt()) {
            val q = fract(run * (if (snow) .22f + .2f * rnd(i, 2) else 1.1f + .6f * rnd(i, 2)) + rnd(i, 1))
            val x = l + w * rnd(i, 3) + if (snow) sin(run * 1.4f + i) * 5 * d else -q * 6 * d
            val y = top - 4 * d + (h + 8 * d) * q
            if (snow) { flat(k.withAlpha(.75f)); c.drawCircle(x, y, (.8f + 1.3f * rnd(i, 5)) * size, fill) }
            else { stroke(k.withAlpha(.5f), 1.1f * size); c.drawLine(x, y, x - 1.6f * d, y + 8 * size, line) }
        }
    }
}
