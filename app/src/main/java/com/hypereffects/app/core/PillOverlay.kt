package com.hypereffects.app.core

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import com.hypereffects.app.render.Palette
import com.hypereffects.app.render.mixColor
import com.hypereffects.app.render.withAlpha
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/** Compact charging pill that floats over the app in use without interrupting it. */
@SuppressLint("StaticFieldLeak") // holds an application-context view for a few seconds
object PillOverlay {
    private var view: PillView? = null

    fun show(context: Context, info: BatteryInfo) {
        hide()
        val wm = context.getSystemService(WindowManager::class.java)
        val d = context.resources.displayMetrics.density
        val v = PillView(context, info)
        val lp = WindowManager.LayoutParams(
            (284 * d).toInt(), (88 * d).toInt(),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = (40 * d).toInt()
            title = "HyperEffects pill"
        }
        try {
            wm.addView(v, lp)
        } catch (e: Exception) {
            AppLog.e("pill", "Couldn't show the pill", e)
            return
        }
        view = v
        v.setOnClickListener { hide() }
        v.animateIn()
        v.postDelayed({ if (view === v) v.animateOut { if (view === v) hide() } }, Prefs.durationSec.coerceIn(2, 8) * 1000L)
    }

    fun hide() {
        val v = view ?: return
        view = null
        runCatching { v.context.getSystemService(WindowManager::class.java).removeViewImmediate(v) }
    }
}

private class PillView(context: Context, private val info: BatteryInfo) : View(context) {
    private val pal = Palette.current(context)
    private val d = resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL) }
    private val bolt = Path().apply { moveTo(.58f, 0f); lineTo(.12f, .58f); lineTo(.46f, .58f); lineTo(.38f, 1f); lineTo(.88f, .4f); lineTo(.52f, .4f); close() }
    private val clip = Path()
    private val liquid = Path()
    private val clock = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1000
        repeatCount = ValueAnimator.INFINITE
        addUpdateListener { invalidate() }
    }
    private var start = 0L
    private var closeAt = 0L

    init {
        contentDescription = "${info.speedLabel}, ${info.level} percent"
    }

    fun animateIn() {
        start = SystemClock.uptimeMillis()
        clock.start()
    }

    fun animateOut(done: () -> Unit) {
        closeAt = SystemClock.uptimeMillis()
        postDelayed(done, 300)
    }

    override fun onDetachedFromWindow() {
        clock.cancel()
        super.onDetachedFromWindow()
    }

    /** How far down the pill is at [t] seconds: drops in, bounces once, and is pulled back up to close. */
    private fun drop(t: Float) = spring(t, 11f, 13f) - closing(t)

    /** How wide it is: a round bead first, then it springs open. */
    private fun open(t: Float) = spring(t - .16f, 8f, 14f) * (1 - closing(t + .08f))

    private fun spring(t: Float, damping: Float, speed: Float) = if (t <= 0) 0f else 1 - exp(-damping * t) * cos(speed * t)

    private fun closing(t: Float): Float {
        if (closeAt == 0L) return 0f
        val k = ((t - (closeAt - start) / 1000f) / .28f).coerceIn(0f, 1f)
        return k * k
    }

    private fun shape(t: Float) {
        val h = 56 * d
        val w = h + (width - 24 * d - h) * open(t).coerceIn(0f, 1.05f)
        val y = 10 * d - (1 - drop(t)) * 84 * d
        clip.rewind()
        clip.addRoundRect((width - w) / 2, y, (width + w) / 2, y + h, h / 2, h / 2, Path.Direction.CW)
    }

    override fun onDraw(c: Canvas) {
        if (start == 0L) return
        val t = (SystemClock.uptimeMillis() - start) / 1000f
        val shutter = Prefs.motionBlur * .10f
        // Motion blur: the pill's last few positions, faint, under the real one.
        if (shutter > 0 && (t < .7f || closeAt > 0)) for (g in 5 downTo 1) {
            shape(t - shutter * g / 5)
            fill.color = pal.v1.withAlpha(.11f)
            c.drawPath(clip, fill)
        }
        shape(t)
        val h = 56 * d
        val o = open(t).coerceIn(0f, 1.05f)
        val w = h + (width - 24 * d - h) * o
        val l = (width - w) / 2
        val y = 10 * d - (1 - drop(t)) * 84 * d
        fill.color = pal.surface
        c.drawPath(clip, fill)
        c.save()
        c.clipPath(clip)

        // Liquid up to the battery level, with a surface that sloshes until it settles.
        val level = l + w * info.level / 100f * (1 - exp(-3.2f * (t - .2f).coerceAtLeast(0f)))
        val slosh = (2.2f + 9 * exp(-1.6f * t)) * d
        liquid.rewind()
        liquid.moveTo(l, y)
        for (i in 0..14) {
            val u = i / 14f
            liquid.lineTo(level + slosh * sin(u * 5.2f + t * 4.6f) + slosh * .4f * sin(u * 11 - t * 7), y + h * u)
        }
        liquid.lineTo(l, y + h)
        liquid.close()
        fill.color = -1
        fill.shader = LinearGradient(l, 0f, l + w, 0f, mixColor(pal.primaryContainer, pal.v1, .15f), mixColor(pal.primaryContainer, pal.v2, .55f), Shader.TileMode.CLAMP)
        c.drawPath(liquid, fill)
        // A band of light crosses it every couple of seconds.
        val s = l - h + (w + 2 * h) * ((t * .55f) % 1.35f)
        fill.shader = LinearGradient(s - h * .7f, y, s + h * .7f, y + h * .5f, intArrayOf(0x00FFFFFF, 0x38FFFFFF, 0x00FFFFFF), null, Shader.TileMode.CLAMP)
        c.drawRect(l, y, l + w, y + h, fill)
        fill.shader = null
        c.restore()
        line.strokeWidth = 1.5f * d
        line.color = pal.v1.withAlpha(.55f)
        c.drawPath(clip, line)

        val beat = 1 + .10f * sin(t * 5.5f)
        val bx = l + h / 2 + 1 * d
        val by = y + h / 2
        fill.color = -1
        fill.shader = RadialGradient(bx, by, 25 * d * beat, pal.v1.withAlpha(.55f), pal.v1.withAlpha(0f), Shader.TileMode.CLAMP)
        c.drawCircle(bx, by, 25 * d * beat, fill)
        fill.shader = null
        c.save()
        c.translate(bx - 12 * d * beat, by - 12 * d * beat)
        c.scale(24 * d * beat, 24 * d * beat)
        fill.color = mixColor(pal.primary, -1, .35f)
        c.drawPath(bolt, fill)
        c.restore()

        // Words follow once there's room for them; the number counts up.
        val a = ((o - .7f) / .3f).coerceIn(0f, 1f)
        text.color = pal.onSurface
        text.alpha = (a * 255).toInt()
        text.textSize = 16 * d
        text.textAlign = Paint.Align.LEFT
        c.drawText(info.speedLabel, l + 54 * d - (1 - a) * 14 * d, by + 6 * d, text)
        text.textAlign = Paint.Align.RIGHT
        val count = (info.level * (1 - (1 - ((t - .25f) / .9f).coerceIn(0f, 1f)).pow(3))).roundToInt()
        c.drawText("$count%", l + w - 22 * d, by + 6 * d, text)
    }
}
