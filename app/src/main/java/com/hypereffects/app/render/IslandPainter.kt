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
    /** Which page of the panel is showing, a number that can sit between two. */
    val page = Glide(0f)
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
    /** The panel's own movement while it opens, and how far open it is. */
    private var pdx = 0f
    private var pdy = 0f
    private var psx = 1f
    private var psy = 1f
    private var pturn = 0f
    private var pfade = 1f
    private var cardNow = 0f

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
        cardW = max(if (v.s("expand") == "none") v.f("card_width") * d else v.f("expand_w") * d, restW)
        cardH = max(panelH(data, restH), restH)
        beadD = restH.coerceAtMost(72 * d) * v.f("bead_size")
    }

    /** How tall the panel has to be for its tallest page. */
    private fun panelH(data: IslandData, restH: Float): Float {
        if (v.s("expand") == "none") {
            var h = restH + 8 * d
            if (v.b("card_bar")) h += 22 * d
            h += (Island.cells(data, v).size + columns() - 1) / columns() * 44 * d
            if (v.b("card_graph")) h += 62 * d
            if (v.b("card_buttons")) h += 46 * d
            return h
        }
        val pages = v.f("expand_pages").toInt().coerceIn(1, 4)
        var most = 0f
        for (p in 0 until pages) most = max(most, pageH(data, p))
        return max(most, v.f("expand_h") * d)
    }

    private fun pageH(data: IslandData, page: Int): Float {
        // The island itself stays at the top of the panel unless it is told to hide.
        val island = if (v.b("expand_island_away")) 0f else restH + 10 * d
        var h = island + (if (v.b("expand_header")) 56 else 14) * d + 14 * d
        when (Island.pageKind(v, page)) {
            "clock" -> h += (if (v.b("int_clock")) 92 else 26) * d + if (v.b("int_clock_date")) 20 * d else 0f
            "summary" -> {
                if (v.b("card_bar")) h += 22 * d
                h += (Island.cells(data, v).size + columns() - 1) / columns() * 40 * d
                if (v.b("card_graph")) h += 56 * d
                h += Island.graphsOn(v, page).size * v.f("graph_h") * d
            }
            else -> {
                h += Island.graphsOn(v, page).size * v.f("graph_h") * d
                h += Island.rowsOn(v, page).size * 42 * d
            }
        }
        if (v.b("int_status")) h += 18 * d
        if (v.b("int_buttons")) h += 44 * d
        if (v.f("expand_pages") > 1 && v.b("expand_dots")) h += 22 * d
        return h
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
        val cardCorner = if (v.s("expand") != "none") v.f("expand_corner") * d else v.f("card_corner") * d
        val rad = lerp(v.f("corner") * most, min(cardCorner, most), card.coerceIn(0f, 1f)).coerceIn(0f, most)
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
        val cb = if (v.s("expand") != "none") (v.f("expand_bounce") / v.f("expand_speed").coerceAtLeast(.3f)).coerceIn(0f, 1.2f) else b * .8f
        val card = life.card.value(now, cb)
        val bead = life.bead.value(now, b * .8f)
        nowW = max(lerp(lerp(lerp(restH, restW, open(life, now)), cardW, card), beadD, bead), 4 * d)
        nowH = max(lerp(lerp(restH, cardH, card), beadD, bead), 4 * d)
        dx = 0f; dy = 0f; sx = 1f; sy = 1f; turn = v.f("tilt"); fade = 1f
        pose(v.s("enter"), 1 - spring((now - life.shownAt) * v.f("enter_speed"), b))
        if (life.leavingAt >= 0) { val k = ((now - life.leavingAt) * v.f("leave_speed") / LEAVE).coerceIn(0f, 1f); pose(v.s("leave"), k * k) }
        val c = card.coerceIn(0f, 1f)
        cardNow = c
        pdx = 0f; pdy = 0f; psx = 1f; psy = 1f; pturn = 0f; pfade = 1f
        if (c > 0f && v.s("expand") != "none") {
            val q = 1 - c
            when (v.s("expand_style")) {
                "pop" -> { psx = 1 + .2f * q; psy = 1 + .2f * q }
                "unfold" -> psx = c.coerceAtLeast(.02f)
                "flip" -> psy = c.coerceAtLeast(.02f)
                "spin" -> pturn = q * 200
                "stretch" -> { psx = .5f + .5f * c; psy = 1.25f - .25f * c }
                "zoom" -> { psx = .25f + .75f * c; psy = .25f + .75f * c }
                "grow" -> { psx = c.coerceAtLeast(.02f); psy = c.coerceAtLeast(.02f) }
                "slide" -> pdx = q * 240 * d * if (v.s("expand_dir") == "left") -1 else 1
                "fade" -> pfade = c
            }
            if (v.b("int_float")) { pdx += sin(now * 1.7f) * 5 * d; pdy += cos(now * 1.3f) * 5 * d }
            if (v.b("int_breathe")) { psx *= 1 + sin(now * 2.2f) * .02f; psy *= 1 + sin(now * 2.2f) * .02f }
            pfade *= v.f("expand_alpha")
        }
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
        val see = fade * v.f("opacity") * lerp(1f, pfade, cardNow)
        val far = (MARGIN + 14) * d
        val layered = see < .995f
        if (layered) c.saveLayerAlpha(l - far, top - far, -l + far, -top + far, (see * 255).toInt())

        rings(c, l, top, card)
        trace(l, top, -l, -top, card)
        whole(body)
        halo(c)
        val effect = v.s("sparks")
        if (effect != "none" && effect != "snow" && effect != "rain") sparks(c, effect, l, top, w, h)

        ground(c, l, top, w, h, card)
        c.save()
        c.clipPath(body)
        if (card < .6f) level(c, l, top, w, h, data.level / 100f * (1 - exp(-3.6f / v.f("fill_time") * (t - .15f).coerceAtLeast(0f))), lerp(1f, .55f, card))
        if (effect == "snow" || effect == "rain") inside(c, effect == "snow", l, top, w, h)
        light(c, l, top, w, h)
        c.restore()
        edge(c, l, top, w, h, card)

        val panel = v.s("expand") != "none"
        val away = panel && card > .5f && v.b("expand_island_away")
        val islandScale = if (panel) lerp(1f, v.f("expand_island_scale"), card) else 1f
        row(c, l, top, w, h, open(life, now).coerceIn(0f, 1f) * (1 - bead) * (if (away) 0f else islandScale), bead, card)
        buttons.clear()
        if (card > .4f) details(c, l, top, w, ((card - .4f) / .6f).coerceIn(0f, 1f), life, now)
        if (layered) c.restore()
        c.restore()
    }

    private fun enter(c: Canvas, place: (Float, Float) -> Pair<Float, Float>) {
        val (x, y) = place(nowW, nowH)
        c.save()
        c.translate(x + dx, y + dy)
        c.rotate(turn)
        c.scale(max(sx, .001f), max(sy, .001f))
        if (cardNow > 0f) {
            c.translate(pdx * cardNow, pdy * cardNow)
            c.rotate(pturn * cardNow)
            c.scale(max(psx, .001f), max(psy, .001f))
        }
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

    /** The panel's own background, which follows its own colour settings. */
    private fun panelGround(c: Canvas, l: Float, top: Float, w: Float, h: Float) {
        val light = v.f("expand_back_light")
        val main = hsv(v.f("expand_back_hue"), .7f, light)
        when (v.s("expand_back")) {
            "theme" -> flat(pal.deep)
            "black" -> flat(BLACK)
            "white" -> flat(0xFFF8F8FC.toInt())
            "own" -> flat(main)
            "blend" -> {
                val other = hsv(v.f("expand_back_hue2"), .7f, light)
                gradient(LinearGradient(0f, top, 0f, top + h, main, other, Shader.TileMode.CLAMP))
            }
            "glass" -> gradient(LinearGradient(0f, top, 0f, top + h, main.withAlpha(.55f), main.withAlpha(.25f), Shader.TileMode.CLAMP))
            else -> return
        }
        c.drawPath(body, fill)
        fill.shader = null
    }

    private fun panelEdge(c: Canvas, l: Float, top: Float, w: Float, h: Float) {
        if (!v.b("expand_border")) return
        trace(l, top, -l, -top, 1f)
        whole(path)
        val k = panelBorder()
        val a = v.f("expand_alpha").coerceIn(0f, 1f)
        if (v.b("expand_shadow")) {
            line.setShadowLayer(14 * d, 0f, 8 * d, BLACK.withAlpha(.5f * a))
            stroke(k.withAlpha(a), v.f("expand_border_width") * d)
            c.drawPath(path, line)
            line.clearShadowLayer()
        } else {
            stroke(k.withAlpha(a), v.f("expand_border_width") * d)
            c.drawPath(path, line)
        }
        if (v.f("expand_glow") > 0f) {
            stroke(panelBorder().withAlpha(v.f("expand_glow") * a * .6f), 6 * d)
            c.drawPath(path, line)
        }
    }

    private fun ground(c: Canvas, l: Float, top: Float, w: Float, h: Float, card: Float) {
        if (card > .5f && v.s("expand") != "none") { panelGround(c, l, top, w, h); return }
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
        if (card > .5f && v.s("expand") != "none") { panelEdge(c, l, top, w, h); return }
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

    private fun details(c: Canvas, l: Float, top: Float, w: Float, a: Float, life: IslandLife, now: Float) {
        val pad = 20 * d
        val x = l + pad
        val wide = w - 2 * pad
        val ink = panelInk()
        val pages = v.f("expand_pages").toInt().coerceIn(1, 4)
        val pg = life.page.value(now, .5f).coerceIn(0f, pages - 1f)
        val at = pg.toInt().coerceIn(0, pages - 1)
        val move = pg - at
        val effect = v.s("expand_page_effect")
        val pa = a * (if (effect == "fade") 1 - move * .6f else 1f)
        val px = if (effect == "slide") -move * wide * .3f else 0f
        val py = if (effect == "flip") 1 - move * .25f else 1f
        c.save()
        c.clipPath(body)
        val island = if (v.b("expand_island_away")) 0f else restH + 10 * d
        var y = top + island + (if (v.b("expand_header")) 56 else 14) * d
        if (v.b("expand_header")) y = header(c, x, top + island + 12 * d, wide, a, ink)
        c.save()
        c.translate(px, 0f)
        c.scale(1f, max(py, .02f), 0f, y)
        pageContent(c, x, y, wide, at, pa, ink)
        c.restore()
        if (v.b("int_status")) {
            val s = v.s("int_status_own").ifBlank { data.status }
            type(11 * d * v.f("int_text_size"))
            words(c, s, x, -top - (if (v.b("int_buttons")) 50 else 14) * d, wide, 11 * d, ink, a * .75f)
        }
        if (v.b("int_buttons")) panelButtons(c, x, -top - (if (pages > 1 && v.b("expand_dots")) 20 else 6) * d - 38 * d, wide, a, ink)
        if (pages > 1 && v.b("expand_dots")) pageDots(c, 0f, -top - 13 * d, wide, at, pages, a, ink)
        text.clearShadowLayer()
        c.restore()
    }

    /** What the current page of the panel shows. */
    private fun pageContent(c: Canvas, x: Float, y: Float, wide: Float, page: Int, a: Float, ink: Int) {
        when (Island.pageKind(v, page)) {
            "clock" -> panelClock(c, x, y, wide, a, ink)
            "summary" -> summary(c, x, y, wide, page, a, ink)
            else -> {
                var cy = y
                for (i in Island.graphsOn(v, page)) {
                    chart(c, x, cy, wide, v.f("graph_h") * d, i, a, ink)
                    cy += v.f("graph_h") * d
                }
                for (r in Island.rowsOn(v, page)) {
                    panelRow(c, x, cy, wide, r, a, ink)
                    cy += 42 * d
                }
            }
        }
    }

    /** The icon, title and second line at the top of the panel. Returns where the content starts. */
    private fun header(c: Canvas, x: Float, y: Float, wide: Float, a: Float, ink: Int): Float {
        val iconId = v.s("expand_icon")
        val size = 24 * d
        val tx = x + if (iconId == "none") 0f else size + 10 * d
        val title = v.s("expand_title").ifBlank { data.status }
        val sub = v.s("expand_sub").ifBlank { data.plug }
        type(16 * d * v.f("int_text_size"))
        words(c, title, tx, y + 18 * d, wide - (tx - x) - 6 * d, 16 * d, headerInk(), a)
        type(11 * d * v.f("int_text_size"))
        words(c, sub, tx, y + 35 * d, wide - (tx - x), 11 * d, ink, a * .7f)
        if (iconId != "none") icon(c, x + size / 2, y + 23 * d, size, a, false)
        return y + 54 * d
    }

    private fun panelClock(c: Canvas, x: Float, y: Float, wide: Float, a: Float, ink: Int) {
        val size = (if (v.b("int_clock")) 44 else 20) * d * v.f("int_clock_size")
        val s = if (v.b("int_clock_blink") && (t * 2).toInt() % 2 == 1) data.clock.replace(":", " ") else data.clock
        type(size)
        words(c, s, x, y + size * .9f, wide, size, headerInk(), a)
        if (v.b("int_clock_date")) {
            type(13 * d * v.f("int_text_size"))
            words(c, data.date, x, y + size * 1.35f, wide, 13 * d, ink, a * .85f)
        }
    }

    /** One reading on the panel, which can be tapped. */
    private fun panelRow(c: Canvas, x: Float, y: Float, wide: Float, i: Int, a: Float, ink: Int) {
        val source = v.s("int_row_$i")
        val name = Island.sourceName(source)
        val value = Island.reading(source, data, v)
        val accent = accentInk()
        when (v.s("int_row_style")) {
            "pill" -> {
                flat(accent.withAlpha(.18f * a))
                c.drawRoundRect(x, y, x + wide, y + 36 * d, 18 * d, 18 * d, fill)
                type(11 * d * v.f("int_text_size"))
                words(c, name, x + 14 * d, y + 13 * d, wide - 20 * d, 11 * d, ink, a * .7f)
                type(16 * d * v.f("int_text_size"))
                words(c, value, x + 14 * d, y + 30 * d, wide - 20 * d, 16 * d, accent, a)
            }
            "big" -> {
                type(11 * d * v.f("int_text_size"))
                words(c, name, x, y + 12 * d, wide - 80 * d, 11 * d, ink, a * .7f)
                type(24 * d * v.f("int_text_size"))
                words(c, value, x, y + 34 * d, wide, 24 * d, ink, a)
            }
            else -> {
                type(11 * d * v.f("int_text_size"))
                words(c, name, x, y + 13 * d, wide * .5f, 11 * d, ink, a * .7f)
                type(16 * d * v.f("int_text_size"))
                words(c, value, x + wide * .42f, y + 15 * d, wide * .58f, 16 * d, accent, a)
            }
        }
        buttons += "row$i" to floatArrayOf(x, y - 4 * d, x + wide, y + 38 * d)
    }

    /** The buttons along the bottom of the panel. */
    private fun panelButtons(c: Canvas, x: Float, y: Float, wide: Float, a: Float, ink: Int) {
        val count = (1..4).count { v.s("int_button_$it") != "none" }
        if (count == 0) return
        val gap = 8 * d
        val bw = (wide - gap * (count - 1)) / count
        val r = when (v.s("int_button_style")) {
            "round" -> 12 * d
            "square" -> 4 * d
            else -> 19 * d
        }
        for (i in 1..count) {
            val id = v.s("int_button_$i")
            val bx = x + (i - 1) * (bw + gap)
            flat(ink.withAlpha(.13f * a))
            c.drawRoundRect(bx, y, bx + bw, y + 36 * d, r, r, fill)
            type(13 * d * v.f("int_text_size"))
            val s = v.s("int_button_${i}_words").ifBlank { actionName(id) }
            words(c, s, bx + 6 * d, y + 22 * d, bw - 12 * d, 13 * d, ink, a)
            buttons += id to floatArrayOf(bx, y - 4 * d, bx + bw, y + 38 * d)
        }
    }

    /** The dots that say which page is showing, and change it when tapped. */
    private fun pageDots(c: Canvas, x: Float, y: Float, wide: Float, at: Int, pages: Int, a: Float, ink: Int) {
        val style = v.s("expand_dots_style")
        val w = if (style == "pills") 26 * d else if (style == "numbers") 22 * d else 9 * d
        val gap = 7 * d
        val total = pages * w + (pages - 1) * gap
        val left = x + (wide - total) / 2
        for (p in 0 until pages) {
            val dx = left + p * (w + gap)
            val on = p == at
            val k = if (on) accentInk() else ink.withAlpha(.5f * a)
            if (style == "numbers") {
                flat(k.withAlpha(if (on) .25f * a else .1f * a))
                c.drawRoundRect(dx, y - 11 * d, dx + w, y + 11 * d, 11 * d, 11 * d, fill)
                type(11 * d)
                words(c, "${p + 1}", dx, y + 4 * d, w, 11 * d, k, a)
            } else {
                flat(k.withAlpha(if (on) 1f else .55f * a))
                c.drawRoundRect(dx, y - w / 2, dx + w, y + w / 2, w / 2, w / 2, fill)
            }
            buttons += "page${p + 1}" to floatArrayOf(dx - 2 * d, y - 12 * d, dx + w + 2 * d, y + 12 * d)
        }
    }

    /** The old card's own readings, kept as the Everything page. */
    private fun summary(c: Canvas, x: Float, y: Float, wide: Float, page: Int, a: Float, ink: Int) {
        val accent = accentInk()
        var sy = y
        if (v.b("card_bar")) {
            flat(ink.withAlpha(.16f * a))
            c.drawRoundRect(x, sy, x + wide, sy + 8 * d, 4 * d, 4 * d, fill)
            flat(accent.withAlpha(a))
            c.drawRoundRect(x, sy, x + max(wide * data.level / 100 * a, 8 * d), sy + 8 * d, 4 * d, 4 * d, fill)
            sy += 22 * d
        }
        val cells = Island.cells(data, v)
        val col = wide / columns()
        cells.forEachIndexed { i, (name, value) ->
            val cx = x + i % columns() * col
            val cy = sy + i / columns() * 40 * d
            words(c, name, cx, cy + 11 * d, col - 6 * d, 11 * d, ink, a * .66f)
            words(c, value, cx, cy + 28 * d, col - 6 * d, 14 * d, ink, a)
        }
        sy += (cells.size + columns() - 1) / columns() * 40 * d
        for (i in Island.graphsOn(v, page)) if (v.b("graph_on_card")) {
            chart(c, x, sy, wide, v.f("graph_h") * d, i, a, ink)
            sy += v.f("graph_h") * d
        }
        if (v.b("card_graph")) {
            graph(c, x, sy, wide, 44 * d, accent, ink, a)
            sy += 56 * d
        }
    }

    /** One of the graphs in the panel. */
    private fun chart(c: Canvas, x: Float, y: Float, w: Float, h: Float, i: Int, a: Float, ink: Int) {
        val source = Island.graphSource(v, i)
        val all = Island.series(source, data)
        if (all.isEmpty()) return
        val want = v.f("graph_points").toInt().coerceAtLeast(2)
        val pts = if (all.size >= want) all.takeLast(want) else all
        val k = graphInk(i)
        val style = v.s("graph_style")
        var top = y
        if (v.b("graph_label")) {
            type(12 * d * v.f("graph_label_size"))
            val name = Island.sourceName(source)
            words(c, name, x, y + 11 * d, w - 80 * d, 12 * d, ink, a * .8f)
            if (v.b("graph_live")) {
                type(16 * d * v.f("graph_live_size"))
                val up = if (v.b("int_count")) easeOut(((t - .2f) / .9f).coerceIn(0f, 1f)) else 1f
                words(c, Island.reading(source, data, v, up), x + w - 78 * d, y + 15 * d, 78 * d, 16 * d, k, a)
            }
            top = y + (if (v.b("graph_live")) 24 else 17) * d
        }
        val gh = (h - (top - y)).coerceAtLeast(6 * d)
        if (style != "spark" && style != "ring" && style != "gauge") {
            flat(ink.withAlpha(.06f * a))
            c.drawRoundRect(x - 3 * d, top - 3 * d, x + w + 3 * d, top + gh + 3 * d, 8 * d, 8 * d, fill)
        }
        val n = pts.size
        val maxV = pts.max()
        val minV = pts.min()
        val span = (maxV - minV).coerceAtLeast(.0001f)
        val lo = minV - span * v.f("graph_min")
        val hi = maxV + span * v.f("graph_max")
        fun gx(j: Int) = x + w * j / (n - 1).coerceAtLeast(1)
        fun gy(vv: Float) = top + gh - gh * ((vv - lo) / (hi - lo)).coerceAtLeast(0f).coerceAtMost(1f)
        if (v.b("graph_grid") && style != "spark") {
            stroke(gridInk().withAlpha(.35f * a), 1f)
            for (g in 1..3) { val at = top + gh * g / 4; c.drawLine(x, at, x + w, at, line) }
        }
        if (v.b("graph_axis") && style != "spark") {
            stroke(axisInk().withAlpha(.6f * a), 1.2f * d)
            c.drawLine(x, top + gh, x + w, top + gh, line)
        }
        val fillUnder = v.b("graph_fill") && v.s("graph_fill_style") != "none"
        when (style) {
            "bars" -> {
                val bw = (w / n * .62f).coerceAtLeast(1.5f * d)
                for (j in pts.indices) {
                    val cx = gx(j)
                    flat(k.withAlpha(a * (.45f + .55f * (pts[j] - lo) / (hi - lo).coerceAtLeast(.001f))))
                    c.drawRoundRect(cx - bw / 2, gy(pts[j]), cx + bw / 2, top + gh, bw / 2, bw / 2, fill)
                }
            }
            "dots" -> {
                val kind = v.s("graph_dots_style")
                for (j in pts.indices) {
                    val cx = gx(j)
                    val cy = gy(pts[j])
                    when (kind) {
                        "ring" -> { stroke(k.withAlpha(a), 1.6f * d); c.drawCircle(cx, cy, 3.4f * d, line) }
                        "square" -> { flat(k.withAlpha(a)); c.drawRect(cx - 3 * d, cy - 3 * d, cx + 3 * d, cy + 3 * d, fill) }
                        else -> { flat(k.withAlpha(a)); c.drawCircle(cx, cy, 3.6f * d, fill) }
                    }
                }
            }
            "steps" -> {
                path.rewind()
                path.moveTo(gx(0), gy(pts[0]))
                for (j in 1 until n) { path.lineTo(gx(j), gy(pts[j - 1])); path.lineTo(gx(j), gy(pts[j])) }
                stroke(k.withAlpha(a), 2 * d)
                c.drawPath(path, line)
            }
            "ring", "gauge" -> {
                val frac = if (source == "level") (data.level / 100f) else {
                    val top2 = when (source) { "power" -> 30f; "amps" -> 6f; "volts" -> 5f; "temp" -> 50f; else -> 100f }
                    (Island.live(source, data) / top2).coerceIn(0f, 1f)
                }
                val cx = x + w / 2
                val cy = top + gh / 2
                val r = min(w, gh) / 2 - 4 * d
                stroke(ink.withAlpha(.14f * a), 5 * d)
                c.drawCircle(cx, cy, r, line)
                stroke(k.withAlpha(a), 5 * d)
                c.drawArc(cx - r, cy - r, cx + r, cy + r, -90f, 360f * frac, false, line)
                type(15 * d * v.f("graph_live_size"))
                val up = if (v.b("int_count")) easeOut(((t - .2f) / .9f).coerceIn(0f, 1f)) else 1f
                words(c, Island.reading(source, data, v, up), cx - r, cy + 6 * d, r * 2, 15 * d, k, a)
            }
            "spark" -> {
                path.rewind()
                path.moveTo(gx(0), gy(pts[0]))
                for (j in 1 until n) path.lineTo(gx(j), gy(pts[j]))
                stroke(k.withAlpha(a), 2 * d)
                c.drawPath(path, line)
                flat(k.withAlpha(a))
                c.drawCircle(gx(n - 1), gy(pts[n - 1]), 3.4f * d, fill)
            }
            "wave" -> {
                path.rewind()
                path.moveTo(x, top + gh)
                for (j in pts.indices) path.lineTo(gx(j), gy(pts[j]) + sin(j * 1.1f + t * 3) * gh * .06f)
                path.lineTo(x + w, top + gh)
                path.close()
                gradient(LinearGradient(0f, top, 0f, top + gh, k.withAlpha(.55f * a), k.withAlpha(0f), Shader.TileMode.CLAMP))
                c.drawPath(path, fill)
                path.rewind()
                path.moveTo(gx(0), gy(pts[0]))
                for (j in 1 until n) path.lineTo(gx(j), gy(pts[j]) + sin(j * 1.1f + t * 3) * gh * .06f)
                stroke(k.withAlpha(a), 2 * d)
                c.drawPath(path, line)
            }
            "twin" -> {
                for (other in intArrayOf(i, i + 1)) {
                    if (other > 4) break
                    val src = Island.graphSource(v, other)
                    val list = Island.series(src, data)
                    if (list.isEmpty()) continue
                    val p2 = if (list.size >= want) list.takeLast(want) else list
                    val hi2 = (p2.max() * (1 + v.f("graph_max"))).coerceAtLeast(.0001f)
                    val kk = graphInk(other)
                    path.rewind()
                    path.moveTo(x, top + gh - gh * (p2[0] / hi2).coerceIn(0f, 1f))
                    for (j in 1 until p2.size) {
                        val m = (gx(j - 1) + gx(j)) / 2
                        path.cubicTo(m, top + gh - gh * (p2[j - 1] / hi2).coerceIn(0f, 1f), m, top + gh - gh * (p2[j] / hi2).coerceIn(0f, 1f), gx(j), top + gh - gh * (p2[j] / hi2).coerceIn(0f, 1f))
                    }
                    stroke(kk.withAlpha(if (v.b("graph_swap") && other == i + 1) a * .9f else a), 2 * d)
                    c.drawPath(path, line)
                }
            }
            else -> {
                path.rewind()
                path.moveTo(gx(0), gy(pts[0]))
                for (j in 1 until n) {
                    if (v.b("graph_smooth")) {
                        val m = (gx(j - 1) + gx(j)) / 2
                        path.cubicTo(m, gy(pts[j - 1]), m, gy(pts[j]), gx(j), gy(pts[j]))
                    } else path.lineTo(gx(j), gy(pts[j]))
                }
                if (fillUnder) {
                    val fillPath = Path(path)
                    fillPath.lineTo(x + w, top + gh)
                    fillPath.lineTo(x, top + gh)
                    fillPath.close()
                    val how = v.s("graph_fill_style")
                    if (how == "fade") gradient(LinearGradient(0f, top, 0f, top + gh, k.withAlpha(.5f * a), k.withAlpha(0f), Shader.TileMode.CLAMP))
                    else flat(k.withAlpha(.3f * a))
                    c.drawPath(fillPath, fill)
                }
                stroke(k.withAlpha(a), 2 * d)
                c.drawPath(path, line)
                if (v.b("graph_dots")) {
                    val kind = v.s("graph_dots_style")
                    for (j in pts.indices) {
                        val cx = gx(j)
                        val cy = gy(pts[j])
                        when (kind) {
                            "ring" -> { stroke(k.withAlpha(a), 1.6f * d); c.drawCircle(cx, cy, 3.2f * d, line) }
                            "square" -> { flat(k.withAlpha(a)); c.drawRect(cx - 2.8f * d, cy - 2.8f * d, cx + 2.8f * d, cy + 2.8f * d, fill) }
                            else -> { flat(k.withAlpha(a)); c.drawCircle(cx, cy, 3.2f * d, fill) }
                        }
                    }
                }
            }
        }
        if (v.b("graph_peak") && style != "ring" && style != "gauge") {
            val at = pts.indices.maxByOrNull { pts[it] } ?: 0
            if (v.s("graph_peak_style") == "dot") { flat(WHITE); c.drawCircle(gx(at), gy(pts[at]), 3 * d, fill) }
            else if (v.s("graph_peak_style") == "line") { stroke(ink.withAlpha(.4f * a), 1 * d); c.drawLine(x, gy(pts[at]), x + w, gy(pts[at]), line) }
        }
        if (v.b("graph_average") && style != "ring" && style != "gauge") {
            val avg = pts.average().toFloat()
            stroke(ink.withAlpha(.5f * a), 1 * d)
            c.drawLine(x, gy(avg), x + w, gy(avg), line)
        }
        if (v.b("graph_unit")) {
            type(10 * d)
            val u = when (source) { "power" -> "W"; "amps" -> "A"; "volts" -> "V"; "temp" -> "°C"; "level" -> "%"; else -> "" }
            words(c, u, x + w - 24 * d, top + gh - 4 * d, 24 * d, 10 * d, ink, a * .7f)
        }
    }

    private fun actionName(id: String): String = when (id) {
        "page1" -> "Page 1"; "page2" -> "Page 2"; "page3" -> "Page 3"; "page4" -> "Page 4"
        "next" -> "Next"; "hide" -> "Hide"; "close" -> "Close"; "full" -> "Animation"
        "app" -> "HyperEffects"; "refresh" -> "Again"; "sound" -> "Sound"; "preview" -> "Preview"; else -> ""
    }

    private fun panelInk(): Int = when (v.s("int_text_colour")) {
        "white" -> WHITE
        "black" -> BLACK
        "own" -> hsv(v.f("int_text_hue"), .7f, 1f)
        else -> if (Island.panelDark(v)) WHITE else BLACK
    }

    private fun headerInk(): Int = when (v.s("expand_header_colour")) {
        "theme" -> pal.v1
        "theme2" -> pal.v2
        "own" -> hsv(v.f("int_accent_hue"), .8f, 1f)
        "level" -> hsv(levelHue(), .8f, 1f)
        "rainbow" -> hsv((t * 60) % 360, .75f, 1f)
        "white" -> WHITE
        "black" -> BLACK
        else -> pal.onSurface
    }

    private fun accentInk(): Int = if (v.b("expand_mirror")) colour("fill") else when (v.s("int_accent")) {
        "theme" -> pal.v1
        "theme2" -> pal.v2
        "own" -> hsv(v.f("int_accent_hue"), .8f, 1f)
        "level" -> hsv(levelHue(), .8f, 1f)
        "rainbow" -> hsv((t * 60) % 360, .75f, 1f)
        "white" -> WHITE
        "black" -> BLACK
        else -> pal.onSurface
    }

    private fun graphInk(i: Int): Int = when (v.s("graph_colour_$i")) {
        "theme" -> pal.v1
        "theme2" -> pal.v2
        "own" -> hsv(Island.graphHue(v, i), .8f, 1f)
        "level" -> hsv(levelHue(), .8f, 1f)
        "rainbow" -> hsv((t * 60 + i * 70) % 360, .75f, 1f)
        "white" -> WHITE
        "black" -> BLACK
        else -> pal.onSurface
    }

    private fun gridInk(): Int = when (v.s("graph_grid_colour")) {
        "theme" -> pal.v1
        "theme2" -> pal.v2
        "own" -> hsv(v.f("graph_hue_1"), .7f, 1f)
        "level" -> hsv(levelHue(), .8f, 1f)
        "rainbow" -> hsv((t * 60) % 360, .75f, 1f)
        "white" -> WHITE
        "black" -> BLACK
        else -> pal.onSurface
    }

    private fun axisInk(): Int = when (v.s("graph_axis_colour")) {
        "theme" -> pal.v1
        "theme2" -> pal.v2
        "own" -> hsv(v.f("graph_hue_1"), .7f, 1f)
        "level" -> hsv(levelHue(), .8f, 1f)
        "rainbow" -> hsv((t * 60) % 360, .75f, 1f)
        "white" -> WHITE
        "black" -> BLACK
        else -> pal.onSurface
    }

    private fun panelBorder(): Int = if (v.b("expand_mirror")) colour("line") else when (v.s("expand_border_colour")) {
        "theme" -> pal.v1
        "theme2" -> pal.v2
        "own" -> hsv(v.f("int_accent_hue"), .8f, 1f)
        "level" -> hsv(levelHue(), .8f, 1f)
        "rainbow" -> hsv((t * 60) % 360, .75f, 1f)
        "white" -> WHITE
        "black" -> BLACK
        else -> pal.onSurface
    }

    private fun graph(c: Canvas, x: Float, y: Float, w: Float, h: Float, k: Int, ink: Int, a: Float) {
        val all = if (data.powerLog.size > 1) data.powerLog else listOf(data.watts, data.watts)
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
