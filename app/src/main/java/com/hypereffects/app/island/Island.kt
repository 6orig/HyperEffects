package com.hypereffects.app.island

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.WindowManager
import com.hypereffects.app.MainActivity
import com.hypereffects.app.core.AppLog
import com.hypereffects.app.core.Prefs

fun islandLook() = IslandLook(
    IslandStyles.find(Prefs.islandStyle), Prefs.islandScale, Prefs.islandWidth, Prefs.islandHeight, Prefs.islandAlpha,
    Prefs.islandBounce, Prefs.islandSpeed, Prefs.islandShake, Prefs.islandBlur, Prefs.islandGradient, Prefs.islandHaptic,
    Prefs.islandIdle, Prefs.islandFx,
)

/** Owns the floating window: what is queued, where it sits and what touches do. Main thread only. */
object Island : IslandView.Host {
    private val main = Handler(Looper.getMainLooper())
    private val queue = IslandQueue()
    private var context: Context? = null
    private var view: IslandView? = null
    private var params: WindowManager.LayoutParams? = null
    private var windowType = 0
    private var open = false
    private var sources: IslandSources? = null
    private var weather: Weather? = null

    private val refreshLater = Runnable { refresh() }
    private val collapse = Runnable { open = false; refresh() }

    fun post(e: IslandEvent) = main.post {
        if (!Prefs.islandEnabled || e.kind.id in Prefs.islandOff) return@post
        val now = SystemClock.elapsedRealtime()
        if (queue.all(now).none { it.key == e.key }) {
            AppLog.i("island", "Showing: ${e.kind.label}")
            if (e.kind.priority >= 50) view?.nudge()
        }
        queue.post(e, now, Prefs.islandSeconds * 1000L)
        refresh()
    }

    fun remove(key: String) = main.post { queue.remove(key); refresh() }

    /** [host] is the accessibility service when it is on, which lets the island sit over the status bar. */
    fun attach(host: Context, type: Int) {
        if (view != null) {
            if (windowType == type) return
            detach()
        }
        if (!Prefs.islandEnabled) return
        context = host
        windowType = type
        val v = IslandView(host, this)
        val lp = WindowManager.LayoutParams(
            1, 1, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT,
        )
        lp.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        lp.title = "HyperEffects island"
        if (Build.VERSION.SDK_INT >= 30) {
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            lp.fitInsetsTypes = 0
        } else if (Build.VERSION.SDK_INT >= 28) {
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        params = lp
        position(lp)
        try {
            host.getSystemService(WindowManager::class.java).addView(v, lp)
        } catch (e: Exception) {
            AppLog.e("island", "Couldn't show the island", e)
            return
        }
        view = v
        sources = IslandSources(host.applicationContext).also { it.start() }
        weather = Weather(host.applicationContext).also { it.start() }
        apply()
        IslandListener.rescan()
    }

    fun detach(host: Context? = null) {
        if (host != null && host !== context) return
        val v = view ?: return
        view = null
        sources?.stop()
        weather?.stop()
        main.removeCallbacks(refreshLater)
        main.removeCallbacks(collapse)
        runCatching { v.context.getSystemService(WindowManager::class.java).removeViewImmediate(v) }
        context = null
        open = false
    }

    /** Takes changed settings. */
    fun apply() {
        val v = view ?: return
        params?.let { position(it) }
        v.look = islandLook()
        weather?.settingsChanged()
        refresh()
    }

    private fun position(lp: WindowManager.LayoutParams) {
        val c = context ?: return
        val d = c.resources.displayMetrics.density
        // An ordinary overlay is drawn under the status bar, so it has to start below it.
        val below = if (windowType == WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY) {
            val id = c.resources.getIdentifier("status_bar_height", "dimen", "android")
            if (id > 0) c.resources.getDimensionPixelSize(id) else (32 * d).toInt()
        } else 0
        lp.x = (Prefs.islandX * d).toInt()
        lp.y = below + (Prefs.islandY * d).toInt()
    }

    private fun refresh() {
        val v = view ?: return
        val now = SystemClock.elapsedRealtime()
        val all = queue.all(now)
        if (all.isEmpty()) open = false
        v.show(all.firstOrNull(), all.drop(1), queue.badge, open)
        val landscape = v.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        v.visibility = if ((landscape && Prefs.islandHideLandscape) || (all.isEmpty() && !Prefs.islandIdle)) android.view.View.GONE else android.view.View.VISIBLE
        main.removeCallbacks(refreshLater)
        queue.nextChange(now)?.let { main.postDelayed(refreshLater, it + 20) }
    }

    override fun resize(width: Float, height: Float) {
        val v = view ?: return
        val lp = params ?: return
        val d = v.resources.displayMetrics.density
        val nw = (width * d).toInt().coerceAtMost(v.resources.displayMetrics.widthPixels)
        val nh = (height * d).toInt()
        if (nw == lp.width && nh == lp.height) return
        lp.width = nw
        lp.height = nh
        // Posted, because this can be asked for in the middle of drawing.
        main.post { if (view === v) runCatching { v.context.getSystemService(WindowManager::class.java).updateViewLayout(v, lp) } }
    }

    private fun top() = queue.top(SystemClock.elapsedRealtime())

    private fun act(action: String) {
        when (action) {
            "expand" -> {
                if (top() == null) { openSettings(); return }
                open = !open
                queue.seen()
                main.removeCallbacks(collapse)
                if (open) main.postDelayed(collapse, 12_000)
            }
            "open" -> top()?.open?.invoke() ?: openSettings()
            "cycle" -> queue.cycle(SystemClock.elapsedRealtime())
            "dismiss" -> top()?.let { queue.remove(it.key) }
            "settings" -> openSettings()
        }
        refresh()
    }

    private fun openSettings() {
        val c = context ?: return
        open = false
        runCatching {
            c.startActivity(Intent(c, MainActivity::class.java).setAction("com.hypereffects.app.open.ISLAND").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    override fun tapped() = act(Prefs.islandTap)
    override fun doubleTapped() = act(Prefs.islandDouble)
    override fun longPressed() = act(Prefs.islandLong)

    override fun swiped(sideways: Boolean, down: Boolean) {
        when {
            sideways -> act("dismiss")
            down -> { open = false; act("expand") }
            else -> { open = false; refresh() }
        }
    }

    override fun outside() {
        if (open) { open = false; refresh() }
    }
}
