package com.hypereffects.app.core

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.OvershootInterpolator
import com.hypereffects.app.render.Palette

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
            (264 * d).toInt(), (76 * d).toInt(),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = (44 * d).toInt()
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
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL) }
    private val bolt = Path().apply { moveTo(.58f, 0f); lineTo(.12f, .58f); lineTo(.46f, .58f); lineTo(.38f, 1f); lineTo(.88f, .4f); lineTo(.52f, .4f); close() }
    private val clip = Path()
    private var open = 0f

    init {
        contentDescription = "${info.speedLabel}, ${info.level} percent"
    }

    fun animateIn() = run(0f, 1f, 520) {}
    fun animateOut(done: () -> Unit) = run(1f, 0f, 240, done)

    private fun run(from: Float, to: Float, ms: Long, done: () -> Unit) {
        ValueAnimator.ofFloat(from, to).apply {
            duration = ms
            if (to > from) interpolator = OvershootInterpolator(1.1f)
            addUpdateListener { open = it.animatedValue as Float; invalidate() }
            start()
        }
        postDelayed(done, ms)
    }

    override fun onDraw(c: Canvas) {
        val h = 56 * d
        val w = (h + (width - 16 * d - h) * open.coerceIn(0f, 1.04f))
        val l = (width - w) / 2
        val t = 8 * d - (1 - open.coerceAtMost(1f)) * 70 * d
        clip.rewind()
        clip.addRoundRect(l, t, l + w, t + h, h / 2, h / 2, Path.Direction.CW)
        fill.color = pal.surface
        c.drawPath(clip, fill)
        c.save()
        c.clipPath(clip)
        fill.color = pal.primaryContainer
        c.drawRect(l, t, l + w * info.level / 100f * open.coerceAtMost(1f), t + h, fill)
        c.restore()
        c.save()
        c.translate(l + 18 * d, t + 16 * d)
        c.scale(24 * d, 24 * d)
        fill.color = pal.primary
        c.drawPath(bolt, fill)
        c.restore()
        val a = ((open - .6f) / .4f).coerceIn(0f, 1f)
        text.color = pal.onSurface
        text.alpha = (a * 255).toInt()
        text.textSize = 16 * d
        text.textAlign = Paint.Align.LEFT
        c.drawText(info.speedLabel, l + 52 * d, t + h / 2 + 6 * d, text)
        text.textAlign = Paint.Align.RIGHT
        c.drawText("${info.level}%", l + w - 22 * d, t + h / 2 + 6 * d, text)
    }
}
