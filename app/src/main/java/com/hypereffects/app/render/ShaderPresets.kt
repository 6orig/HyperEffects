package com.hypereffects.app.render

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import com.hypereffects.app.core.AppLog
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/** A preset drawn by a GPU shader on Android 13+, with a canvas version for older phones. */
abstract class ShaderRenderer(private val source: String) : Renderer() {
    private var program: Any? = null
    private var failed = false

    override fun draw(c: Canvas, f: Frame) {
        if (Build.VERSION.SDK_INT >= 33 && c.isHardwareAccelerated && !failed) {
            try {
                drawShader(c, f)
                return
            } catch (e: IllegalArgumentException) {
                failed = true
                AppLog.e("render", "Shader rejected by this phone's graphics driver, using the simple version", e)
            }
        }
        drawFallback(c, f)
    }

    @RequiresApi(33)
    private fun drawShader(c: Canvas, f: Frame) {
        val s = program as? RuntimeShader ?: RuntimeShader(source).also { program = it }
        s.setFloatUniform("ctr", f.cx, f.cy)
        s.setFloatUniform("R", f.r)
        s.setFloatUniform("t", f.t)
        s.setFloatUniform("level", f.level)
        s.setFloatUniform("intro", f.intro)
        s.setFloatUniform("pop", f.pop)
        color(s, "c1", f.palette.v1)
        color(s, "c2", f.palette.v2)
        color(s, "c3", f.palette.deep)
        shaderPaint.shader = s
        c.drawRect(0f, 0f, f.w, f.h, shaderPaint)
    }

    private val shaderPaint = Paint()

    @RequiresApi(33)
    private fun color(s: RuntimeShader, name: String, v: Int) =
        s.setFloatUniform(name, (v shr 16 and 255) / 255f, (v shr 8 and 255) / 255f, (v and 255) / 255f)

    abstract fun drawFallback(c: Canvas, f: Frame)

    protected companion object {
        const val HEAD = """
uniform float2 ctr;
uniform float R;
uniform float t;
uniform float level;
uniform float intro;
uniform float pop;
uniform float3 c1;
uniform float3 c2;
uniform float3 c3;
float hash(float2 p) {
    p = fract(p * float2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}
float vnoise(float2 p) {
    float2 i = floor(p);
    float2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + float2(1.0, 0.0)), f.x),
               mix(hash(i + float2(0.0, 1.0)), hash(i + float2(1.0, 1.0)), f.x), f.y);
}
float fbm(float2 p) {
    float v = 0.0;
    float a = 0.5;
    for (int i = 0; i < 4; i++) {
        v += a * vnoise(p);
        p = float2(p.x * 1.6 - p.y * 1.2, p.x * 1.2 + p.y * 1.6) + float2(17.0, 9.2);
        a *= 0.5;
    }
    return v;
}
float sq(float x) { return x * x; }
// Joins a round blob to a shape softly. x is the distance outside, yz the direction and steepness
// of the surface: 0 in the middle of a blob, 1 at its edge, like a ball seen from above.
float3 join(float3 a, float2 p, float r, float k) {
    float b = length(p) - r;
    float h = max(k - abs(a.x - b), 0.0) / k;
    float m = h * h * 0.5;
    float w = a.x < b ? m : 1.0 - m;
    return float3(min(a.x, b) - h * h * k * 0.25, mix(a.yz, p / r, w));
}
// A solid colour over light: col covers what's behind by a, glow only adds to it.
half4 over(float3 col, float a, float3 glow) {
    float3 g = clamp(glow, 0.0, 1.0) * (1.0 - a);
    float ga = max(g.r, max(g.g, g.b));
    return half4(half3(clamp(col, 0.0, 1.0) * a + g), half(clamp(a + ga, 0.0, 1.0)));
}
"""
    }
}

class LiquidGlass : ShaderRenderer(HEAD + SRC) {
    override fun drawFallback(c: Canvas, f: Frame) {
        val p = f.palette
        val r = f.r * f.pop
        if (r < 1) return
        glow(c, f.cx - f.r, f.cy - f.r * .8f, f.r * 2.6f, p.v1, .45f)
        glow(c, f.cx + f.r, f.cy + f.r, f.r * 2.4f, p.v2, .4f)
        core(c, f, r)
        path.rewind()
        path.addCircle(f.cx, f.cy, r, android.graphics.Path.Direction.CW)
        c.save()
        c.clipPath(path)
        val top = f.cy + r - 2 * r * f.level * f.intro
        path.rewind()
        path.moveTo(f.cx - r, f.cy + r)
        for (i in 0..40) path.lineTo(f.cx - r + i * r / 20, top + sin(i * .2f + f.t * 2.2f) * r * .05f)
        path.lineTo(f.cx + r, f.cy + r)
        path.close()
        c.drawPath(path, vertical(top, f.cy + r, mixColor(p.v1, p.deep, .2f), mixColor(p.v2, p.deep, .35f)))
        fill.color = WHITE
        fill.shader = RadialGradient(f.cx, f.cy, r, intArrayOf(0, 0, 0x66FFFFFF), floatArrayOf(0f, .82f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(f.cx, f.cy, r, fill)
        fill.shader = null
        c.restore()
        rect.set(f.cx - r * .84f, f.cy - r * .84f, f.cx + r * .84f, f.cy + r * .84f)
        c.drawArc(rect, 200f, 62f, false, stroke(WHITE, .75f, r * .035f))
        c.drawCircle(f.cx, f.cy, r, stroke(WHITE, .45f, r * .014f))
    }

    private companion object {
        const val SRC = """
float3 field(float2 p) {
    float3 col = c3 * 0.9;
    float2 a = float2(sin(t * 0.41) * 1.2, cos(t * 0.33) * 1.4 - 0.5);
    float2 b = float2(cos(t * 0.29 + 2.0) * 1.3, sin(t * 0.37 + 1.0) * 1.5 + 0.6);
    col = mix(col, c1, 0.75 * exp(-dot(p - a, p - a) * 0.9));
    col = mix(col, c2, 0.70 * exp(-dot(p - b, p - b) * 1.0));
    float band = abs(fract((p.x + p.y * 0.55) * 1.7 + t * 0.06) - 0.5);
    col += smoothstep(0.40, 0.50, band) * 0.13;
    return col;
}
float3 shape(float2 p) {
    float ang = atan(p.y, p.x);
    float wob = 1.0 + 4.0 * exp(-t * 1.8);
    float r = 1.0 + wob * (0.016 * sin(ang * 3.0 + t * 1.6) + 0.010 * sin(ang * 5.0 - t * 2.1));
    float3 s = float3(length(p) - r, p / r);
    s = join(s, p - float2(sin(t * 0.8) * 0.62, 1.36 - 0.46 * sin(t * 0.63)), 0.17, 0.40);
    s = join(s, p - float2(1.24 - 0.38 * sin(t * 0.51 + 1.0), -0.66 + 0.25 * cos(t * 0.7)), 0.13, 0.34);
    s = join(s, p - float2(-1.26 + 0.40 * sin(t * 0.57 + 2.6), 0.42 + 0.35 * sin(t * 0.43)), 0.10, 0.30);
    return s;
}
half4 main(float2 xy) {
    float2 w = (xy - ctr) / R;
    float2 p = w / max(pop, 0.02);
    float3 sh = shape(p);
    float d = sh.x;
    float inside = (1.0 - smoothstep(-2.0 / R, 2.0 / R, d));
    float out1 = max(d, 0.0);
    float3 glow = mix(c1, c2, clamp(w.y * 0.4 + 0.5, 0.0, 1.0)) * (0.42 * exp(-out1 * 3.2) + 0.30 * exp(-out1 * 16.0)) * intro;
    // Light focused through the drop lands below it.
    float2 cs = (w - float2(0.10, 1.62)) / float2(0.95, 0.16);
    glow += (0.5 * c1 + 0.3) * 0.34 * exp(-dot(cs, cs)) * intro;
    if (inside <= 0.0) return over(float3(0.0), 0.0, glow);
    float steep = length(sh.yz);
    float2 n = sh.yz / max(steep, 0.001);
    float edge = pow(clamp((steep - 0.56) / 0.44, 0.0, 1.0), 2.2);
    float2 off = -n * edge * 0.95;
    float3 g = float3(field(p * 0.9 + off).r, field(p * 0.9 + off * 1.14).g, field(p * 0.9 + off * 1.28).b);
    float lv = mix(1.10, -1.10, level * intro) + 0.050 * sin(p.x * 4.0 + t * 2.6) + 0.030 * sin(p.x * 7.0 - t * 3.7);
    float liquid = smoothstep(-0.012, 0.012, p.y - lv);
    float depth = clamp((p.y - lv) * 0.7, 0.0, 1.0);
    float3 lc = mix(mix(c1, float3(1.0), 0.18), mix(c2, c3, 0.45), depth);
    // Caustics: bright threads where two drifting ripples meet.
    float2 q = p * 3.4 + off * 1.5;
    float ca = abs(vnoise(q + float2(t * 0.7, t * 0.4)) - vnoise(q * 1.1 + float2(-t * 0.5, 7.0)));
    lc += (0.35 * c1 + 0.20) * pow(1.0 - clamp(ca * 2.2, 0.0, 1.0), 7.0) * (1.0 - depth * 0.6);
    float bub = 0.0;
    for (int i = 0; i < 7; i++) {
        float fi = float(i);
        float k = fract(t * (0.16 + 0.05 * sin(fi * 5.1)) + fi * 0.37);
        float2 bp = float2(sin(fi * 2.4) * 0.62 + 0.05 * sin(t * 3.0 + fi), mix(1.0, lv, k));
        float br = 0.020 + 0.022 * fract(fi * 0.618);
        float bd = length(p - bp);
        bub += ((1.0 - smoothstep(br * 0.72, br, bd)) * smoothstep(br * 0.45, br * 0.95, bd) + 0.8 * (1.0 - smoothstep(0.0, br * 0.35, length(p - bp + br * 0.35)))) * (1.0 - smoothstep(0.9, 1.0, k));
    }
    g = mix(g, lc * 0.82 + g * 0.20, liquid * 0.88) + bub * liquid * 0.55;
    g += (0.45 * c1 + 0.25) * exp(-abs(p.y - lv) * 60.0);
    // Thin-film colours along the rim
    float3 film = 0.5 + 0.5 * cos(6.283 * (float3(0.0, 0.33, 0.67) + edge * 0.9 + p.x * 0.35 + t * 0.10));
    g += film * edge * edge * 0.30;
    float2 L = float2(-0.6, -0.8);
    float hi = pow(max(dot(n, L), 0.0), 6.0) * edge;
    float lo = pow(max(dot(n, -L), 0.0), 8.0) * edge;
    g += hi * 1.15 + lo * 0.65 + edge * edge * edge * 0.22;
    float2 s1 = (p - float2(-0.44, -0.60)) * float2(1.0, 1.9);
    g += 0.55 * (1.0 - smoothstep(0.06, 0.24, length(s1))) * 0.55;
    // Shade the middle a little so the numbers stay readable.
    g *= 1.0 - 0.30 * exp(-dot(p, p) * 4.5);
    return over(g, inside, glow);
}
"""
    }
}

class Plasma : ShaderRenderer(HEAD + SRC) {
    override fun drawFallback(c: Canvas, f: Frame) {
        val p = f.palette
        val r = f.r * f.pop
        glow(c, f.cx, f.cy, r * 2.5f, p.v1, .6f)
        core(c, f, r)
        for (i in 0 until 9) {
            val a = i / 9f * TAU + f.t * .3f + noise(f.t * .5f, i) * .6f
            path.rewind()
            for (j in 0..12) {
                val k = .45f + .55f * j / 12f
                val aa = a + noise(k * 3 + f.t * 1.4f, i + 20) * .5f * k
                val x = f.cx + cos(aa) * r * k * .97f
                val y = f.cy + sin(aa) * r * k * .97f
                if (j == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            neon(c, if (i % 2 == 0) p.v1 else p.v2, .85f, r * .022f)
            glow(c, f.cx + cos(a) * r * .97f, f.cy + sin(a) * r * .97f, r * .3f, p.v1, .8f)
        }
        c.drawCircle(f.cx, f.cy, r, stroke(p.v1, .9f, r * .025f))
    }

    private companion object {
        const val SRC = """
half4 main(float2 xy) {
    float2 p = (xy - ctr) / (R * 1.04 * max(pop, 0.02));
    float r = length(p);
    float beat = 0.5 + 0.5 * sin(t * 2.6);
    float ang = atan(p.y, p.x);
    float2 dir = p / max(r, 0.001);
    if (r > 2.9) return half4(0.0);
    // Flares licking off the surface
    float fl = fbm(dir * 2.6 + float2(t * 0.35, -t * 0.28) + r * 0.6);
    float halo = exp(-max(r - 1.0, 0.0) * (5.6 - 4.4 * fl));
    float3 glow = mix(c1, c2, smoothstep(0.35, 0.65, fl)) * halo * (0.50 + 0.12 * beat) * intro;
    float ball = (1.0 - smoothstep(1.0 - 1.5 / R, 1.0 + 1.5 / R, r));
    if (ball <= 0.0) return over(float3(0.0), 0.0, glow);
    float z = sqrt(max(1.0 - r * r, 0.0));
    float2 q = p * (1.55 - 0.55 * z) * 1.6;
    float2 warp = float2(fbm(q + float2(0.0, t * 0.26)), fbm(q + float2(5.2, -t * 0.22)));
    float n = fbm(q * 1.2 + warp * 2.6 + float2(t * 0.16, 0.0));
    float vein = pow(1.0 - abs(n * 2.0 - 1.0), 9.0);
    float3 col = mix(c3 * 0.7, c1 * 0.62, smoothstep(0.34, 0.74, n));
    col = mix(col, c2 * 0.72, smoothstep(0.46, 0.76, warp.x) * 0.8);
    col += vein * mix(c1, float3(1.0), 0.4) * 0.75;
    // Arcs from the core to the shell
    for (int i = 0; i < 6; i++) {
        float fi = float(i);
        float a0 = fi * 1.047 + t * 0.35 + 0.9 * (vnoise(float2(t * 0.6, fi * 7.0)) - 0.5);
        float bend = (vnoise(float2(r * 3.2 - t * 2.4, fi * 13.0)) - 0.5) * 0.85 * r;
        float da = abs(fract((ang - a0 - bend) / 6.2832 + 0.5) - 0.5) * 6.2832 * r;
        float live = 0.45 + 0.55 * vnoise(float2(t * 5.0, fi * 3.0));
        col += (mix(c1, c2, fract(fi * 0.5) * 2.0) * 0.020 / (da + 0.020) + 0.8 * (1.0 - smoothstep(0.0, 0.016, da))) * live * smoothstep(0.30, 0.62, r);
    }
    float rim = pow(1.0 - z, 3.0);
    col += rim * mix(c1, float3(1.0), 0.35) * 0.85;
    col *= mix(1.0, 0.40, exp(-r * r * 5.0));
    col += 0.28 * (1.0 - smoothstep(0.0, 0.30, length((p - float2(-0.40, -0.56)) * float2(1.0, 1.7))));
    return over(col, ball, glow);
}
"""
    }
}

class Aurora : ShaderRenderer(HEAD + SRC) {
    override fun draw(c: Canvas, f: Frame) {
        for (i in 0 until count(80, f)) {
            val tw = .4f + .6f * sin(f.t * (1 + 2 * rnd(i, 4)) + i)
            dot(c, f.w * rnd(i, 1), f.h * rnd(i, 2), f.r * (.006f + .012f * rnd(i, 3)), WHITE, tw * f.intro)
        }
        super.draw(c, f)
        for (i in 0 until 2) {
            val k = fract(f.t * .16f + i * .5f) * 4
            if (k > 1) continue
            val seed = (f.t * .16f + i * .5f).toInt() * 7 + i
            trail(c, k, .16f + f.shutter, 8, WHITE, sin(k * TAU / 2), f.r * .022f) { q ->
                at(f.w * (.1f + .5f * rnd(seed, 1)) + f.w * .7f * q, f.h * (.08f + .2f * rnd(seed, 2)) + f.h * .22f * q)
            }
        }
        core(c, f, f.r * .92f * f.pop)
        gauge(c, f, f.r * .94f, f.r * .05f)
    }

    override fun drawFallback(c: Canvas, f: Frame) {
        val cols = intArrayOf(f.palette.v1, f.palette.v2, f.palette.v3)
        for (b in 0 until 3) {
            val base = f.h * (.62f - b * .10f)
            val height = f.h * (.42f + .06f * b) * f.intro
            val n = 60
            val step = f.w / n
            for (i in 0..n) {
                val u = i / n.toFloat()
                val y = base + noise(u * 2.6f + f.t * .16f + b * 9, b) * f.h * .11f
                val top = y - height * (.75f + .25f * noise(u * 5 + f.t * .35f, b + 3))
                val a = .30f + .22f * noise(u * 11 + f.t * .7f, b + 11)
                val g = light(WHITE, 1f, step * 1.3f)
                g.strokeCap = Paint.Cap.BUTT
                g.shader = LinearGradient(0f, top, 0f, y, intArrayOf(0, cols[b].withAlpha(a * .5f), mixColor(cols[b], WHITE, .25f).withAlpha(a), 0), floatArrayOf(0f, .55f, .93f, 1f), Shader.TileMode.CLAMP)
                c.drawLine(i * step, top, i * step, y, g)
                g.shader = null
            }
        }
    }

    private companion object {
        const val SRC = """
half4 main(float2 xy) {
    float2 w = (xy - ctr) / R;
    float3 glow = float3(0.0);
    for (int i = 0; i < 4; i++) {
        float fi = float(i);
        float x = w.x * (0.55 + 0.10 * fi) + fi * 5.3 + t * (0.05 + 0.03 * fi);
        // Folds in the curtain
        float fold = (vnoise(float2(x * 1.3, t * 0.16 + fi * 3.0)) - 0.5) * 2.2 + (vnoise(float2(x * 3.4 - t * 0.2, fi)) - 0.5) * 0.45;
        float base = 0.95 - fi * 0.62 + fold;
        float h = (base - w.y) / (2.5 + 0.6 * fi);
        float rays = 0.45 + 0.55 * vnoise(float2(x * 15.0 + fold * 4.0, t * 0.55 + fi * 9.0));
        rays *= 0.65 + 0.35 * vnoise(float2(x * 42.0, t * 0.9));
        float body = smoothstep(-0.02, 0.05, h) * exp(-h * 3.1) * rays;
        float hem = exp(-abs(h - 0.035) * 34.0) * (0.35 + 0.65 * rays);
        float3 col = mix(c1, c2, clamp(h * 1.9 + 0.25 * fi - 0.2, 0.0, 1.0));
        glow += (col * body * 0.95 + mix(c1, float3(1.0), 0.45) * hem * 0.40) * (0.85 - 0.14 * fi);
    }
    return over(float3(0.0), 0.0, glow * intro);
}
"""
    }
}

class BlackHole : ShaderRenderer(HEAD + SRC) {
    override fun drawFallback(c: Canvas, f: Frame) {
        val p = f.palette
        val r = f.r * f.pop
        glow(c, f.cx, f.cy, r * 2.6f, p.v1, .5f)
        c.save()
        c.rotate(-14f, f.cx, f.cy)
        for (pass in 0..1) {
            for (i in 0 until 14) {
                val k = i / 13f
                val a = r * (1.05f + 1.1f * k)
                rect.set(f.cx - a, f.cy - a * .28f, f.cx + a, f.cy + a * .28f)
                c.drawArc(rect, if (pass == 0) 180f else 0f, 180f, false, light(mixColor(mixColor(p.v1, WHITE, .5f - k * .5f), p.v2, k), (1 - k) * (if (pass == 0) .55f else .30f), r * .10f))
            }
            if (pass == 0) dot(c, f.cx, f.cy, r * .84f, BLACK, 1f)
        }
        c.restore()
        c.drawCircle(f.cx, f.cy, r * .86f, light(mixColor(p.v1, WHITE, .5f), .9f, r * .03f))
    }

    private companion object {
        const val SRC = """
float disc(float2 q, float spin) {
    float r = length(q);
    float a = atan(q.y, q.x) + spin * t * 2.6 / pow(max(r, 0.5), 1.5);
    float2 u = float2(cos(a), sin(a));
    float streak = fbm(float2(r * 7.0, 0.0) + u * 1.4) * 0.65 + vnoise(float2(r * 22.0, 3.0) + u * 0.9) * 0.45;
    return smoothstep(0.98, 1.12, r) * exp(-(r - 1.05) * 1.9) * (0.35 + 1.5 * streak * streak);
}
half4 main(float2 xy) {
    float2 p = (xy - ctr) / (R * max(pop, 0.02));
    float cs = 0.966;
    float sn = 0.259;
    p = float2(p.x * cs - p.y * sn, p.x * sn + p.y * cs);
    float r = length(p);
    if (r > 4.0) return half4(0.0);
    float hole = 0.86;
    float solid = (1.0 - smoothstep(hole - 2.0 / R, hole + 2.0 / R, r));
    float boost = 1.0 - 0.55 * clamp(p.x / 1.6, -1.0, 1.0);
    // The near side of the disc crosses in front of the hole, the far side passes behind.
    float2 q = float2(p.x, p.y / 0.25);
    float flat1 = disc(q, 1.0);
    float front = 1.35 * flat1 * smoothstep(-0.01, 0.03, p.y);
    float back = 1.35 * flat1 * (1.0 - smoothstep(-0.01, 0.03, p.y)) * (1.0 - solid);
    // Gravity bends light from the far side up over the top and under the bottom.
    float lr = (r - hole) / 0.62;
    float bent = disc(p / r * (1.0 + lr * 1.3), 1.0) * smoothstep(0.0, 0.05, lr) * exp(-lr * 2.3) * (0.55 + 0.45 * (1.0 - smoothstep(-0.6, 0.3, p.y / r))) * (1.0 - solid);
    float ring = exp(-abs(r - hole - 0.030) * 60.0) * (0.75 + 0.25 * sin(atan(p.y, p.x) * 2.0 + t * 2.0));
    float heat = clamp((front + back + bent) * boost, 0.0, 3.0);
    float3 col = mix(c2, c1, clamp(heat * 0.9, 0.0, 1.0));
    col = mix(col, float3(1.0), clamp(heat * 0.55 - 0.18, 0.0, 0.92));
    float3 light = col * heat * 1.15 + mix(c1, float3(1.0), 0.6) * ring * boost;
    light += c1 * 0.30 * exp(-max(r - hole, 0.0) * 2.4) * (1.0 - solid);
    // Matter spiralling in
    float a = atan(p.y, p.x) + 5.0 / max(r, 0.6) + t * 0.5;
    light += mix(c2, c1, 0.5) * pow(vnoise(float2(a * 1.91 * 2.0, r * 2.0 + t * 0.8)), 6.0) * 0.9 * exp(-max(r - 1.1, 0.0) * 0.9) * (1.0 - solid);
    float3 inFront = clamp(light * smoothstep(0.0, 0.2, front) * solid, 0.0, 1.0);
    return over(inFront, solid, light * (1.0 - solid) * intro);
}
"""
    }
}

class Nebula : ShaderRenderer(HEAD + SRC) {
    override fun draw(c: Canvas, f: Frame) {
        super.draw(c, f)
        val p = f.palette
        for (i in 0 until count(70, f)) {
            val a = rnd(i, 1) * TAU + f.t * (.05f + .05f * rnd(i, 5))
            val d = f.r * (1.05f + 1.7f * rnd(i, 2))
            val tw = (.5f + .5f * sin(f.t * (1.5f + 2 * rnd(i, 4)) + i * 3)).pow(2)
            val x = f.cx + cos(a) * d * f.intro
            val y = f.cy + sin(a) * d * f.intro * 1.15f
            spark(c, x, y, f.r * (.006f + .015f * rnd(i, 3)), if (i % 2 == 0) p.v1 else p.v2, tw * f.intro)
            if (i % 9 == 0) {
                val s = f.r * .16f * tw
                c.drawLine(x - s, y, x + s, y, light(WHITE, .55f * tw, f.r * .008f))
                c.drawLine(x, y - s, x, y + s, light(WHITE, .55f * tw, f.r * .008f))
            }
        }
        core(c, f, f.r * .82f * f.pop)
        gauge(c, f, f.r * .84f, f.r * .05f)
    }

    override fun drawFallback(c: Canvas, f: Frame) {
        val p = f.palette
        for (i in 0 until 90) {
            // Two spiral arms of overlapping clouds
            val u = rnd(i)
            val d = f.r * (.8f + 1.5f * u) * f.intro
            val a = (i % 2) * TAU / 2 + u * 3.4f + (rnd(i, 2) - .5f) * .9f + f.t * .2f
            glow(c, f.cx + cos(a) * d, f.cy + sin(a) * d * 1.1f, f.r * (.45f + .5f * rnd(i, 1)), when (i % 3) { 0 -> p.v1; 1 -> p.v2; else -> p.v3 }, .42f * (1 - u * .5f) * f.intro)
        }
    }

    private companion object {
        const val SRC = """
half4 main(float2 xy) {
    float2 p = (xy - ctr) / (R * max(intro, 0.05));
    float r = length(p);
    if (r > 3.8) return half4(0.0);
    // Swirl: the middle has turned further than the edges.
    float tw = 2.2 * exp(-r * 0.55) + t * 0.13;
    float2 s = float2(p.x * cos(tw) - p.y * sin(tw), p.x * sin(tw) + p.y * cos(tw));
    float2 warp = float2(fbm(s * 1.1 + float2(0.0, t * 0.10)), fbm(s * 1.1 + float2(4.7, -t * 0.08)));
    float n = fbm(s * 1.5 + warp * 2.4);
    float d = smoothstep(0.30, 0.86, n) * (1.0 - smoothstep(0.9, 3.0, r + (warp.y - 0.5) * 1.6));
    float fil = pow(1.0 - abs(fbm(s * 2.4 + warp * 3.0) * 2.0 - 1.0), 8.0);
    float3 col = mix(c1, c2, smoothstep(0.35, 0.65, warp.x));
    col = mix(col, float3(1.0), d * d * 0.35);
    float3 glow = col * d * 1.25 + mix(c1, float3(1.0), 0.4) * fil * d * 0.75;
    glow += c1 * 0.25 * exp(-r * 1.3);
    return over(float3(0.0), 0.0, glow * intro);
}
"""
    }
}

class Inferno : ShaderRenderer(HEAD + SRC) {
    override fun draw(c: Canvas, f: Frame) {
        super.draw(c, f)
        // Embers carried up by the heat
        for (i in 0 until count(60, f)) {
            val k = fract(f.t * (.35f + .4f * rnd(i, 1)) + rnd(i))
            val a = rnd(i, 2) * TAU
            trail(c, k, .05f + f.shutter * .9f, 3, if (i % 4 == 0) WHITE else mixColor(f.palette.v2, FIRE, .7f), half(1 - k) * smooth(0f, .1f, k) * f.intro, f.r * (.012f + .02f * rnd(i, 3))) { q ->
                val s = q.coerceAtLeast(0f)
                at(
                    f.cx + cos(a) * f.r * (.95f - .3f * s) + noise(s * 4 + i, i) * f.r * .35f * s,
                    f.cy + sin(a) * f.r * .95f - f.r * 2.5f * s * (.6f + .6f * rnd(i, 4)),
                )
            }
        }
        core(c, f, f.r * .86f * f.pop)
        gauge(c, f, f.r * .88f, f.r * .05f)
    }

    override fun drawFallback(c: Canvas, f: Frame) {
        for (i in 0 until 220) {
            val k = fract(f.t * (.9f + .6f * rnd(i, 1)) + rnd(i))
            val a = rnd(i, 2) * TAU
            val x = f.cx + cos(a) * f.r * .94f + noise(f.t * 1.4f + i, i) * f.r * .18f * k
            val y = f.cy + sin(a) * f.r * .94f - f.r * (.5f + .7f * smooth(1f, -1f, sin(a))) * k
            val heat = if (k < .35f) mixColor(0xFFFFE08A.toInt(), FIRE, k / .35f) else mixColor(FIRE, 0xFFE0301E.toInt(), (k - .35f) / .65f)
            glow(c, x, y, f.r * .36f * (1 - k * .7f), heat, .75f * (1 - k) * f.intro)
        }
    }

    private companion object {
        const val FIRE = 0xFFFF8A1E.toInt()
        const val SRC = """
half4 main(float2 xy) {
    float2 p = (xy - ctr) / (R * max(pop, 0.02));
    float r = length(p);
    if (r > 2.7 || r < 0.78) return half4(0.0);
    float2 dir = p / max(r, 0.001);
    float up = clamp(-dir.y, -1.0, 1.0);
    // Flames leave the ring and rise; the noise they're cut from scrolls up faster than it churns.
    float2 q = p * 2.1;
    q.y += t * 2.7;
    q.x += 0.25 * sin(p.y * 2.0 + t * 1.7);
    float2 warp = float2(fbm(q * 0.9 + float2(t * 0.3, 0.0)), fbm(q * 0.9 + 9.0)) - 0.5;
    float n = fbm(q * float2(1.5, 0.85) + warp * 1.7);
    float reach = 0.30 + 0.95 * smoothstep(-0.5, 1.0, up) * (0.75 + 0.25 * level);
    float h = max(r - 0.90, 0.0) / reach;
    float f = clamp((n * 1.75 - h * 1.15 - 0.12), 0.0, 1.0) * smoothstep(0.80, 0.92, r);
    float3 fire = mix(c2, float3(1.0, 0.42, 0.06), 0.65);
    float3 hot = mix(c1, float3(1.0, 0.86, 0.45), 0.75);
    float3 col = mix(fire * 0.75, fire, smoothstep(0.05, 0.35, f));
    col = mix(col, float3(1.0, 0.58, 0.12), smoothstep(0.22, 0.48, f) * 0.8);
    col = mix(col, hot, smoothstep(0.45, 0.80, f));
    col = mix(col, float3(1.0), smoothstep(0.78, 1.0, f) * 0.7);
    float body = smoothstep(0.04, 0.40, f);
    float3 glow = fire * (0.42 * exp(-max(r - 0.9, 0.0) * 2.2) * (0.6 + 0.4 * up));
    return over(col * intro, body * intro, glow * intro);
}
"""
    }
}

class LiquidMetal : ShaderRenderer(HEAD + SRC) {
    override fun drawFallback(c: Canvas, f: Frame) {
        val p = f.palette
        glow(c, f.cx, f.cy, f.r * 2.4f, p.v1, .4f)
        for (i in 0 until 6) {
            val a = i * 1.05f + f.t * .6f
            val d = f.r * (1.15f + .35f * sin(f.t * .8f + i))
            orb(c, f.cx + cos(a) * d, f.cy + sin(a) * d, f.r * (.16f + .05f * (i % 3)), mixColor(p.primary, p.v2, i / 6f), .85f)
        }
        core(c, f, f.r * f.pop)
        gauge(c, f, f.r * .98f, f.r * .05f)
    }

    private companion object {
        const val SRC = """
float3 shape(float2 p) {
    float ang = atan(p.y, p.x);
    float r = 0.98 + 0.018 * sin(ang * 3.0 + t * 1.3) + 0.012 * sin(ang * 5.0 - t * 1.7);
    float3 s = float3(length(p) - r, p / r);
    for (int i = 0; i < 6; i++) {
        float fi = float(i);
        float a = fi * 1.047 + t * 0.42 + 0.35 * sin(t * 0.5 + fi * 2.0);
        float o = 1.12 + 0.44 * sin(t * (0.62 + 0.07 * fi) + fi * 1.9);
        s = join(s, p - float2(cos(a), sin(a)) * o, 0.18 + 0.05 * sin(fi * 2.3), 0.42);
    }
    return s;
}
half4 main(float2 xy) {
    float2 p = (xy - ctr) / (R * max(pop, 0.02));
    float3 sh = shape(p);
    float d = sh.x;
    float solid = (1.0 - smoothstep(-1.5 / R, 1.5 / R, d));
    float3 glow = mix(c1, c2, 0.5 + 0.5 * sin(atan(p.y, p.x) + t)) * (0.45 * exp(-max(d, 0.0) * 4.0) + 0.25 * exp(-max(d, 0.0) * 18.0)) * intro;
    if (solid <= 0.0) return over(float3(0.0), 0.0, glow);
    // Slow swells cross the domed surface and calm down towards the edge.
    float l2 = dot(sh.yz, sh.yz);
    float2 n2 = sh.yz * 0.985 / pow(1.0 + l2 * l2 * l2 * 0.35, 0.1667);
    float2 sw = p * 1.9;
    n2 += (float2(vnoise(sw + float2(t * 0.45, 0.0)), vnoise(sw + float2(8.0, -t * 0.4))) - 0.5) * 0.85 * clamp(1.15 - dot(n2, n2), 0.0, 1.0);
    n2 /= max(1.0, length(n2) * 1.02);
    float nz = sqrt(max(1.0 - dot(n2, n2), 0.0));
    float3 rf = float3(2.0 * n2 * nz, 2.0 * nz * nz - 1.0);
    // A made-up studio to reflect: dark floor, glowing horizon, soft boxes overhead.
    float y = -rf.y + 0.10 * sin(rf.x * 3.0 + t * 0.7);
    float3 env = mix(c3 * 0.8, mix(c1, c3, 0.30), smoothstep(-0.45, 0.30, y));
    env = mix(env, mix(c1, float3(1.0), 0.80), smoothstep(0.18, 0.62, y) * (1.0 - 0.80 * smoothstep(0.78, 0.97, y)));
    env += mix(c2, float3(1.0), 0.25) * exp(-sq((y + 0.55) * 4.2)) * 0.80;
    env += mix(c1, float3(1.0), 0.35) * exp(-sq((y + 0.08) * 8.0)) * 0.30;
    env += c2 * exp(-sq((rf.x - 0.72) * 4.0)) * 0.45 + c1 * exp(-sq((rf.x + 0.78) * 4.0)) * 0.45;
    env += pow(1.0 - nz, 3.0) * 0.35;
    env *= 1.0 - 0.62 * exp(-dot(p * float2(1.0, 1.5), p * float2(1.0, 1.5)) * 2.6);
    return over(env, solid, glow);
}
"""
    }
}
