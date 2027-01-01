package com.hypereffects.app.xposed

import android.app.KeyguardManager
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import com.hypereffects.app.core.RingContext
import com.hypereffects.app.render.RingMotion
import com.hypereffects.app.render.RingStyle

/**
 * A pretend fingerprint button for lock screens that are only a swipe. It exists only while the
 * phone has no PIN, pattern or password (a SIM lock counts as one), and it asks again just before
 * opening, so it can never get past a secured lock.
 */
internal class FakeFinger(
    private val host: HookHost,
    private val press: (Pair<Int, Int>) -> Unit,
    private val release: () -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    private var button: Button? = null
    private var lastTap = 0L

    private fun open(context: Context): Boolean {
        val keyguard = context.getSystemService(KeyguardManager::class.java)
        return keyguard.isKeyguardLocked && !keyguard.isKeyguardSecure && !keyguard.isDeviceSecure
    }

    /** Call on the main thread whenever the lock, the screen or the settings change. */
    fun refresh(context: Context, style: RingStyle) {
        val wanted = style.on("fake") && context.getSystemService(PowerManager::class.java).isInteractive && open(context)
        remove(context)
        if (!wanted) return
        val metrics = context.resources.displayMetrics
        val side = (minOf(metrics.widthPixels, metrics.heightPixels) * RingMotion.REST_RADIUS * 2 * style.percent("fakeArea")).toInt()
        @Suppress("DEPRECATION")
        val screen = android.graphics.Point().also { context.getSystemService(WindowManager::class.java).defaultDisplay.getRealSize(it) }
        val cx = screen.x * style.number("x") / 100
        val cy = screen.y * style.number("y") / 100
        val params = WindowManager.LayoutParams(
            side, side, TYPE_SYSTEM_PANEL,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            x = cx - side / 2
            y = cy - side / 2
            title = "HyperEffectsFakeFinger"
            if (Build.VERSION.SDK_INT >= 30) {
                fitInsetsTypes = 0
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            }
        }
        val view = Button(context, style, cx to cy)
        context.getSystemService(WindowManager::class.java).addView(view, params)
        button = view
    }

    private fun remove(context: Context) {
        val view = button ?: return
        button = null
        view.cancel()
        runCatching { context.getSystemService(WindowManager::class.java).removeView(view) }
    }

    private fun unlock(context: Context, style: RingStyle) {
        if (!open(context)) return
        if (style.on("fakeBuzz")) RingContext.buzz(context, 80, 35)
        remove(context)
        runCatching {
            val global = Class.forName("android.view.WindowManagerGlobal")
            val service = global.getMethod("getWindowManagerService").invoke(null)!!
            val method = service.javaClass.methods.first { it.name == "dismissKeyguard" }
            method.invoke(service, *arrayOfNulls<Any>(method.parameterTypes.size))
        }.onFailure { host.log("Fake finger could not open the lock screen: $it") }
    }

    private inner class Button(context: Context, private val style: RingStyle, private val centre: Pair<Int, Int>) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var flash = false
        private val opened = Runnable {
            flash = style.on("fakeFlash")
            invalidate()
            main.postDelayed({
                release()
                unlock(context, style)
            }, if (flash) 90L else 0L)
        }

        fun cancel() = main.removeCallbacks(opened)

        @Suppress("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    val now = SystemClock.uptimeMillis()
                    if (style.on("fakeDouble") && now - lastTap > 450) {
                        lastTap = now
                        return true
                    }
                    press(centre)
                    main.postDelayed(opened, style.number("fakeHold").toLong())
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    // With no hold time a tap is enough; otherwise letting go early calls it off.
                    if (style.number("fakeHold") > 0) {
                        cancel()
                        release()
                    }
                }
            }
            return true
        }

        override fun onDraw(c: Canvas) {
            val w = width.toFloat()
            if (flash) {
                paint.style = Paint.Style.FILL
                paint.color = Color.argb(200, 255, 255, 255)
                c.drawCircle(w / 2, w / 2, w / 2, paint)
            }
            if (!style.on("fakeIcon")) return
            paint.style = Paint.Style.STROKE
            paint.strokeCap = Paint.Cap.ROUND
            paint.strokeWidth = w * .03f
            paint.color = Color.argb(style.number("fakeAlpha") * 255 / 100, 255, 255, 255)
            // Ridges of a fingerprint: arcs of growing size with gaps.
            for (i in 1..4) {
                val r = w * .065f * i
                c.drawArc(w / 2 - r * .85f, w / 2 - r, w / 2 + r * .85f, w / 2 + r, 150f + i * 12f, 250f - i * 14f, false, paint)
            }
        }
    }

    private companion object {
        const val TYPE_SYSTEM_PANEL = 2024
    }
}
