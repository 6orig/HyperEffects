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
        s.setFloatUniform("bga", f.backdrop)
        color(s, "c1", f.palette.primary)
        color(s, "c2", f.palette.tertiary)
        color(s, "c3", f.palette.primaryContainer)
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
uniform float bga;
uniform float3 c1;
uniform float3 c2;
uniform float3 c3;
"""
    }
}

class LiquidGlass : ShaderRenderer(HEAD + SRC) {
    override fun drawFallback(c: Canvas, f: Frame) {
        val r = f.r * f.intro
        if (r < 1) return
        glow(c, f.cx - f.r, f.cy - f.r * .8f, f.r * 2.6f, f.palette.primary, .45f)
        glow(c, f.cx + f.r, f.cy + f.r, f.r * 2.4f, f.palette.tertiary, .4f)
        path.rewind()
        path.addCircle(f.cx, f.cy, r, android.graphics.Path.Direction.CW)
        c.save()
        c.clipPath(path)
        c.drawColor(0xFFFFFF.withAlpha(.10f))
        val top = f.cy + r - 2 * r * f.level * f.intro
        path.rewind()
        path.moveTo(f.cx - r, f.cy + r)
        var x = f.cx - r
        while (x <= f.cx + r) {
            path.lineTo(x, top + sin(x / r * 4 + f.t * 2.2f) * r * .05f)
            x += r / 20
        }
        path.lineTo(f.cx + r, f.cy + r)
        path.close()
        fill.shader = LinearGradient(0f, top, 0f, f.cy + r, f.palette.primary.withAlpha(.85f), f.palette.tertiary.withAlpha(.6f), Shader.TileMode.CLAMP)
        fill.alpha = 255
        c.drawPath(path, fill)
        fill.shader = RadialGradient(f.cx, f.cy, r, intArrayOf(0, 0, 0x66FFFFFF), floatArrayOf(0f, .82f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(f.cx, f.cy, r, fill)
        fill.shader = null
        c.restore()
        rect.set(f.cx - r * .84f, f.cy - r * .84f, f.cx + r * .84f, f.cy + r * .84f)
        c.drawArc(rect, 200f, 62f, false, stroke(-1, .75f, r * .035f))
        c.drawCircle(f.cx, f.cy, r, stroke(-1, .35f, r * .012f))
    }

    private companion object {
        const val SRC = """
float3 field(float2 p) {
    float3 col = c3 * 0.16;
    float2 a = float2(sin(t * 0.41) * 1.2, cos(t * 0.33) * 1.6 - 0.5);
    float2 b = float2(cos(t * 0.29 + 2.0) * 1.3, sin(t * 0.37 + 1.0) * 1.7 + 0.6);
    float2 d = float2(sin(t * 0.23 + 4.0) * 1.5, cos(t * 0.27 + 3.0) * 2.0);
    col = mix(col, c1, 0.80 * exp(-dot(p - a, p - a) * 0.60));
    col = mix(col, c2, 0.70 * exp(-dot(p - b, p - b) * 0.75));
    col = mix(col, c3, 0.60 * exp(-dot(p - d, p - d) * 0.50));
    float band = abs(fract((p.x + p.y * 0.55) * 1.5 + t * 0.04) - 0.5);
    col += smoothstep(0.44, 0.50, band) * 0.07;
    return col;
}
float smin(float a, float b, float k) {
    float h = clamp(0.5 + 0.5 * (b - a) / k, 0.0, 1.0);
    return mix(b, a, h) - k * h * (1.0 - h);
}
float shape(float2 p) {
    float ang = atan(p.y, p.x);
    float d = length(p) - (1.0 + 0.018 * sin(ang * 3.0 + t * 1.3) + 0.012 * sin(ang * 5.0 - t * 1.7));
    float2 q1 = float2(sin(t * 0.8) * 0.55, 1.28 - 0.42 * sin(t * 0.63));
    float2 q2 = float2(1.18 - 0.35 * sin(t * 0.51 + 1.0), -0.62 + 0.2 * cos(t * 0.7));
    d = smin(d, length(p - q1) - 0.17, 0.30);
    d = smin(d, length(p - q2) - 0.12, 0.26);
    return d;
}
half4 main(float2 xy) {
    float2 w = (xy - ctr) / R;
    float2 p = w / max(intro, 0.02);
    float3 col = field(w) * 0.42;
    float alpha = bga;
    float d = shape(p);
    float halo = 0.32 * exp(-max(d, 0.0) * 3.5);
    col = mix(col, c1, halo * 0.6);
    alpha = max(alpha, halo);
    float inside = smoothstep(2.0 / R, -2.0 / R, d);
    if (inside > 0.0) {
        float2 e = float2(0.01, 0.0);
        float2 n = float2(shape(p + e.xy) - shape(p - e.xy), shape(p + e.yx) - shape(p - e.yx)) / 0.02;
        float edge = pow(1.0 - min(clamp(-d, 0.0, 1.0) / 0.40, 1.0), 2.2);
        float2 off = -n * edge * 0.85;
        float3 g = float3(field(p * 0.9 + off).r, field(p * 0.9 + off * 1.12).g, field(p * 0.9 + off * 1.24).b);
        g = g * 0.80 + 0.05;
        float lv = mix(1.08, -1.08, level * intro) + 0.045 * sin(p.x * 4.0 + t * 2.2) + 0.028 * sin(p.x * 7.0 - t * 3.1);
        float liquid = smoothstep(-0.012, 0.012, p.y - lv);
        float3 lc = mix(c1, c2, clamp(p.y * 0.5 + 0.5, 0.0, 1.0));
        g = mix(g, lc * 0.62 + g * 0.22, liquid * 0.78);
        g += 0.28 * exp(-abs(p.y - lv) * 70.0);
        float2 L = float2(-0.6, -0.8);
        float hi = pow(max(dot(n, L), 0.0), 5.0) * edge;
        float lo = pow(max(dot(n, -L), 0.0), 7.0) * edge;
        g += hi * 0.95 + lo * 0.50 + edge * edge * edge * 0.18;
        float2 s = p - float2(-0.42, -0.52);
        g += 0.16 * exp(-dot(s, s) * 9.0);
        col = mix(col, g, inside);
        alpha = mix(alpha, max(bga, 0.90), inside);
    }
    col = clamp(col, 0.0, 1.0);
    return half4(half3(col * alpha), half(alpha));
}
"""
    }
}

class Plasma : ShaderRenderer(HEAD + SRC) {
    override fun drawFallback(c: Canvas, f: Frame) {
        val r = f.r * f.intro
        glow(c, f.cx, f.cy, r * 2.3f, f.palette.primary, .5f)
        for (i in 0 until 26) {
            val a = rnd(i) * TAU + f.t * (rnd(i, 1) - .5f)
            val d = r * (.25f + .5f * rnd(i, 2))
            glow(c, f.cx + cos(a) * d, f.cy + sin(a + f.t * .3f) * d, r * .55f, if (i % 2 == 0) f.palette.primary else f.palette.tertiary, .32f)
        }
        c.drawCircle(f.cx, f.cy, r, stroke(f.palette.primary, .8f, r * .02f))
    }

    private companion object {
        const val SRC = """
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
        p = p * 2.03 + float2(17.0, 9.2);
        a *= 0.5;
    }
    return v;
}
half4 main(float2 xy) {
    float2 p = (xy - ctr) / (R * max(intro, 0.02));
    float r = length(p);
    float bend = r < 1.0 ? 1.0 / max(sqrt(1.0 - r * r * 0.72), 0.2) : 1.0;
    float2 q = p * bend * 1.5;
    float2 warp = float2(fbm(q + float2(0.0, t * 0.22)), fbm(q + float2(5.2, -t * 0.19)));
    float n = fbm(q * 1.3 + warp * 2.4 + float2(t * 0.12, 0.0));
    float vein = pow(1.0 - abs(n * 2.0 - 1.0), 7.0);
    float core = exp(-r * r * (3.6 - 2.2 * level));
    float3 col = mix(c3 * 0.30, c1, smoothstep(0.32, 0.72, n));
    col = mix(col, c2, smoothstep(0.45, 0.80, warp.x));
    col = col * (0.40 + 0.35 * core) + vein * mix(c1, float3(1.0), 0.45) * 0.75;
    float ball = smoothstep(1.0, 0.985, r);
    float rim = exp(-abs(r - 0.99) * 16.0);
    float halo = exp(-max(r - 1.0, 0.0) * 2.8);
    float flare = 0.5 + 0.5 * fbm(float2(atan(p.y, p.x) * 2.2, t * 0.5));
    float a = max(ball * 0.96, halo * 0.55 * flare);
    col = mix(c1 * 0.9, col, ball) + rim * c1 * 0.55;
    col = clamp(col, 0.0, 1.0);
    a = clamp(a + rim * 0.4, 0.0, 1.0) * intro;
    return half4(half3(col * a), half(a));
}
"""
    }
}
