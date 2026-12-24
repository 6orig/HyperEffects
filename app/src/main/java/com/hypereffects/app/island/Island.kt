package com.hypereffects.app.island

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.app.KeyguardManager
import android.text.format.DateFormat
import androidx.compose.runtime.mutableStateOf
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import com.hypereffects.app.MainActivity
import com.hypereffects.app.core.AppLog
import com.hypereffects.app.core.ChargeHandler
import com.hypereffects.app.core.Prefs

fun islandLook() = IslandLook(
    IslandStyles.find(Prefs.islandStyle), Prefs.islandScale, Prefs.islandWidth, Prefs.islandHeight, Prefs.islandAlpha,
    Prefs.islandBounce, Prefs.islandSpeed, Prefs.islandShake, Prefs.islandBlur, Prefs.islandGradient, Prefs.islandHaptic,
    Prefs.islandIdle, Prefs.islandFx, Prefs.islandCharge == "looks",
)

/** Owns the floating window: what is queued, where it sits and what touches do. Main thread only. */
object Island : IslandView.Host {
    private val main = Handler(Looper.getMainLooper())
    private val queue = IslandQueue()
    private var context: Context? = null
    private var view: IslandView? = null
    /** The window that takes touches. */
    private var params: WindowManager.LayoutParams? = null
    /** With accessibility on, the drawing has a window of its own that never changes size, so it can't jump. */
    private var canvas: WindowManager.LayoutParams? = null
    private var touch: View? = null
    private var windowType = 0
    private var open = false
    /** While true a finger drags the island instead of opening it. */
    private val movingState = mutableStateOf(false)
    override var moving: Boolean
        get() = movingState.value
        set(value) {
            movingState.value = value
            if (value) open = false
            main.post { refresh() }
        }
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
        val v = IslandView(host, this, floating = true)
        val lp = WindowManager.LayoutParams(
            1, 1, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT,
        )
        place(lp, "HyperEffects island")
        // Only a trusted overlay may be untouchable and still fully opaque.
        val split = type == WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        val drawing = if (!split) null else WindowManager.LayoutParams().also {
            it.copyFrom(lp)
            place(it, "HyperEffects island drawing")
            it.flags = it.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            it.width = WindowManager.LayoutParams.MATCH_PARENT
            it.height = (420 * host.resources.displayMetrics.density).toInt()
        }
        params = lp
        canvas = drawing
        position(lp)
        drawing?.y = lp.y
        val catcher = if (split) catcher(host, v) else null
        try {
            val wm = host.getSystemService(WindowManager::class.java)
            if (drawing != null && catcher != null) {
                wm.addView(v, drawing)
                wm.addView(catcher, lp)
            } else wm.addView(v, lp)
        } catch (e: Exception) {
            AppLog.e("island", "Couldn't show the island", e)
            runCatching { host.getSystemService(WindowManager::class.java).removeViewImmediate(v) }
            return
        }
        touch = catcher
        view = v
        sources = IslandSources(host.applicationContext).also { it.start() }
        weather = Weather(host.applicationContext).also { it.start() }
        apply()
        IslandListener.rescan()
    }

    private fun place(lp: WindowManager.LayoutParams, name: String) {
        lp.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        lp.title = name
        lp.windowAnimations = 0
        stayStill(lp)
        if (Build.VERSION.SDK_INT >= 30) {
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            lp.fitInsetsTypes = 0
        } else if (Build.VERSION.SDK_INT >= 28) {
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }

    /**
     * Android slides a window to its new place when its size changes. The pill is drawn inside that
     * window, so it was seen leaping sideways and gliding back.
     */
    private fun stayStill(lp: WindowManager.LayoutParams) {
        if (Build.VERSION.SDK_INT >= 34) lp.setCanPlayMoveAnimation(false)
        else runCatching {
            // The same switch before it was public: PRIVATE_FLAG_NO_MOVE_ANIMATION.
            val flags = WindowManager.LayoutParams::class.java.getField("privateFlags")
            flags.setInt(lp, flags.getInt(lp) or 0x40)
        }
    }

    /** An invisible window over the pill that hands its touches to the drawing. */
    @SuppressLint("ClickableViewAccessibility")
    private fun catcher(c: Context, v: IslandView) = View(c).apply {
        val at = IntArray(2)
        setOnTouchListener { _, e ->
            v.getLocationOnScreen(at)
            val copy = MotionEvent.obtain(e)
            copy.setLocation(e.rawX - at[0], e.rawY - at[1])
            v.dispatchTouchEvent(copy)
            copy.recycle()
            true
        }
    }

    fun detach(host: Context? = null) {
        if (host != null && host !== context) return
        val v = view ?: return
        view = null
        sources?.stop()
        weather?.stop()
        main.removeCallbacks(refreshLater)
        main.removeCallbacks(collapse)
        val wm = v.context.getSystemService(WindowManager::class.java)
        touch?.let { runCatching { wm.removeViewImmediate(it) } }
        touch = null
        canvas = null
        runCatching { wm.removeViewImmediate(v) }
        context = null
        open = false
        movingState.value = false
    }

    /** Takes changed settings. */
    fun apply() {
        val v = view ?: return
        params?.let { position(it); update(v, it) }
        v.look = islandLook()
        v.offset = Prefs.islandX
        weather?.settingsChanged()
        refresh()
    }

    private fun position(lp: WindowManager.LayoutParams) {
        val c = context ?: return
        val d = c.resources.displayMetrics.density
        lp.y = below(c) + (Prefs.islandY * d).toInt()
    }

    /** An ordinary overlay is drawn under the status bar, so it has to start below it. */
    private fun below(c: Context): Int {
        if (windowType != WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY) return 0
        val id = c.resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) c.resources.getDimensionPixelSize(id) else (32 * c.resources.displayMetrics.density).toInt()
    }

    fun redraw() = main.post { refresh() }

    /** Nothing private is readable on a locked screen. */
    private fun guarded(e: IslandEvent, locked: Boolean) =
        if (!locked || (e.kind.group != "Notifications" && e.kind.group != "Phone")) e
        else e.copy(title = e.kind.label, text = "Unlock to see it", actions = emptyList(), icon = null, art = null, trailing = "", open = null)

    /** What opening an idle island shows. */
    private fun quick(c: Context) = IslandEvent(
        Kind.HOUR, DateFormat.getTimeFormat(c).format(java.util.Date()), "Nothing happening right now", key = "quick",
        actions = listOf(
            IslandAction("Move", keepOpen = true) { moving = true },
            IslandAction("Settings") { openSettings() },
        ),
    )

    private fun refresh() {
        val v = view ?: return
        val now = SystemClock.elapsedRealtime()
        val locked = v.context.getSystemService(KeyguardManager::class.java).isKeyguardLocked
        val all = queue.all(now).map { guarded(it, locked) }
        val top = all.firstOrNull() ?: if (open) quick(v.context) else null
        v.show(top, all.drop(1), queue.badge, open)
        val landscape = v.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val hidden = (landscape && Prefs.islandHideLandscape) || (top == null && !Prefs.islandIdle)
        v.visibility = if (hidden && !moving) View.GONE else View.VISIBLE
        touch?.visibility = v.visibility
        v.invalidate()
        main.removeCallbacks(refreshLater)
        queue.nextChange(now)?.let { main.postDelayed(refreshLater, it + 20) }
    }

    override fun resize(width: Float, height: Float) {
        val v = view ?: return
        val lp = params ?: return
        val d = v.resources.displayMetrics.density
        val screen = v.resources.displayMetrics.widthPixels
        // A single window needs the whole width to open off centre. The touch window just follows the pill.
        val wide = touch == null && v.offset != 0f && (open || v.morphing)
        val nw = if (wide) screen else (width * d).toInt().coerceAtMost(screen)
        val nx = if (wide) 0 else ((if (touch != null) v.place else v.offset) * d).toInt()
        val nh = (height * d).toInt()
        if (nw == lp.width && nh == lp.height && nx == lp.x) return
        lp.width = nw
        lp.height = nh
        lp.x = nx
        update(v, lp)
    }

    private fun update(v: IslandView, lp: WindowManager.LayoutParams) {
        // Posted, because this can be asked for in the middle of drawing.
        main.post {
            if (view !== v) return@post
            val wm = v.context.getSystemService(WindowManager::class.java)
            val drawing = canvas
            runCatching { wm.updateViewLayout(touch ?: v, lp) }
            if (drawing != null && drawing.y != lp.y) {
                drawing.y = lp.y
                runCatching { wm.updateViewLayout(v, drawing) }
            }
        }
    }

    override fun dragged(dx: Float, dy: Float) {
        val v = view ?: return
        val lp = params ?: return
        val m = v.resources.displayMetrics
        val half = m.widthPixels / 2
        lp.x = (lp.x + dx.toInt()).coerceIn(-half, half)
        lp.y = (lp.y + dy.toInt()).coerceIn(-(40 * m.density).toInt(), m.heightPixels / 2)
        update(v, lp)
        v.offset = lp.x / m.density
    }

    /** A drag saves the new place. A tap without one finishes moving. */
    override fun dropped(moved: Boolean) {
        val v = view ?: return
        val lp = params ?: return
        if (!moved) {
            moving = false
            return
        }
        val d = v.resources.displayMetrics.density
        Prefs.islandX = lp.x / d
        Prefs.islandY = (lp.y - below(v.context)) / d
        // Letting go is the end of it: no extra tap to leave move mode.
        moving = false
    }

    override fun card(action: String) {
        when (action) {
            "hide" -> { open = false; act("dismiss") }
            "full" -> context?.let { open = false; ChargeHandler.preview(it, withSound = false); refresh() }
            "app" -> openSettings()
            else -> { open = false; refresh() }
        }
    }

    override val waitsForDouble get() = Prefs.islandDouble != "none"

    override fun touched() {
        if (open) {
            main.removeCallbacks(collapse)
            main.postDelayed(collapse, 12_000)
        }
    }

    private fun top() = queue.top(SystemClock.elapsedRealtime())

    private fun act(action: String) {
        when (action) {
            "expand" -> {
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
