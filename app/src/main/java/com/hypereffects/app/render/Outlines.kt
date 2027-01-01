package com.hypereffects.app.render

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin

/** A shape as a run of points around the origin, about 1 in radius. */
class Outline(var closed: Boolean = true) {
    var x = FloatArray(256)
    var y = FloatArray(256)
    var n = 0
    fun add(a: Float, b: Float) {
        if (n == x.size) { x = x.copyOf(n * 2); y = y.copyOf(n * 2) }
        x[n] = a; y[n++] = b
    }
}

object Outlines {
    /** Shapes made of straight edges, as "x,y" corners. */
    private val corners = mapOf(
        "bolt" to ".25,-1 -.6,.15 -.05,.15 -.25,1 .6,-.2 .05,-.2", "cross" to "-.33,-1 .33,-1 .33,-.33 1,-.33 1,.33 .33,.33 .33,1 -.33,1 -.33,.33 -1,.33 -1,-.33 -.33,-.33",
        "arrow" to "0,-1 .8,-.1 .32,-.1 .32,1 -.32,1 -.32,-.1 -.8,-.1", "diamond" to "0,-1 .68,0 0,1 -.68,0", "kite" to "0,-1 .65,-.3 0,1 -.65,-.3",
        "battery" to "-.25,-1 .25,-1 .25,-.82 .6,-.82 .6,1 -.6,1 -.6,-.82 -.25,-.82", "plug" to "-.4,-1 -.2,-1 -.2,-.45 .2,-.45 .2,-1 .4,-1 .4,-.45 .7,-.45 .7,.1 .3,.55 .12,.55 .12,1 -.12,1 -.12,.55 -.3,.55 -.7,.1 -.7,-.45 -.4,-.45",
        "shield" to "0,-1 .8,-.7 .75,.1 .45,.65 0,1 -.45,.65 -.75,.1 -.8,-.7", "crown" to "-.9,.7 -1,-.45 -.5,.05 0,-.8 .5,.05 1,-.45 .9,.7",
        "bird" to "0,.1 .35,-.4 1,-.5 .55,-.12 .2,.45 0,.3 -.2,.45 -.55,-.12 -1,-.5 -.35,-.4", "rocket" to "0,-1 .32,-.5 .34,.35 .7,.8 .25,.68 .15,1 -.15,1 -.25,.68 -.7,.8 -.34,.35 -.32,-.5",
        "cat" to "-.8,-1 -.35,-.62 .35,-.62 .8,-1 .92,0 .6,.65 0,.9 -.6,.65 -.92,0", "chevron" to "-.9,-.2 0,-.75 .9,-.2 .9,.4 0,-.15 -.9,.4", "trapezoid" to "-.5,-.6 .5,-.6 1,.6 -1,.6",
        "slant" to "-.45,-.6 1,-.6 .45,.6 -1,.6", "hourglass" to "-.7,-1 .7,-1 .1,0 .7,1 -.7,1 -.1,0", "bow" to "-1,-.6 0,-.12 1,-.6 1,.6 0,.12 -1,.6", "bubble" to "-1,-.75 1,-.75 1,.45 .1,.45 -.45,1 -.35,.45 -1,.45",
        "mountain" to "-1,.7 -.35,-.45 -.1,-.05 .3,-.8 1,.7", "wing" to ".28,.12 .45,-.3 .75,-.62 1.05,-.76 1,-.58 1.12,-.6 1.02,-.4 1.1,-.38 .95,-.2 1,-.14 .82,.02 .84,.1 .62,.2 .6,.3 .4,.3", "crystal" to "0,-1 .5,-.45 .42,.6 0,1 -.42,.6 -.5,-.45",
        "tree" to "0,-1 .45,-.4 .25,-.4 .65,.1 .4,.1 .85,.6 .14,.6 .14,1 -.14,1 -.14,.6 -.85,.6 -.4,.1 -.65,.1 -.25,-.4 -.45,-.4", "house" to "0,-1 1,-.1 .72,-.1 .72,.85 -.72,.85 -.72,-.1 -1,-.1",
        "tulip" to "-.6,-1 -.3,-.62 0,-1 .3,-.62 .6,-1 .7,-.5 .5,-.05 .09,.12 .09,.55 .5,.1 .55,.4 .09,.85 .09,1 -.09,1 -.09,.85 -.55,.4 -.5,.1 -.09,.55 -.09,.12 -.5,-.05 -.7,-.5", "note" to "-.1,-1 .7,-.75 .7,-.4 .08,-.6 .08,.6 -.1,.85 -.45,.95 -.7,.78 -.65,.5 -.35,.35 -.1,.38",
        "gem" to "-.55,-.75 .55,-.75 1,-.2 0,.95 -1,-.2", "boat" to "-.05,-1 -.05,.3 -.75,.3 -.05,-1 .05,-.85 .7,.3 .05,.3 .05,.42 1,.42 .65,.9 -.65,.9 -1,.42 -.05,.42", "plane" to "0,-1 .95,.7 .2,.45 0,.85 -.2,.45 -.95,.7",
        "lantern" to "-.3,-1 .3,-1 .3,-.8 .75,-.5 .75,.5 .3,.8 .3,1 -.3,1 -.3,.8 -.75,.5 -.75,-.5 -.3,-.8", "balloon" to "0,-1 .5,-.85 .75,-.4 .65,.05 .25,.5 .2,.65 .2,.95 -.2,.95 -.2,.65 -.25,.5 -.65,.05 -.75,-.4 -.5,-.85",
        "cup" to "-.75,-.85 .75,-.85 .55,1 -.55,1", "trophy" to "-.6,-.95 .6,-.95 .6,-.75 1,-.75 .95,-.25 .55,.05 .15,.3 .15,.65 .5,.7 .5,.95 -.5,.95 -.5,.7 -.15,.65 -.15,.3 -.55,.05 -.95,-.25 -1,-.75 -.6,-.75",
        "cactus" to "-.2,-1 .2,-1 .2,.05 .45,.05 .45,-.5 .75,-.5 .75,.35 .2,.35 .2,1 -.2,1 -.2,.6 -.75,.6 -.75,-.25 -.45,-.25 -.45,.3 -.2,.3", "bell" to "-.12,-1 .12,-1 .15,-.82 .55,-.5 .62,.3 .9,.62 .2,.65 .15,.9 -.15,.9 -.2,.65 -.9,.62 -.62,.3 -.55,-.5 -.15,-.82",
        "flag" to "-.7,-1 -.55,-1 -.55,-.9 .8,-.5 -.55,-.05 -.55,1 -.7,1", "bulb" to "-.35,-.93 .35,-.93 .72,-.5 .68,.05 .32,.45 .32,.8 .15,1 -.15,1 -.32,.8 -.32,.45 -.68,.05 -.72,-.5", "mushroom" to "0,-.9 .6,-.7 .95,-.15 .9,.12 .28,.12 .35,.9 -.35,.9 -.28,.12 -.9,.12 -.95,-.15 -.6,-.7",
        "key" to "-.12,-.1 -.45,-.3 -.45,-.75 -.15,-1 .15,-1 .45,-.75 .45,-.3 .12,-.1 .12,.45 .4,.45 .4,.62 .12,.62 .12,.78 .4,.78 .4,1 -.12,1", "magnet" to "-.8,1 -.8,-.2 -.5,-.8 0,-1 .5,-.8 .8,-.2 .8,1 .35,1 .35,-.1 .2,-.45 0,-.55 -.2,-.45 -.35,-.1 -.35,1", "candy" to "-1,-.45 -.55,-.15 -.35,-.42 .35,-.42 .55,-.15 1,-.45 1,.45 .55,.15 .35,.42 -.35,.42 -.55,.15 -1,.45",
        "planet" to "-1,.42 -.62,-.02 -.5,-.5 0,-.72 .5,-.5 .66,-.2 1,-.42 .72,.1 .5,.5 0,.72 -.45,.55 -.55,.35",
    )
    private val open = setOf("spiral", "line", "wave", "zigzag", "square_wave", "heartbeat", "helix", "coil", "stairs")

    private fun sgnpow(v: Float, p: Float) = sign(v) * abs(v).pow(p)

    /** The plain shape before any wobble, stretched and rounded. */
    fun make(shape: String, sides: Int, depth: Float, round: Float): Outline {
        val o = Outline(shape !in open)
        val list = corners[shape]
        if (list != null) list.split(' ').forEach { val (a, b) = it.split(','); o.add(a.toFloat(), b.toFloat()) }
        else when (shape) {
            "polygon" -> for (i in 0 until sides.coerceAtLeast(3)) { val a = i * TAU / sides.coerceAtLeast(3) - TAU / 4; o.add(cos(a), sin(a)) }
            "star", "burst" -> for (i in 0 until sides * 2) {
                val a = i * TAU / (sides * 2) - TAU / 4
                val r = if (i % 2 == 1) 1 - depth.coerceAtMost(.95f) else if (shape == "burst" && i % 4 == 0) .7f else 1f
                o.add(cos(a) * r, sin(a) * r)
            }
            "gear" -> for (i in 0 until sides * 4) { val a = (i + if (i % 4 < 2) .15f * (if (i % 4 == 0) 1 else -1) else 0f) * TAU / (sides * 4); val r = if (i % 4 < 2) 1f else 1 - depth * .5f; o.add(cos(a) * r, sin(a) * r) }
            "saw" -> for (i in 0 until sides * 2) { val a = (i / 2 + if (i % 2 == 0) 0f else .12f) * TAU / sides; val r = if (i % 2 == 0) 1f else 1 - depth * .6f; o.add(cos(a) * r, sin(a) * r) }
            "snowflake" -> for (i in 0 until 6) for ((r, d) in FLAKE) { val a = i * TAU / 6 - TAU / 4 + d; o.add(cos(a) * r, sin(a) * r) }
            "line" -> { o.add(-1f, 0f); o.add(1f, 0f) }
            "zigzag" -> for (i in 0..sides) o.add(-1 + 2f * i / sides, if (i % 2 == 0) depth * .6f else -depth * .6f)
            "square_wave" -> for (i in 0 until sides) { val s = if (i % 2 == 0) depth * .6f else -depth * .6f; o.add(-1 + 2f * i / sides, s); o.add(-1 + 2f * (i + 1) / sides, s) }
            "stairs" -> for (i in 0 until sides) { val s = 1 - 2f * (i + .5f) / sides; o.add(-1 + 2f * i / sides, s); o.add(-1 + 2f * (i + 1) / sides, s) }
            "heartbeat" -> PULSE.forEach { (a, b) -> o.add(a, b * (.4f + depth)) }
            "ray" -> { o.add(0f, 0f); val a = .04f + depth * .4f; o.add(-a, -1f); o.add(a, -1f) }
            "pie" -> { o.add(0f, 0f); for (i in 0..40) { val a = -TAU / 4 + depth * TAU * i / 40; o.add(cos(a), sin(a)) } }
            "half" -> for (i in 0..48) { val a = PI.toFloat() + PI.toFloat() * i / 48; o.add(cos(a), sin(a) + .4f) }
            "capsule" -> for (i in 0 until 64) { val a = TAU * i / 64; o.add(cos(a) * .45f + if (cos(a) > 0) .55f else -.55f, sin(a) * .45f) }
            "moon" -> { for (i in 0..40) { val a = TAU * .14f + TAU * .72f * i / 40; o.add(cos(a), sin(a)) }; val e = TAU * .14f; for (i in 1 until 30) { val k = i / 30f; val a = lerp(-e, e, k); o.add(cos(e) - (1.1f - depth) * .9f * cos(a * 1.6f), sin(a) * 1f) } }
            "ghost" -> { for (i in 0..24) { val a = PI.toFloat() * (1 + i / 24f); o.add(cos(a) * .75f, sin(a) * .75f - .25f) }; for (i in 0..30) o.add(.75f - 1.5f * i / 30, .8f + .16f * sin(i / 30f * TAU * 3)) }
            "umbrella" -> { for (i in 0..30) { val a = PI.toFloat() * (1 + i / 30f); o.add(cos(a), sin(a) + .1f) }; for (i in 0..12) o.add(1 - .93f * i / 12, .1f - .1f * abs(sin(i / 12f * TAU))); o.add(.07f, .9f); o.add(-.07f, .9f); for (i in 0..12) o.add(-.07f - .93f * i / 12, .1f - .1f * abs(sin(i / 12f * TAU))) }
            else -> {
                val n = if (shape in setOf("spirograph", "lissajous", "rose", "coil", "helix")) 320 else 144
                for (i in 0 until if (o.closed) n else n + 1) {
                    val u = i / n.toFloat()
                    val a = u * TAU
                    val c = cos(a)
                    val s = sin(a)
                    fun polar(r: Float) = o.add(c * r, s * r)
                    when (shape) {
                        "flower" -> polar(1 - depth * .55f * (.5f - .5f * cos(a * sides)))
                        "heart" -> o.add(.95f * s * s * s, -(.8125f * c - .3125f * cos(2 * a) - .125f * cos(3 * a) - .0625f * cos(4 * a)))
                        "drop" -> o.add(.68f * s * sin(a / 2).pow(1.4f), -c)
                        "leaf" -> o.add(.5f * s * (1 - .25f * c), -c)
                        "butterfly" -> { val r = (exp2(c) - 2 * cos(4 * a) + sin(a / 12).pow(5)) / 4.2f; o.add(s * r, -c * r + .15f) }
                        "infinity" -> { val d = 1 + s * s; o.add(c / d, 1.2f * s * c / d) }
                        "squircle" -> { val p = .2f + depth * .8f; o.add(sgnpow(c, p) * .9f, sgnpow(s, p) * .9f) }
                        "blob" -> polar(.82f + .12f * depth * sin(a * 2 + 1) + .14f * depth * sin(a * 3 + 2.3f))
                        "spiral" -> { val r = u; val t = a * (1 + sides * .5f); o.add(cos(t) * r, sin(t) * r) }
                        "coil" -> { val t = a * sides; o.add(-1 + 2 * u + .2f * cos(t) * depth, .5f * sin(t) * depth) }
                        "helix" -> o.add(-1 + 2 * u, sin(a * sides * .5f) * depth * .8f)
                        "wave" -> o.add(-1 + 2 * u, sin(a * sides * .5f) * depth * .6f)
                        "egg" -> o.add(s * .74f * (1 - .16f * -c), -c)
                        "rose" -> { val r = lerp(1f, abs(cos(a * sides / 2f)), depth); polar(r) }
                        "astroid" -> { val p = 1 + depth * 4; o.add(sgnpow(c, p), sgnpow(s, p)) }
                        "sparkle" -> { val p = 2.6f + depth * 4; o.add(sgnpow(c, p) * .75f, sgnpow(s, p)) }
                        "cardioid" -> { val r = (1 - c) / 2; o.add(s * r * 1.2f, -c * r - .4f) }
                        "spirograph" -> { val k = sides.toFloat(); val d = depth * 1.4f; o.add(((k - 1) * c + d * cos((k - 1) * a)) / (k - 1 + d), ((k - 1) * s - d * sin((k - 1) * a)) / (k - 1 + d)) }
                        "lissajous" -> o.add(sin(a * sides + depth * 3), sin(a * (sides - 1)))
                        "cloud" -> { val r = .72f + .2f * abs(sin(a * 3.5f)); o.add(c * r * 1.1f, if (s > 0) s * r * .55f else s * r) }
                        "flame" -> { val k = sin(a / 2).pow(1.6f); o.add(.6f * s * k + .18f * sin(c * 3.2f) * (1 + c) * .5f, -c) }
                        "fish" -> o.add(c - .7f * s * s, .95f * c * s)
                        "eye" -> o.add(c, .55f * s * abs(s).pow(.4f))
                        "clover" -> polar(.35f + .65f * abs(cos(a * maxOf(3, sides) / 2f)).pow(.6f))
                        "pin" -> { val k = if (c < 0) 1 - .75f * (-c).pow(3) else 1f; o.add(.7f * s * k, -c * (if (c < 0) 1f else .8f)) }
                        "bean" -> { val r = .75f + .22f * cos(2 * a) - .2f * s; polar(r) }
                        "propeller" -> polar(.22f + .78f * abs(cos(a * sides / 2f)).pow(2 + depth * 5))
                        else -> o.add(c, s)
                    }
                }
            }
        }
        return densify(if (round > .01f) soften(o, round) else o)
    }

    private val FLAKE = listOf(1f to -.05f, 1f to .05f, .78f to .07f, .86f to .24f, .74f to .28f, .6f to .12f, .5f to .14f, .55f to .34f, .43f to .38f, .3f to TAU / 12)
    private val PULSE = listOf(-1f to 0f, -.45f to 0f, -.33f to -.18f, -.22f to 0f, -.12f to .12f, 0f to -.7f, .13f to .45f, .23f to 0f, .4f to 0f, .52f to -.2f, .66f to 0f, 1f to 0f)
    private fun exp2(c: Float) = kotlin.math.exp(c)

    /** Cuts corners twice, which turns them into curves. */
    private fun soften(o: Outline, k: Float): Outline {
        var a = o
        val q = .28f * k
        repeat(3) {
            val b = Outline(a.closed)
            val last = if (a.closed) a.n else a.n - 1
            if (!a.closed) b.add(a.x[0], a.y[0])
            for (i in 0 until last) {
                val j = (i + 1) % a.n
                b.add(lerp(a.x[i], a.x[j], q), lerp(a.y[i], a.y[j], q))
                b.add(lerp(a.x[i], a.x[j], 1 - q), lerp(a.y[i], a.y[j], 1 - q))
            }
            if (!a.closed) b.add(a.x[a.n - 1], a.y[a.n - 1])
            a = b
            if (a.n > 300) return a
        }
        return a
    }

    /** Splits long edges so wobble and trimming have something to work on. */
    private fun densify(o: Outline): Outline {
        val b = Outline(o.closed)
        for (i in 0 until if (o.closed) o.n else o.n - 1) {
            val j = (i + 1) % o.n
            val parts = (hypot(o.x[j] - o.x[i], o.y[j] - o.y[i]) / .09f).toInt().coerceIn(1, 24)
            for (k in 0 until parts) b.add(lerp(o.x[i], o.x[j], k / parts.toFloat()), lerp(o.y[i], o.y[j], k / parts.toFloat()))
        }
        if (!o.closed) b.add(o.x[o.n - 1], o.y[o.n - 1])
        return b
    }
}
