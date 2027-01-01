package com.hypereffects.app.core

import android.content.Context
import android.graphics.Canvas
import android.graphics.PixelFormat
import android.os.Build
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import com.hypereffects.app.render.RingMotion
import com.hypereffects.app.render.RingPainter
import com.hypereffects.app.render.RingStyle
import kotlin.math.ceil

/**
 * A see-through, untouchable window holding the ring. Used by the app (ordinary overlay) and by the
 * SystemUI hook (system window, which also shows over the lock screen). Call on the main thread.
 */
class RingWindow(private val context: Context, private val type: Int, private val windowAlpha: Float) {
    private val manager = context.getSystemService(WindowManager::class.java)
    private var view: Surface? = null

    var style = RingStyle()

    /** Centre of the real sensor in screen pixels, when the hook knows it. */
    var sensor: Pair<Int, Int>? = null

    val motion = RingMotion()

    /** Stay on screen at rest instead of leaving after a press. */
    var keepIdle = false

    /** Press and let go again and again, for placing the ring by hand. */
    var loop = false

    val shown get() = view != null

    /** The style of the press being drawn; automatic colours differ from [style]. */
    var pressStyle: RingStyle? = null

    fun show() {
        view?.let { place(it) }
        if (view != null) {
            view?.invalidate()
            return
        }
        val v = Surface(context)
        manager.addView(v, params())
        view = v
    }

    fun hide() {
        val v = view ?: return
        view = null
        motion.reset()
        runCatching { manager.removeView(v) }
    }

    private fun restPx(): Float {
        val metrics = context.resources.displayMetrics
        return minOf(metrics.widthPixels, metrics.heightPixels) * RingMotion.REST_RADIUS * style.percent("size")
    }

    private fun side(): Int {
        val metrics = context.resources.displayMetrics
        val reach = restPx() * (1f + (RingMotion.MAX_RADIUS - 1f) * maxOf(style.percent("growth"), 1f))
        // Room for the farthest sparks, including a burst, without an absurdly large surface.
        return ceil(reach * 2 * 2.2f).toInt().coerceAtMost(maxOf(metrics.widthPixels, metrics.heightPixels))
    }

    @Suppress("DEPRECATION")
    private fun params(): WindowManager.LayoutParams {
        val side = side()
        val screen = android.graphics.Point().also { manager.defaultDisplay.getRealSize(it) }
        val at = sensor?.takeIf { style.on("follow") }
        val cx = at?.first ?: (screen.x * style.number("x") / 100)
        val cy = at?.second ?: (screen.y * style.number("y") / 100)
        return WindowManager.LayoutParams(
            side, side, type,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            x = cx - side / 2
            y = cy - side / 2
            alpha = windowAlpha
            title = "HyperEffectsRing"
            // Screen coordinates must mean the whole screen, status bar and cutout included.
            if (Build.VERSION.SDK_INT >= 30) {
                fitInsetsTypes = 0
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            }
        }
    }

    private fun place(v: View) {
        runCatching { manager.updateViewLayout(v, params()) }
    }

    private inner class Surface(context: Context) : View(context) {
        private val painter = RingPainter()
        private val born = SystemClock.uptimeMillis()

        override fun onDraw(c: Canvas) {
            val now = SystemClock.uptimeMillis()
            if (loop) {
                val phase = (now - born) % 1800
                if (phase < 900) motion.down(now, style.number("speed")) else motion.up(now)
            }
            val look = pressStyle?.takeIf { motion.pressed || motion.sparkAlpha(now) > 0f } ?: style
            painter.draw(
                c, width / 2f, height / 2f, restPx(), motion.radius(now), motion.sparkAlpha(now),
                motion.releaseProgress(now), (now - born) / 1000f, look, RingContext.label(context, look),
            )
            when {
                loop || motion.pressed || (keepIdle && style.on("breathe")) -> postInvalidateOnAnimation()
                motion.finished(now) -> {
                    motion.reset()
                    if (keepIdle) postInvalidateOnAnimation() else post { if (!motion.pressed) hide() }
                }
                motion.radius(now) != 1f || motion.sparkAlpha(now) > 0f -> postInvalidateOnAnimation()
                // A resting clock or battery figure still has to keep up.
                keepIdle && style.text("inside") != "none" -> postInvalidateDelayed(15_000)
            }
        }
    }
}
