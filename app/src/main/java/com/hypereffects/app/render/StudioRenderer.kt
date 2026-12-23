package com.hypereffects.app.render

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Plays an animation made in the editor. Like the presets, every frame is worked out from the time alone. */
class StudioRenderer(project: Project) : Renderer() {
    private var cooked = project.layers.map { Cooked(it) }
    var project = project
        set(p) {
            if (field === p) return
            // Layers that didn't change keep their outlines.
            cooked = p.layers.map { l -> cooked.firstOrNull { it.layer === l } ?: Cooked(l) }
            field = p
        }

    /** A layer with its settings read out once, because drawing asks for them thousands of times. */
    private class Cooked(val layer: Layer) {
        private val v = layer.v
        val shape = v.s("shape")
        val base = Outlines.make(shape, v.f("sides").roundToInt(), v.f("depth"), v.f("round"))
        val wide = v.f("wide"); val tall = v.f("tall"); val twist = v.f("twist") * RAD; val skew = v.f("skew")
        val wobble = v.f("wobble"); val wobbleN = v.f("wobble_n").roundToInt(); val wobbleV = v.f("wobble_v"); val rough = v.f("rough")
        val arc = v.f("arc"); val arcAt = v.f("arc_at"); val arcLevel = v.b("arc_level"); val arcRun = v.f("arc_run"); val mirror = v.s("mirror")
        val words = v.s("words"); val font = v.s("font"); val bold = v.b("bold"); val italic = v.b("italic")
        val style = v.s("style"); val width = v.f("width"); val cap = v.s("cap"); val join = v.s("join"); val dash = v.f("dash").roundToInt(); val gap = v.f("gap")
        val dots = v.f("dots").roundToInt(); val dotSize = v.f("dot_size"); val alpha = v.f("alpha"); val blend = v.s("blend"); val neon = v.b("neon"); val glow = v.f("glow"); val glowSize = v.f("glow_size")
        val shade = v.f("shade"); val shine = v.f("shine"); val shadow = v.f("shadow"); val shadowX = v.f("shadow_x"); val shadowY = v.f("shadow_y")
        val echo = v.f("echo").roundToInt(); val echoGap = v.f("echo_gap"); val echoRun = v.b("echo_run")
        val colour = v.s("colour"); val hue = v.f("hue"); val sat = v.f("sat"); val bri = v.f("bri"); val grad = v.s("grad"); val colour2 = v.s("colour2"); val hue2 = v.f("hue2"); val sat2 = v.f("sat2"); val bri2 = v.f("bri2")
        val gradTurn = v.f("grad_turn"); val gradSpin = v.f("grad_spin"); val gradMid = v.f("grad_mid"); val cycle = v.f("cycle"); val hueStep = v.f("hue_step"); val flicker = v.f("flicker"); val flickerV = v.f("flicker_v")
        val heat = v.f("heat"); val dark = v.f("dark")
        val x = v.f("x"); val y = v.f("y"); val size = v.f("size"); val turn = v.f("turn"); val lean = v.f("lean"); val leanDir = v.f("lean_dir"); val anchor = v.s("anchor")
        val pattern = v.s("pattern"); val count = v.f("count").roundToInt(); val spread = v.f("spread"); val patTurn = v.f("pat_turn"); val patSpin = v.f("pat_spin"); val face = v.b("face")
        val stepSize = v.f("step_size"); val stepFade = v.f("step_fade"); val stepTime = v.f("step_time"); val stepTurn = v.f("step_turn")
        val rndPlace = v.f("rnd_place"); val rndSize = v.f("rnd_size"); val rndTurn = v.f("rnd_turn"); val rndTime = v.f("rnd_time"); val seed = v.f("seed").roundToInt() * 97
        val path = v.s("path"); val pathSize = v.f("path_size"); val pathV = v.f("path_v"); val pathFlat = v.f("path_flat"); val spin = v.f("spin"); val swing = v.f("swing"); val swingV = v.f("swing_v")
        val pulse = v.f("pulse"); val pulseV = v.f("pulse_v"); val pulseAs = v.s("pulse_as"); val blink = v.f("blink"); val blinkV = v.f("blink_v"); val flip = v.f("flip"); val flipAxis = v.s("flip_axis")
        val shake = v.f("shake"); val jelly = v.f("jelly"); val jellyV = v.f("jelly_v"); val phase = v.f("phase"); val fps = v.f("fps").roundToInt(); val thereBack = v.b("there_back"); val fadeEnds = v.f("fade_ends")
        val blur = v.f("blur"); val speed = v.f("speed"); val enter = v.s("enter"); val enterS = v.f("enter_s"); val enterAt = v.f("enter_at"); val ease = v.s("ease"); val copyS = v.f("copy_s"); val leaveAt = v.f("leave_at"); val again = v.f("again")
        val lvMin = v.f("lv_min"); val lvMax = v.f("lv_max"); val lvSize = v.f("lv_size"); val lvSpeed = v.f("lv_speed"); val lvAlpha = v.f("lv_alpha"); val lvTurn = v.f("lv_turn"); val lvCount = v.f("lv_count"); val lvFill = v.b("lv_fill")

        val flows = path in FLOWS
        val moves = path != "none" || spin != 0f || patSpin != 0f || swing > 0 || pulse > 0 || flip != 0f || shake > 0
        val still = wobble == 0f && rough == 0f
        val face0: Typeface = Typeface.create(when (font) { "serif" -> "serif"; "mono" -> "monospace"; "cursive" -> "cursive"; "condensed" -> "sans-serif-condensed"; "light" -> "sans-serif-light"; else -> "sans-serif" }, (if (bold) 1 else 0) + (if (italic) 2 else 0))
    }

    private val ink = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shape = Path()
    private val solid = Path()
    private val ex = FloatArray(1200)
    private val ey = FloatArray(1200)
    private val along = FloatArray(1201)
    private var en = 0

    // Where the last [place] put a copy.
    private var ox = 0f
    private var oy = 0f
    private var rot = 0f
    private var sx = 1f
    private var sy = 1f
    private var al = 1f
    private var draw = 1f

    /** Every part shrinks together around the middle; only the background colour still fills the screen. */
    override fun render(c: Canvas, f: Frame) {
        val size = f.scale
        f.scale = 1f
        wash(c, f)
        c.save()
        c.scale(size, size, f.cx, f.cy)
        draw(c, f)
        c.restore()
        f.scale = size
    }

    override fun draw(c: Canvas, f: Frame) {
        val s = project.scene
        val t = f.t * s.f("speed")
        val zoom = s.f("zoom") * (1 + s.f("breathe") * .12f * sin(t * s.f("breathe_v") * TAU)) * (1 + s.f("fly") * 1.6f * (1 - easeOut((f.t / 1.1f).coerceIn(0f, 1f))))
        back(c, f, t)
        c.save()
        val sway = s.f("sway") * f.r * .16f
        val kick = s.f("shake") * f.r * .14f * exp(-f.t * 3.4f)
        c.translate(f.cx + sway * noise(t * .5f, 3) + kick * noise(f.t * 24, 5), f.cy + sway * noise(t * .43f, 4) + kick * noise(f.t * 22, 6))
        c.rotate(s.f("turn") + s.f("spin") * t * 60 + s.f("tip") * sin(t * .9f))
        c.scale(zoom, zoom)
        // Cutting out needs its own sheet, or it would cut through to the screen behind.
        val sheet = cooked.any { !it.layer.hidden && it.blend == "erase" }
        if (sheet) c.saveLayer(-f.w * 2, -f.h * 2, f.w * 2, f.h * 2, null)
        base()?.let { r ->
            val now = f.t
            c.save()
            c.translate(-f.cx, -f.cy)
            f.t = t
            r.render(c, f)
            f.t = now
            c.restore()
        }
        for (l in cooked) if (!l.layer.hidden) layer(c, f, l, t)
        if (sheet) c.restore()
        c.restore()
        if (s.b("plate")) core(c, f, f.r * s.f("plate_size") * f.pop)
        if (s.b("gauge")) gauge(c, f, f.r * s.f("gauge_size") * f.pop.coerceAtLeast(.01f), f.r * s.f("gauge_w"))
        front(c, f)
    }

    private var baseId = "none"
    private var baseDraw: Renderer? = null

    /** The built-in animation this one is drawn on top of, if any. */
    private fun base(): Renderer? {
        val id = project.scene.s("base")
        if (id != baseId) {
            baseId = id
            baseDraw = Presets.builtIn.firstOrNull { it.id == id }?.create?.invoke()
        }
        return baseDraw
    }

    private fun wash(c: Canvas, f: Frame) {
        val s = project.scene
        val p = f.palette
        val a = s.f("back_a") * f.intro
        when (s.s("back")) {
            "theme" -> c.drawRect(0f, 0f, f.w, f.h, vertical(0f, f.h, p.deep.withAlpha(a), mixColor(p.deep, BLACK, .5f).withAlpha(a)))
            "blend" -> c.drawRect(0f, 0f, f.w, f.h, vertical(0f, f.h, mixColor(p.v1, BLACK, .55f).withAlpha(a), mixColor(p.v2, BLACK, .6f).withAlpha(a)))
            "black" -> { fill.color = BLACK.withAlpha(a); c.drawRect(0f, 0f, f.w, f.h, fill) }
            "own" -> { val k = hsv(s.f("back_hue"), .75f, .55f); c.drawRect(0f, 0f, f.w, f.h, vertical(0f, f.h, k.withAlpha(a), mixColor(k, BLACK, .6f).withAlpha(a))) }
        }
        fill.shader = null
    }

    private fun back(c: Canvas, f: Frame, t: Float) {
        val s = project.scene
        val p = f.palette
        val rays = s.f("rays") * f.intro
        if (rays > 0) for (i in 0 until 14) {
            val b = i * TAU / 14 + t * .12f
            val far = hypot(f.w, f.h)
            path.rewind()
            path.moveTo(f.cx, f.cy); path.lineTo(f.cx + cos(b) * far, f.cy + sin(b) * far); path.lineTo(f.cx + cos(b + .16f) * far, f.cy + sin(b + .16f) * far); path.close()
            fill.color = WHITE
            fill.shader = RadialGradient(f.cx, f.cy, f.r * 4, intArrayOf(p.v1.withAlpha(rays * .4f), p.v1.withAlpha(0f)), null, Shader.TileMode.CLAMP)
            c.drawPath(path, fill)
            fill.shader = null
        }
        val aura = s.f("aura") * f.intro
        glow(c, f.cx, f.cy, f.r * 3.2f * s.f("aura_size"), p.v1, aura * .8f)
        val stars = s.f("stars") * f.intro
        if (stars > 0) for (i in 0 until count(70, f)) {
            val z = .3f + .7f * rnd(i, 71)
            val y = fract(rnd(i, 72) - t * s.f("stars_v") * .05f * z)
            dot(c, rnd(i, 73) * f.w, y * f.h, f.r * .012f * z, WHITE, stars * (.35f + .65f * abs(sin(t * (1 + z) + i))) * sin(y * TAU / 2))
        }
        val floor = s.f("floor") * f.intro
        if (floor > 0) { c.save(); c.translate(f.cx, f.cy + f.r * 1.75f); c.scale(1f, .16f); glow(c, 0f, 0f, f.r * 1.8f, p.v1, floor); glow(c, 0f, 0f, f.r * .9f, WHITE, floor * .4f); c.restore() }
    }

    private fun front(c: Canvas, f: Frame) {
        val s = project.scene
        val p = f.palette
        val edge = s.f("edge") * f.intro * (.8f + .2f * sin(f.t * 2.4f))
        if (edge > 0) {
            val d = f.r * .55f
            fun side(x0: Float, y0: Float, x1: Float, y1: Float, l: Float, t: Float, r: Float, b: Float, k: Int) {
                fill.color = WHITE
                fill.shader = LinearGradient(x0, y0, x1, y1, k.withAlpha(edge * .8f), k.withAlpha(0f), Shader.TileMode.CLAMP)
                c.drawRect(l, t, r, b, fill)
            }
            side(0f, 0f, d, 0f, 0f, 0f, d, f.h, p.v1); side(f.w, 0f, f.w - d, 0f, f.w - d, 0f, f.w, f.h, p.v2)
            side(0f, 0f, 0f, d, 0f, 0f, f.w, d, p.v1); side(0f, f.h, 0f, f.h - d, 0f, f.h - d, f.w, f.h, p.v2)
            fill.shader = null
        }
        val v = s.f("vignette")
        if (v > 0) {
            fill.color = WHITE
            fill.shader = RadialGradient(f.w / 2, f.h / 2, hypot(f.w, f.h) * .56f, intArrayOf(0, 0, BLACK.withAlpha(v)), floatArrayOf(0f, .55f, 1f), Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, f.w, f.h, fill)
            fill.shader = null
        }
        val lines = s.f("lines")
        if (lines > 0) { var y = fract(f.t * .6f) * f.h / 90; while (y < f.h) { c.drawLine(0f, y, f.w, y, stroke(BLACK, lines * .5f, f.h / 400)); y += f.h / 90 } }
    }

    private fun layer(c: Canvas, f: Frame, l: Cooked, sceneT: Float) {
        val pct = f.level * 100
        if (pct < l.lvMin || pct > l.lvMax) return
        var t = sceneT
        if (l.again > 0) t %= l.again
        if (t < l.enterAt || l.leaveAt > 0 && t > l.leaveAt + .5f) return
        val leave = if (l.leaveAt > 0) 1 - smooth(l.leaveAt, l.leaveAt + .5f, t) else 1f
        val move = max(0f, l.speed * (1 + l.lvSpeed * (f.level * 2 - 1)))
        // Movement runs on scene time so a repeating entrance doesn't make it jump.
        var mt = sceneT * move + l.phase * 10
        if (l.fps > 0) mt = floor(mt * l.fps) / l.fps
        val size = f.r * l.size * (1 + l.lvSize * (f.level * 2 - 1)).coerceAtLeast(.05f)
        val many = l.pattern != "single" || l.flows
        val n = if (!many) 1 else (l.count * (1 - l.lvCount * (1 - f.level))).roundToInt().coerceIn(1, 80)
        val ax = when (l.anchor) { "left" -> -f.cx; "right" -> f.w - f.cx; else -> 0f }
        val ay = when (l.anchor) { "top" -> -f.cy; "bottom" -> f.h - f.cy; else -> 0f }
        val mirrors = when (l.mirror) { "side", "up" -> 2; "both" -> 4; "six" -> 6; "eight" -> 8; else -> 1 }
        val ghosts = if (l.moves && l.blur > 0 && f.shutter > 0) min((5 * f.density.coerceAtMost(1f)).roundToInt(), 120 / (n * mirrors)) else 0
        val flick = 1 - l.flicker * (.5f + .5f * noise(sceneT * l.flickerV * 3, l.seed)) * .95f
        if (l.shape != "text") outline(l, size, mt, f.level, 1f)

        c.save()
        c.translate(ax + l.x * f.w / 2, ay + l.y * f.h / 2)
        for (m in 0 until mirrors) {
            c.save()
            when (l.mirror) {
                "side" -> if (m == 1) c.scale(-1f, 1f)
                "up" -> if (m == 1) c.scale(1f, -1f)
                "both" -> c.scale(if (m and 1 == 1) -1f else 1f, if (m and 2 == 2) -1f else 1f)
                "six", "eight" -> c.rotate(360f * m / mirrors)
            }
            if (l.lean > 0) { c.rotate(l.leanDir); c.scale(1f, cos(l.lean * RAD)) ; c.rotate(-l.leanDir) }
            if (l.lvTurn != 0f) c.rotate(l.lvTurn * 360 * f.level)
            for (i in 0 until n) {
                val late = if (n > 1) l.copyS * i / n else 0f
                val e = ((t - l.enterAt - late) / l.enterS).coerceIn(0f, 1f)
                if (e <= 0f && l.enter != "none") continue
                val ct = mt - i * l.stepTime - rnd(i, l.seed + 1) * l.rndTime * 4
                val main = color(l, f, i, n, sceneT, false)
                val other = if (l.grad == "none") main else color(l, f, i, n, sceneT, true)
                val base = l.alpha * leave * flick * (1 - l.lvAlpha * (1 - f.level)) * (1 - l.stepFade * i / n)
                for (g in ghosts downTo 0) {
                    place(l, f, i, n, ct - g * f.shutter * l.blur * .55f, size, if (l.enter == "none") 1f else ease(l.ease, e))
                    val a = base * al * if (g == 0) 1f else .30f * (1 - g / (ghosts + 1f))
                    if (a < .006f || abs(sx) < .004f || abs(sy) < .004f) continue
                    c.save()
                    c.translate(ox, oy)
                    c.rotate(rot)
                    c.scale(sx, sy)
                    if (l.shape == "text") text(c, l, f, size, main, other, a, sceneT)
                    else {
                        if (draw < 1f || !l.still && i == 0 && g == 0 && m > 0) outline(l, size, mt, f.level, draw)
                        paint(c, l, f, size, main, other, a, sceneT, g > 0, n * mirrors > 12 && size * abs(sx) < f.r * .3f)
                    }
                    c.restore()
                }
            }
            c.restore()
        }
        c.restore()
    }

    /** Wobbles, twists and trims the outline, then turns it into a path of [size] pixels. */
    private fun outline(l: Cooked, size: Float, t: Float, level: Float, drawn: Float) {
        val b = l.base
        en = min(b.n, ex.size)
        for (i in 0 until en) {
            var x = b.x[i]
            var y = b.y[i]
            val r = sqrt(x * x + y * y)
            val a = i / en.toFloat() * TAU
            var k = 1f
            if (l.wobble > 0) k += l.wobble * .28f * (sin(a * l.wobbleN + t * l.wobbleV * 4) * .6f + sin(a * (l.wobbleN + 1) - t * l.wobbleV * 2.7f) * .4f)
            if (l.rough > 0) k += l.rough * .5f * (rnd(i, (t * 18).toInt() + l.seed) - .5f)
            if (b.closed) { x *= k; y *= k } else y += (k - 1) * 1.2f
            if (l.twist != 0f) { val w = l.twist * r; val c0 = cos(w); val s0 = sin(w); val q = x * c0 - y * s0; y = x * s0 + y * c0; x = q }
            ex[i] = (x + y * l.skew) * l.wide * size
            ey[i] = y * l.tall * size
        }
        along[0] = 0f
        val segs = if (b.closed) en else en - 1
        for (i in 0 until segs) { val j = (i + 1) % en; along[i + 1] = along[i] + hypot(ex[j] - ex[i], ey[j] - ey[i]) }
        val full = l.arc * (if (l.arcLevel) level.coerceAtLeast(.01f) else 1f) * drawn
        val from = l.arcAt + if (l.arcRun != 0f) t * l.arcRun * .5f else 0f
        shape.rewind()
        solid.rewind()
        val whole = full > .995f
        if (whole) { for (i in 0 until en) if (i == 0) solid.moveTo(ex[0], ey[0]) else solid.lineTo(ex[i], ey[i]); if (b.closed) solid.close() }
        else if (l.style == "fill" || l.style == "both" || l.lvFill) { if (b.closed) solid.moveTo(0f, 0f); span(b.closed, segs, from, full, !b.closed, solid); if (b.closed) solid.close() }
        if (l.dash > 0) for (d in 0 until l.dash) {
            val len = (1 - l.gap) / l.dash
            span(b.closed, segs, from + full * d / l.dash + if (whole && l.arcRun == 0f) 0f else 0f, full * len, true, shape)
        } else if (whole && l.arcRun == 0f) { for (i in 0 until en) if (i == 0) shape.moveTo(ex[0], ey[0]) else shape.lineTo(ex[i], ey[i]); if (b.closed) shape.close() }
        else span(b.closed, segs, from, full, true, shape)
    }

    /** Adds the part of the outline from [from] for [len], both as shares of its whole length. */
    private fun span(closed: Boolean, segs: Int, from: Float, len: Float, fresh: Boolean, to: Path) {
        val total = along[segs]
        if (total <= 0f || len <= 0f) return
        var start = (if (closed) fract(from) else fract(from) * (1 - len).coerceAtLeast(0f).let { if (it == 0f) 0f else 1f }) * total
        var left = min(len, 1f) * total
        var first = fresh
        while (left > .01f) {
            var i = 0
            var hi = segs
            while (hi - i > 1) { val m = (i + hi) / 2; if (along[m] <= start) i = m else hi = m }
            point(i, start)
            if (first) to.moveTo(px, py) else to.lineTo(px, py)
            first = false
            val end = min(start + left, total)
            while (i < segs && along[i + 1] < end) { val j = (i + 1) % en; to.lineTo(ex[j], ey[j]); i++ }
            if (i < segs) { point(i, end); to.lineTo(px, py) }
            left -= end - start
            start = 0f
            if (!closed) first = true
        }
    }

    private fun point(i: Int, d: Float) {
        val j = (i + 1) % en
        val k = ((d - along[i]) / (along[i + 1] - along[i]).coerceAtLeast(1e-4f)).coerceIn(0f, 1f)
        at(lerp(ex[i], ex[j], k), lerp(ey[i], ey[j], k))
    }

    /** Position, turn, stretch and opacity of copy [i] at time [t]; [e] is how far it has arrived. */
    private fun place(l: Cooked, f: Frame, i: Int, n: Int, t: Float, size: Float, e: Float) {
        val u = i / n.toFloat()
        val r = f.r * l.spread
        var x = 0f
        var y = 0f
        var face = 0f
        val turn = (l.patTurn + l.patSpin * t * 60) * RAD
        val a = u * TAU - TAU / 4 + turn
        var circular = true
        when (l.pattern) {
            "ring" -> { x = cos(a) * r; y = sin(a) * r; face = a }
            "double" -> { val k = if (i % 2 == 0) 1f else .62f; val b = if (i % 2 == 0) a else a - turn * 2; x = cos(b) * r * k; y = sin(b) * r * k; face = b }
            "arc" -> { val b = -TAU / 2 + (if (n > 1) i / (n - 1f) else .5f) * TAU / 2 + turn; x = cos(b) * r; y = sin(b) * r; face = b }
            "spiral" -> { val k = (i + 1f) / n; val b = a * 1f + k * TAU * 1.5f; x = cos(b) * r * k; y = sin(b) * r * k; face = b }
            "sunflower" -> { val k = sqrt((i + .5f) / n); val b = i * 2.39996f + turn; x = cos(b) * r * k; y = sin(b) * r * k; face = b }
            "scatter" -> { val b = rnd(i, l.seed + 11) * TAU + turn; val k = sqrt(rnd(i, l.seed + 12)); x = cos(b) * r * k; y = sin(b) * r * k; face = b }
            "heart" -> { val q = u * TAU; val s3 = sin(q); x = .95f * s3 * s3 * s3 * r; y = -(.8125f * cos(q) - .3125f * cos(2 * q) - .125f * cos(3 * q) - .0625f * cos(4 * q)) * r; circular = false }
            "square" -> { val q = u * 4; val k = (q % 1) * 2 - 1; when (q.toInt()) { 0 -> { x = k; y = -1f }; 1 -> { x = 1f; y = k }; 2 -> { x = -k; y = 1f }; else -> { x = -1f; y = -k } }; x *= r; y *= r; circular = false }
            "row" -> { x = (i - (n - 1) / 2f) * r * .5f; circular = false }
            "column" -> { y = (i - (n - 1) / 2f) * r * .5f; circular = false }
            "wave" -> { x = (i - (n - 1) / 2f) * r * .4f; y = sin(u * TAU * 1.5f + t * 2) * r * .3f; circular = false }
            "vee" -> { val k = i - (n - 1) / 2f; x = k * r * .4f; y = abs(k) * r * .35f; circular = false }
            "cross" -> { val k = (i / 4 + 1) * r * .5f; val q = (i % 4) * TAU / 4; x = cos(q) * k; y = sin(q) * k; circular = false }
            "grid" -> { val w = kotlin.math.ceil(sqrt(n.toFloat())).toInt(); x = (i % w - (w - 1) / 2f) * r * .5f; y = (i / w - ((n - 1) / w) / 2f) * r * .5f; circular = false }
            else -> circular = false
        }
        if (!circular) {
            if (turn != 0f) { val q = x * cos(turn) - y * sin(turn); y = x * sin(turn) + y * cos(turn); x = q }
            face = if (x == 0f && y == 0f) -TAU / 4 else kotlin.math.atan2(y, x)
        }
        x += (rnd(i, l.seed + 2) - .5f) * 2 * l.rndPlace * f.r * 1.5f
        y += (rnd(i, l.seed + 3) - .5f) * 2 * l.rndPlace * f.r * 1.5f
        rot = l.turn + i * l.stepTurn + (rnd(i, l.seed + 4) - .5f) * 360 * l.rndTurn + l.spin * t * 90 + l.swing * sin(t * l.swingV * TAU)
        if (l.face && l.pattern != "single" && l.pattern != "nested") rot += face / RAD + 90
        var k = l.stepSize.pow(i) * (1 - l.rndSize * .85f * rnd(i, l.seed + 5))
        if (l.pattern == "nested") k *= 1 + i * l.spread * .3f
        al = 1f

        val d = l.pathSize * f.r
        val q = t * l.pathV * TAU * .5f
        var p = t * l.pathV * .35f + if (l.flows) fract(i * .618034f) else 0f
        p = if (l.thereBack) 1 - abs(fract(p / 2) * 2 - 1) else fract(p)
        val w = q + i * .7f
        when (l.path) {
            "circle" -> { x += cos(q) * d; y += sin(q) * d * l.pathFlat }
            "eight" -> { x += sin(q) * d; y += sin(q * 2) * d * .5f * l.pathFlat }
            "sway" -> x += sin(w) * d
            "bounce" -> y -= abs(sin(w)) * d * l.pathFlat
            "float" -> { x += noise(w * .4f, i * 3 + 1) * d; y += noise(w * .4f, i * 3 + 2) * d * l.pathFlat }
            "wander" -> { x += (noise(w * .3f, i * 5 + 1) + .5f * noise(w * .9f, i * 5 + 2)) * d * 1.3f; y += (noise(w * .3f, i * 5 + 3) + .5f * noise(w * .9f, i * 5 + 4)) * d * 1.3f * l.pathFlat }
            "pendulum" -> { val b = sin(w) * .9f; x += sin(b) * d; y += (cos(b) - 1) * d * l.pathFlat; rot -= b / RAD * .6f }
            "zigzag" -> { x += (abs(fract(w / TAU) * 4 - 2) - 1) * d; y += (abs(fract(w / TAU * 3) * 4 - 2) - 1) * d * .25f * l.pathFlat }
            "hop" -> { val h = fract(w / TAU); val j = if (h < .5f) sin(h * TAU) else 0f; y -= j * d * l.pathFlat; x += 0f }
            "orbit" -> { val z = sin(w); x += cos(w) * d; y += z * d * .35f * l.pathFlat; k *= 1 + .35f * z; al *= .6f + .4f * (z * .5f + .5f) }
            "rise", "fall" -> { val up = if (l.path == "rise") 1 else -1; y += up * (.5f - p) * 2 * d * 2.2f * l.pathFlat; al *= ends(l, p) }
            "left", "right" -> { val to = if (l.path == "right") 1 else -1; x += to * (p - .5f) * 2 * d * 2.2f; al *= ends(l, p) }
            "burst" -> { val b = if (l.pattern == "single") rnd(i, l.seed + 6) * TAU else face; val o = easeOut(p) * d * 2; x += cos(b) * o; y += sin(b) * o * l.pathFlat; al *= ends(l, p); if (l.face) rot = b / RAD + 90 + l.turn }
            "gather" -> { val b = if (l.pattern == "single") rnd(i, l.seed + 6) * TAU else face; val o = (1 - p * p) * d * 2; x += cos(b) * o; y += sin(b) * o * l.pathFlat; al *= ends(l, p); k *= 1 - .6f * p; if (l.face) rot = b / RAD + 90 + l.turn }
            "swirl" -> { val b = i * 2.4f + p * TAU * 1.2f; val o = p * d * 2; x += cos(b) * o; y += sin(b) * o * l.pathFlat; al *= ends(l, p); if (l.face) rot = b / RAD + 90 + l.turn }
        }
        if (l.shake > 0) { x += noise(t * 26, i + 31) * l.shake * f.r * .12f; y += noise(t * 26, i + 32) * l.shake * f.r * .12f }
        if (l.pulse > 0) {
            val h = fract(t * l.pulseV + i * .0f)
            k *= 1 + l.pulse * .5f * when (l.pulseAs) {
                "heart" -> exp(-(h * 14 - 1.4f).pow(2)) + .6f * exp(-(h * 14 - 4.4f).pow(2))
                "bounce" -> abs(sin(h * TAU / 2)) * 2 - 1
                "snap" -> exp(-h * 6)
                "tick" -> if (h < .5f) 0f else 1f
                "random" -> noise(t * l.pulseV * 3, l.seed)
                else -> sin(h * TAU)
            }
        }
        if (l.blink > 0) al *= 1 - l.blink * (.5f + .5f * sin(t * l.blinkV * TAU + i * 1.3f))
        sx = k
        sy = k
        if (l.jelly > 0) { val j = l.jelly * .3f * sin(t * l.jellyV * TAU + i * .5f); sx *= 1 + j; sy *= 1 - j }
        if (l.flip != 0f) { val z = cos(t * l.flip * TAU * .5f); if (l.flipAxis == "door") sx *= z else sy *= z }
        draw = 1f
        val gone = 1 - e
        when (l.enter) {
            "fade" -> al *= e.coerceIn(0f, 1f)
            "grow" -> { sx *= e; sy *= e }
            "shrink" -> { sx *= 1 + gone * 2.5f; sy *= 1 + gone * 2.5f; al *= e.coerceIn(0f, 1f) }
            "spin" -> { sx *= e; sy *= e; rot -= gone * 360 }
            "drop" -> { y -= gone * f.h * .6f; al *= (e * 3).coerceIn(0f, 1f) }
            "rise" -> { y += gone * f.h * .6f; al *= (e * 3).coerceIn(0f, 1f) }
            "left" -> { x -= gone * f.w; al *= (e * 3).coerceIn(0f, 1f) }
            "right" -> { x += gone * f.w; al *= (e * 3).coerceIn(0f, 1f) }
            "draw" -> { draw = e.coerceIn(0f, 1f); if (l.shape == "text") al *= draw }
            "flip" -> sx *= cos(gone * TAU / 4 * 3)
        }
        ox = x
        oy = y
    }

    private fun ends(l: Cooked, p: Float) = if (l.fadeEnds <= 0f) 1f else (min(p, 1 - p) / (l.fadeEnds * .5f)).coerceIn(0f, 1f)

    private fun ease(kind: String, x: Float): Float = when (kind) {
        "smooth" -> smooth(0f, 1f, x)
        "even" -> x
        "sharp" -> 1 - (1 - x).pow(5)
        "over" -> { val c = 2.2f; 1 + (c + 1) * (x - 1).pow(3) + c * (x - 1).pow(2) }
        "bounce" -> { val y = 1 - x; val b = if (x < .55f) (x / .55f).pow(2) else 1 - .26f * sin((x - .55f) / .45f * TAU / 2) * (1 - (x - .55f)) - 0f * y; if (x >= 1f) 1f else b }
        else -> if (x >= 1f) 1f else 1 - exp(-6.5f * x) * cos(9.5f * x) * (1 - x)
    }

    private fun color(l: Cooked, f: Frame, i: Int, n: Int, t: Float, second: Boolean): Int {
        val u = if (n > 1) i / (n - 1f) else 0f
        if (l.grad == "copies" && !second) return mixColor(tint(l, f, i, u, t, false), tint(l, f, i, u, t, true), u)
        return tint(l, f, i, u, t, second)
    }

    private fun tint(l: Cooked, f: Frame, i: Int, u: Float, t: Float, second: Boolean): Int {
        val p = f.palette
        val shift = l.cycle * t * 60 + i * l.hueStep
        val hue = if (second) l.hue2 else l.hue
        var k = when (if (second) l.colour2 else l.colour) {
            "c1" -> p.v1
            "c2" -> p.v2
            "c3" -> p.v3
            "own" -> return finish(l, hsv(hue + shift, if (second) l.sat2 else l.sat, if (second) l.bri2 else l.bri))
            "rainbow" -> return finish(l, hsv(u * 330 + t * 40 + shift + if (second) 90 else 0, .75f, 1f))
            "level" -> hsv(f.level * 135, .8f, 1f)
            "fire" -> if (second) 0xFFFFD35A.toInt() else 0xFFFF5A1F.toInt()
            "ice" -> if (second) 0xFFE8FBFF.toInt() else 0xFF6FD3FF.toInt()
            "gold" -> if (second) 0xFFFFF0B8.toInt() else 0xFFE8B23A.toInt()
            "black" -> BLACK
            else -> WHITE
        }
        if (shift != 0f) k = turnHue(k, shift)
        return finish(l, k)
    }

    private fun finish(l: Cooked, k: Int) = mixColor(mixColor(k, WHITE, l.heat), BLACK, l.dark)

    private fun mode(l: Cooked) = when (l.blend) { "add" -> PLUS; "screen" -> SCREEN; "lighten" -> LIGHTEN; "overlay" -> OVERLAY; "erase" -> CUT; else -> null }

    private fun gradient(l: Cooked, size: Float, a: Int, b: Int, t: Float): Shader? {
        val turn = l.gradTurn + l.gradSpin * t * 60
        val mid = floatArrayOf(0f, l.gradMid, 1f)
        return when (l.grad) {
            "line" -> { val x = cos(turn * RAD) * size; val y = sin(turn * RAD) * size; LinearGradient(-x, -y, x, y, intArrayOf(a, mixColor(a, b, .5f), b), mid, Shader.TileMode.CLAMP) }
            "round" -> RadialGradient(0f, 0f, size * 1.05f, intArrayOf(b, mixColor(a, b, .5f), a), mid, Shader.TileMode.CLAMP)
            // The seam turns with the blend, by shifting which colour starts.
            "sweep" -> { val q = fract(turn / 360); val c = IntArray(13) { i -> val v = fract(i / 12f + q); mixColor(a, b, (1 - abs(v * 2 - 1)).pow(if (l.gradMid < .5f) 2 * l.gradMid + .05f else 1 / (2.05f - 2 * l.gradMid))) }; SweepGradient(0f, 0f, c, null) }
            else -> null
        }
    }

    private fun paint(c: Canvas, l: Cooked, f: Frame, size: Float, a0: Int, b0: Int, alpha: Float, t: Float, ghost: Boolean, small: Boolean) {
        val w = size * l.width
        val lineOnly = l.style == "line" || !l.base.closed
        ink.xfermode = null
        ink.shader = null
        if (l.shadow > 0 && !ghost) {
            c.save()
            c.translate(size * l.shadowX, size * l.shadowY)
            setInk(BLACK, alpha * l.shadow * .30f, lineOnly, w, l)
            if (lineOnly) for (k in 1..3) { ink.strokeWidth = w * (1 + k * .5f); c.drawPath(shape, ink) }
            else { c.drawPath(solid, ink); ink.style = Paint.Style.STROKE; for (k in 1..3) { ink.strokeWidth = size * .05f * k; c.drawPath(solid, ink) } }
            c.restore()
        }
        if (l.glow > 0 && l.blend != "erase") {
            val dots = l.style == "dots" || l.style == "beads"
            if (!lineOnly && !dots) glow(c, 0f, 0f, size * (1.1f + l.glowSize * 1.4f), a0, alpha * l.glow * .75f)
            if (!ghost && !dots && (!small || lineOnly)) {
                val g = if (lineOnly) w else size * .05f
                c.drawPath(if (lineOnly) shape else solid, light(a0, alpha * l.glow * .22f, g * (2 + l.glowSize * 6)))
                c.drawPath(if (lineOnly) shape else solid, light(a0, alpha * l.glow * .4f, g * (1.4f + l.glowSize * 2)))
            }
        }
        if (l.echo > 0 && !ghost) for (k in 1..l.echo) {
            val go = k + if (l.echoRun) fract(t * .6f) - 1 else 0f
            val s = 1 + go * l.echoGap
            c.save(); c.scale(s, s)
            setInk(a0, alpha * (1 - go / (l.echo + 1f)) * .7f * if (l.echoRun) min(1f, go * 3) else 1f, true, max(w * .6f, size * .008f), l)
            c.drawPath(shape, ink)
            c.restore()
        }
        val shader = gradient(l, size, a0, b0, t)
        if (l.style == "dots" || l.style == "beads") {
            val segs = if (l.base.closed) en else en - 1
            val total = along[segs]
            val full = l.arc * if (l.arcLevel) f.level else 1f
            for (k in 0 until l.dots) {
                val u = fract(l.arcAt + t * l.arcRun * .5f + full * (if (l.base.closed) k / l.dots.toFloat() else k / (l.dots - 1f).coerceAtLeast(1f) * .9999f))
                if (k > l.dots * draw) break
                val d = u * total
                var i = 0
                var hi = segs
                while (hi - i > 1) { val m = (i + hi) / 2; if (along[m] <= d) i = m else hi = m }
                point(i, d)
                val x = px
                val y = py
                val col = if (l.grad == "none") a0 else mixColor(a0, b0, 1 - abs(u * 2 - 1))
                if (l.style == "beads") spark(c, x, y, size * l.dotSize * .5f, col, alpha)
                else { if (l.glow > 0 && !ghost) glow(c, x, y, size * l.dotSize * (1 + l.glowSize * 2.5f), col, alpha * l.glow); setInk(col, alpha, false, 0f, l); c.drawCircle(x, y, size * l.dotSize * .6f, ink) }
            }
            return
        }
        if (!lineOnly && !l.lvFill) {
            setInk(a0, alpha, false, w, l)
            if (shader != null) { ink.color = WHITE.withAlpha(alpha); ink.shader = shader }
            c.drawPath(solid, ink)
            ink.shader = null
        }
        if (l.lvFill && l.base.closed) {
            setInk(mixColor(a0, BLACK, .7f), alpha * .55f, false, w, l)
            c.drawPath(solid, ink)
            c.save()
            c.clipPath(solid)
            val top = size * l.tall * (1 - 2 * f.level * f.intro)
            path.rewind()
            path.moveTo(-size * 3, size * 3)
            for (k in 0..24) { val x = -size * 1.5f * l.wide + size * 3 * l.wide * k / 24; path.lineTo(x, top + size * .05f * sin(k * .8f + t * 4) + size * .03f * sin(k * 1.7f - t * 6)) }
            path.lineTo(size * 3, size * 3)
            path.close()
            setInk(a0, alpha, false, w, l)
            if (shader != null) { ink.color = WHITE.withAlpha(alpha); ink.shader = shader }
            c.drawPath(path, ink)
            ink.shader = null
            c.restore()
        }
        if (lineOnly || l.style == "both" || l.lvFill) {
            val col = if (l.style == "both" && !lineOnly) mixColor(b0, WHITE, .35f) else a0
            if (l.neon) {
                c.drawPath(shape, light(col, alpha * .16f, w * 6))
                c.drawPath(shape, light(col, alpha * .34f, w * 2.8f))
            }
            setInk(if (l.neon) mixColor(col, WHITE, .25f) else col, alpha, true, w, l)
            if (shader != null && lineOnly) { ink.color = WHITE.withAlpha(alpha); ink.shader = shader }
            c.drawPath(shape, ink)
            ink.shader = null
            if (l.neon) { setInk(WHITE, alpha * .9f, true, w * .36f, l); c.drawPath(shape, ink) }
        }
        if (!lineOnly && !ghost && (l.shade > 0 || l.shine > 0)) {
            c.save()
            c.clipPath(solid)
            fill.color = WHITE
            if (l.shade > 0) {
                fill.shader = RadialGradient(-size * .35f, -size * .42f, size * 1.7f, intArrayOf(WHITE.withAlpha(.75f * l.shade * alpha), WHITE.withAlpha(0f), BLACK.withAlpha(.62f * l.shade * alpha)), floatArrayOf(0f, .36f, 1f), Shader.TileMode.CLAMP)
                c.drawRect(-size * 3, -size * 3, size * 3, size * 3, fill)
            }
            if (l.shine > 0) {
                fill.shader = LinearGradient(0f, -size, 0f, size * .1f, WHITE.withAlpha(.7f * l.shine * alpha), WHITE.withAlpha(.05f * l.shine * alpha), Shader.TileMode.CLAMP)
                rect.set(-size * .95f * l.wide, -size * 1.3f * l.tall, size * .95f * l.wide, size * .08f)
                c.drawOval(rect, fill)
            }
            fill.shader = null
            c.restore()
        }
    }

    private fun setInk(color: Int, alpha: Float, line: Boolean, w: Float, l: Cooked) {
        ink.shader = null
        ink.color = color.withAlpha(alpha)
        ink.style = if (line) Paint.Style.STROKE else Paint.Style.FILL
        ink.strokeWidth = w
        ink.strokeCap = when (l.cap) { "flat" -> Paint.Cap.BUTT; "square" -> Paint.Cap.SQUARE; else -> Paint.Cap.ROUND }
        ink.strokeJoin = when (l.join) { "sharp" -> Paint.Join.MITER; "cut" -> Paint.Join.BEVEL; else -> Paint.Join.ROUND }
        ink.xfermode = mode(l)
    }

    private fun text(c: Canvas, l: Cooked, f: Frame, size: Float, a: Int, b: Int, alpha: Float, t: Float) {
        val s = l.words.replace("{level}", "${(f.level * 100).roundToInt()}")
        val line = l.style == "line"
        val y = size * .35f
        c.scale(l.wide, l.tall)
        fun go() { ink.typeface = l.face0; ink.textSize = size; ink.textAlign = Paint.Align.CENTER; c.drawText(s, 0f, y, ink) }
        if (l.shadow > 0) { setInk(BLACK, alpha * l.shadow * .6f, line, size * l.width, l); c.save(); c.translate(size * l.shadowX, size * l.shadowY); go(); c.restore() }
        if (l.glow > 0 && l.blend != "erase") {
            glow(c, 0f, 0f, size * (.7f + l.glowSize) * max(1f, s.length * .3f), a, alpha * l.glow * .4f)
            for (k in 1..2) { setInk(a, alpha * l.glow * .22f, true, size * .07f * k * (1 + l.glowSize * 2), l); ink.xfermode = PLUS; go() }
        }
        setInk(a, alpha, line, size * l.width * .5f, l)
        gradient(l, size, a, b, t)?.let { ink.color = WHITE.withAlpha(alpha); ink.shader = it }
        go()
        ink.shader = null
        if (l.neon || l.style == "both") { setInk(WHITE, alpha * .8f, true, size * .02f, l); go() }
    }

    private companion object {
        const val RAD = TAU / 360
        val FLOWS = setOf("rise", "fall", "left", "right", "burst", "gather", "swirl")
        val PLUS = PorterDuffXfermode(PorterDuff.Mode.ADD)
        val SCREEN = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        val LIGHTEN = PorterDuffXfermode(PorterDuff.Mode.LIGHTEN)
        val OVERLAY = PorterDuffXfermode(PorterDuff.Mode.OVERLAY)
        val CUT = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
    }
}

/** Colour from hue in degrees, saturation and brightness. */
fun hsv(h: Float, s: Float, v: Float): Int {
    val q = fract(h / 360) * 6
    fun ch(n: Int): Int { val k = (n + q) % 6; return ((v - v * s * min(k, min(4 - k, 1f)).coerceAtLeast(0f)) * 255).toInt().coerceIn(0, 255) }
    return (0xFF shl 24) or (ch(5) shl 16) or (ch(3) shl 8) or ch(1)
}

/** Turns a colour's hue by [deg], keeping its strength and brightness. */
fun turnHue(c: Int, deg: Float): Int {
    val r = (c shr 16 and 255) / 255f
    val g = (c shr 8 and 255) / 255f
    val b = (c and 255) / 255f
    val hi = max(r, max(g, b))
    val d = hi - min(r, min(g, b))
    if (d <= 0f) return c
    val h = 60 * when (hi) { r -> (g - b) / d; g -> 2 + (b - r) / d; else -> 4 + (r - g) / d }
    return hsv(h + deg, d / hi, hi)
}
