package com.hypereffects.app.core

import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.PixelFormat
import android.graphics.Point
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.view.GestureDetector
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import com.hypereffects.app.MainActivity
import com.hypereffects.app.render.Island
import com.hypereffects.app.render.IslandData
import com.hypereffects.app.render.IslandLife
import com.hypereffects.app.render.IslandPainter
import com.hypereffects.app.render.Palette
import com.hypereffects.app.render.Values
import com.hypereffects.app.render.smooth
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/** The island: a small charging display that floats over the app in use without interrupting it. Main thread only. */
@SuppressLint("StaticFieldLeak") // holds an application-context view while the island is on screen
object IslandOverlay {
    /** Why it shows. A trial comes from the app's own page; a glimpse appears while its position is being set. */
    enum class Why { CHARGE, NEWS, TRIAL, GLIMPSE }

    private val main = Handler(Looper.getMainLooper())
    private var view: IslandView? = null
    val showing get() = view != null

    fun allowed(context: Context) = Settings.canDrawOverlays(context)

    /** Whether a real charging event may bring the island up right now. */
    fun welcome(context: Context): Boolean =
        Prefs.enabled && Prefs.animationsEnabled && allowed(context) && (Prefs.unlockedMode == "pill" || IslandStore.values.b("after_full")) &&
            context.getSystemService(PowerManager::class.java).isInteractive && !context.getSystemService(KeyguardManager::class.java).isKeyguardLocked

    fun show(context: Context, info: BatteryInfo, why: Why = Why.CHARGE, status: String? = null) {
        val app = context.applicationContext
        val v = IslandStore.values
        val sideways = app.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        if (sideways && v.s("landscape") == "hide" && why != Why.TRIAL && why != Why.GLIMPSE) return AppLog.i("island", "Not shown in landscape")
        hide()
        val wait = if (why == Why.CHARGE) (v.f("wait") * 1000).toLong() else 0L
        if (wait == 0L) add(app, info, why, status) else main.postDelayed({ add(app, info, why, status) }, this, wait)
    }

    /** Shows it for a moment where it would be, without getting in the way of the finger. */
    fun glimpse(context: Context, info: BatteryInfo) {
        if (!allowed(context)) return
        val now = view
        if (now != null) now.stayABit() else show(context, info, Why.GLIMPSE)
    }

    private fun add(app: Context, info: BatteryInfo, why: Why, status: String?) {
        val v = IslandView(app, info, why, status)
        try {
            v.attach()
        } catch (e: Exception) {
            AppLog.e("island", "Couldn't show the island", e)
            return
        }
        view = v
    }

    /** Lets it play its closing move. */
    fun leave() {
        main.removeCallbacksAndMessages(this)
        view?.leave()
    }

    fun hide() {
        main.removeCallbacksAndMessages(this)
        view?.let { view = null; it.detach() }
    }

    internal fun gone(v: View) { if (view === v) hide() else (v as IslandView).detach() }
}

@SuppressLint("ViewConstructor")
private class IslandView(context: Context, private var info: BatteryInfo, private val why: IslandOverlay.Why, private val status: String?) : View(context) {
    private val wm = context.getSystemService(WindowManager::class.java)
    private val density = resources.displayMetrics.density
    private val palette = Palette.current(context)
    private val painter = IslandPainter()
    private val born = SystemClock.uptimeMillis()
    private val life = IslandLife(.02f)
    private val power = ArrayList<Float>()
    private val amps = ArrayList<Float>()
    private val volts = ArrayList<Float>()
    private val temps = ArrayList<Float>()
    private val levels = ArrayList<Float>()
    /** Which page of the panel is showing. */
    private var pageAt = 0
    private val made = why == IslandOverlay.Why.TRIAL || why == IslandOverlay.Why.GLIMPSE
    private var seen: Values = IslandStore.values
    private var data: IslandData = read()
    private var attached = false
    private var screenW = 0f
    private var screenH = 0f
    private var bar = 0f

    /** Until when things are still moving, and with that, drawn at full speed. */
    private var busyUntil = 2f

    // Where the finger has put it, until it lets go.
    private var heldX: Float? = null
    private var heldY: Float? = null

    private val lp = WindowManager.LayoutParams(
        1, 1, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.LEFT
        title = "HyperEffects island"
        // Lets it sit next to or around the camera.
        layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= 30) WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS else WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        if (Build.VERSION.SDK_INT >= 30) fitInsetsTypes = 0
        windowAnimations = 0
    }

    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) { if (IslandStore.values.b("go_dark")) IslandOverlay.hide() }
    }

    private fun now() = (SystemClock.uptimeMillis() - born) / 1000f

    private fun read(): IslandData {
        if (made && !info.connected) return IslandStore.sample(info.level)
        val keep = (seen.f("graph_time") / seen.f("every").coerceAtLeast(1f)).toInt().coerceIn(4, 120)
        if (info.watts > 0) { power += info.watts; if (power.size > keep) power.removeAt(0) }
        if (info.amps > 0) { amps += info.amps; if (amps.size > keep) amps.removeAt(0) }
        if (info.volts > 0) { volts += info.volts; if (volts.size > keep) volts.removeAt(0) }
        if (info.tempC > 0) { temps += info.tempC; if (temps.size > keep) temps.removeAt(0) }
        levels += info.level.toFloat(); if (levels.size > keep) levels.removeAt(0)
        return IslandStore.data(info, status, power.toList(), amps.toList(), volts.toList(), temps.toList(), levels.toList())
    }

    // ---- The window

    fun attach() {
        measureScreen()
        look()
        if (seen.b("card_first")) { life.card.go(1f, now()); busy() }
        fit(false)
        if (why == IslandOverlay.Why.CHARGE && seen.b("expand_auto") && seen.s("expand") != "none") openPanel()
        wm.addView(this, lp)
        attached = true
        context.registerReceiver(screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF))
        contentDescription = "Charging island, ${data.status}, ${data.level} percent"
        if (life.card.to == 1f && closeAfter() > 0) postDelayed(closeCard, closeAfter()) else arm()
        postDelayed(tick, (seen.f("every") * 1000).toLong())
        postDelayed(pageTick, (seen.f("expand_page_time") * 1000).toLong().coerceAtLeast(500))
        postDelayed(settle, 1600)
    }

    fun detach() {
        if (!attached) return
        attached = false
        removeCallbacks(tick)
        removeCallbacks(pageTick)
        removeCallbacks(end)
        removeCallbacks(closeCard)
        removeCallbacks(settle)
        runCatching { context.unregisterReceiver(screenOff) }
        runCatching { wm.removeViewImmediate(this) }
    }

    @Suppress("DEPRECATION")
    private fun measureScreen() {
        val p = Point().also { wm.defaultDisplay.getRealSize(it) }
        screenW = p.x.toFloat()
        screenH = p.y.toFloat()
        // What the bar really takes right now, which also fits landscape and a changed display size.
        val inset = if (Build.VERSION.SDK_INT >= 30) runCatching { wm.maximumWindowMetrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top }.getOrNull() else null
        if (inset != null) { bar = inset.toFloat(); return }
        @SuppressLint("InternalInsetResource", "DiscouragedApi")
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        bar = if (id != 0) resources.getDimensionPixelSize(id).toFloat() else 28 * density
    }

    /** Settings of the window itself, rather than of what is drawn in it. */
    private fun look() {
        val v = seen
        val through = v.b("through") || why == IslandOverlay.Why.GLIMPSE
        lp.flags = if (through) lp.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE else lp.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        // Android only passes touches through windows that are at least a fifth see-through.
        lp.alpha = if (through && Build.VERSION.SDK_INT >= 31) .8f else 1f
    }

    /** Darkens and blurs the screen behind, in eight steps so it eases in and out. */
    private fun behind(t: Float): Boolean {
        val out = if (life.leavingAt < 0) 0f else ((t - life.leavingAt) / IslandPainter.leaveTime(seen)).coerceIn(0f, 1f)
        val step = (8 * smooth(0f, .35f, t - life.shownAt) * (1 - out)).roundToInt() / 8f
        val panel = life.card.to > .5f && seen.s("expand") != "none"
        val dim = (if (panel) seen.f("expand_dim") else seen.f("dim")) * step
        val blur = if (Build.VERSION.SDK_INT >= 31) ((if (panel) seen.f("expand_blur") else seen.f("blur_behind")) * 110 * step).roundToInt() else 0
        if (lp.dimAmount == dim && (Build.VERSION.SDK_INT < 31 || lp.blurBehindRadius == blur)) return false
        lp.dimAmount = dim
        lp.flags = if (dim > 0) lp.flags or WindowManager.LayoutParams.FLAG_DIM_BEHIND else lp.flags and WindowManager.LayoutParams.FLAG_DIM_BEHIND.inv()
        if (Build.VERSION.SDK_INT >= 31) {
            lp.blurBehindRadius = blur
            lp.flags = if (blur > 0) lp.flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND else lp.flags and WindowManager.LayoutParams.FLAG_BLUR_BEHIND.inv()
        }
        return true
    }

    private fun setting(key: String): Float {
        val sideways = screenW > screenH && seen.s("landscape") == "top"
        return if (key == Island.X) heldX ?: if (sideways) 0f else seen.f(key) else heldY ?: if (sideways) -500f else seen.f(key)
    }

    private fun side() = seen.f("edge") * density
    private fun above() = (if (seen.b("below_bar")) bar else 0f) + if (seen.s("shape") == "notch") 0f else side()

    /** Where the middle of the island goes on the screen when it is this big. */
    private fun place(w: Float, h: Float): Pair<Float, Float> {
        val x = Island.spot(setting(Island.X), w, side(), screenW - side(), seen.b("hang"))
        val y = Island.spot(setting(Island.Y), h, above(), screenH - side(), seen.b("hang"))
        val c = life.card.to
        if (c <= 0f || seen.s("expand") == "none") return x to y
        val sh = panelShift()
        return x + sh.first * c to y + sh.second * c
    }

    /** Where the panel sits in relation to the island, so it can grow away from the edge. */
    private fun panelShift(): Pair<Float, Float> {
        val gap = seen.f("expand_gap") * density
        val iw = painter.restW
        val ih = painter.restH
        val pw = painter.cardW
        val ph = painter.cardH
        return when (seen.s("expand_dir")) {
            "up" -> 0f to -(ih / 2 + gap + ph / 2)
            "down" -> 0f to (ih / 2 + gap + ph / 2)
            "left" -> -(iw / 2 + gap + pw / 2) to 0f
            "right" -> (iw / 2 + gap + pw / 2) to 0f
            "away" -> {
                val x = if (setting(Island.X) > 40f) -1f else if (setting(Island.X) < -40f) 1f else 0f
                val y = if (setting(Island.Y) > 40f) -1f else if (setting(Island.Y) < -40f) 1f else 0f
                x * (iw / 2 + gap + pw / 2) to y * (ih / 2 + gap + ph / 2)
            }
            else -> 0f to 0f
        }
    }

    /** Makes the window just large enough: for every form the island is changing between, or once [settled], for the one it has. */
    private fun fit(settled: Boolean) {
        painter.measure(seen, data, density)
        val forms = ArrayList<Pair<Float, Float>>()
        val rest = painter.restW to painter.restH
        if (!settled || life.card.to < 1 && life.bead.to < 1) forms += rest
        if (life.card.to == 1f || !settled && seen.b("card_first")) forms += painter.cardW to painter.cardH
        if (!settled && growing) forms += painter.cardW to painter.cardH
        if (life.bead.to == 1f || !settled) forms += painter.beadD to painter.beadD
        var l = Float.MAX_VALUE
        var t = Float.MAX_VALUE
        var r = -Float.MAX_VALUE
        var b = -Float.MAX_VALUE
        val a = Math.toRadians(seen.f("tilt").toDouble())
        for ((w, h) in forms) {
            val (x, y) = place(w, h)
            val hw = (abs(cos(a)) * w + abs(sin(a)) * h).toFloat() / 2
            val hh = (abs(sin(a)) * w + abs(cos(a)) * h).toFloat() / 2
            l = minOf(l, x - hw); t = minOf(t, y - hh); r = maxOf(r, x + hw); b = maxOf(b, y + hh)
        }
        val m = IslandPainter.MARGIN * density * max(1f, seen.f("size"))
        val x = floor(l - m).toInt()
        val y = floor(t - m).toInt()
        val w = ceil(r + m).toInt() - x
        val h = ceil(b + m).toInt() - y
        if (lp.x == x && lp.y == y && lp.width == w && lp.height == h) return
        lp.x = x; lp.y = y; lp.width = w; lp.height = h
        push()
    }

    private fun push() { if (attached) runCatching { wm.updateViewLayout(this, lp) } }

    /** True while it changes to or from the card, so the window has room for it. */
    private var growing = false

    private val settle = Runnable { growing = false; fit(true) }

    private fun busy() {
        busyUntil = now() + 1.6f
        removeCallbacks(settle)
        postDelayed(settle, 1200)
        fit(false)
        invalidate()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        measureScreen()
        if (screenW > screenH && seen.s("landscape") == "hide" && !made) IslandOverlay.hide() else fit(true)
    }

    // ---- Its life

    private val tick: Runnable = object : Runnable {
        override fun run() {
            if (!attached) return
            if (status == null) {
                info = BatteryInfo.read(context)
                if (seen.b("go_full") && why == IslandOverlay.Why.CHARGE && (info.full || info.level >= 100)) return leave()
            }
            if (seen.b("int_live") || life.card.to < 1f) data = read()
            if (!info.connected && why == IslandOverlay.Why.CHARGE && seen.b("int_close_on_unplug")) closePanel()
            postDelayed(this, (seen.f("every") * 1000).toLong())
        }
    }

    private val end = Runnable {
        val stays = why == IslandOverlay.Why.CHARGE || why == IslandOverlay.Why.TRIAL
        if (stays && seen.b("shrink") && life.bead.to < 1) { life.bead.go(1f, now()); busy(); if (why == IslandOverlay.Why.TRIAL) arm() } else leave()
    }

    /** Starts the time it stays over again. */
    private fun arm() {
        removeCallbacks(end)
        if (why == IslandOverlay.Why.CHARGE && (life.bead.to == 1f || seen.b("keep") && !seen.b("shrink"))) return
        val stay = when (why) {
            IslandOverlay.Why.NEWS -> seen.f("stay").coerceAtMost(5f)
            IslandOverlay.Why.GLIMPSE -> 2.4f
            else -> seen.f("stay")
        }
        postDelayed(end, (stay * 1000).toLong())
    }

    fun stayABit() = arm()

    fun leave() {
        if (life.leavingAt >= 0) return
        removeCallbacks(end)
        life.leavingAt = now()
        busyUntil = now() + 5
        invalidate()
        postDelayed({ IslandOverlay.gone(this) }, (IslandPainter.leaveTime(seen) * 1000).toLong() + 20)
    }

    private val closeCard: Runnable = Runnable {
        if (heldX != null && seen.b("expand_hold")) postDelayed(closeCard, 400)
        else if (seen.b("int_keep_open")) postDelayed(closeCard, 1000)
        else card(false)
    }

    /** How long the panel stays open by itself; 0 means it never closes alone. */
    private fun closeAfter(): Long {
        val s = if (seen.s("expand") != "none") seen.f("expand_close_after") else seen.f("card_close")
        return (s * 1000).toLong()
    }

    private fun card(open: Boolean) {
        growing = true
        life.bead.go(0f, now())
        life.card.go(if (open) 1f else 0f, now())
        busy()
        removeCallbacks(closeCard)
        if (open) { removeCallbacks(end); val after = closeAfter(); if (after > 0) postDelayed(closeCard, after) } else arm()
    }

    /** Opens the panel, which is what a tap on the island does. */
    private fun openPanel() {
        if (seen.s("expand") == "none") { card(true); return }
        growing = true
        life.bead.go(0f, now())
        life.card.go(1f, now())
        life.page.go(0f, now())
        busy()
        removeCallbacks(end)
        removeCallbacks(closeCard)
        val after = closeAfter()
        if (after > 0) postDelayed(closeCard, after)
        if (seen.b("expand_haptics")) buzz(HapticFeedbackConstants.CONFIRM)
        if (seen.b("int_read_aloud")) runCatching { SoundPlayer.speak(context, "${data.level} percent") }
    }

    private fun closePanel() {
        growing = true
        life.card.go(0f, now())
        busy()
        arm()
    }

    /** Turns to another page of the panel. */
    private fun page(p: Int, quiet: Boolean = false) {
        val pages = seen.f("expand_pages").toInt().coerceIn(1, 4)
        pageAt = ((p % pages) + pages) % pages
        life.page.go(pageAt.toFloat(), now())
        if (!quiet) buzz(HapticFeedbackConstants.CLOCK_TICK)
        invalidate()
    }

    /** Turns the pages by themselves, for as long as the panel is open. */
    private val pageTick: Runnable = object : Runnable {
        override fun run() {
            if (!attached) return
            if (life.card.to == 1f && seen.s("expand_page_by") == "time" && seen.f("expand_pages") > 1) page(pageAt + 1, true)
            postDelayed(this, (seen.f("expand_page_time") * 1000).toLong().coerceAtLeast(500))
        }
    }

    private fun refresh() {
        info = BatteryInfo.read(context)
        data = read()
        invalidate()
    }

    private val at = IntArray(2)

    override fun onDraw(c: Canvas) {
        val v = IslandStore.values
        val t = now()
        if (v !== seen) {
            seen = v
            // Being changed right now: follow, and stay a while longer.
            post { look(); fit(life.leavingAt < 0 && t > busyUntil); push(); if (made) arm() }
        }
        if (behind(t)) post { push() }
        getLocationOnScreen(at)
        painter.draw(c, v, palette, data, life, t, density) { w, h -> place(w, h).let { (x, y) -> x - at[0] to y - at[1] } }
        // Thirty frames a second are plenty once it has settled, which matters when it stays for hours.
        if (t < busyUntil || heldX != null || !Prefs.limitFps && t < 30) postInvalidateOnAnimation() else postInvalidateDelayed(33)
    }

    // ---- Touch

    private fun buzz(kind: Int = HapticFeedbackConstants.VIRTUAL_KEY) { if (seen.b("buzz") || seen.b("int_buzz")) performHapticFeedback(kind) }

    private fun act(what: String) {
        if (what == "none") return
        buzz()
        when (what) {
            "card", "expand" -> if (life.card.to < 1f) openPanel() else closePanel()
            "hide" -> leave()
            "bead" -> { growing = life.card.to == 1f; life.card.go(0f, now()); life.bead.go(1f, now()); busy(); arm() }
            "close" -> closePanel()
            "next" -> page(pageAt + 1)
            "page1" -> page(0)
            "page2" -> page(1)
            "page3" -> page(2)
            "page4" -> page(3)
            "refresh" -> refresh()
            "sound" -> runCatching { SoundPlayer.play(context, Prefs.soundConnect) }
            "preview", "full" -> { leave(); ChargeHandler.preview(context, withSound = false) }
            "app" -> { leave(); runCatching { context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
            "row1", "row2", "row3", "row4", "row5", "row6" -> {
                val w = seen.s("int_tap_reading")
                if (w != "none") act(w)
            }
        }
    }

    /** Whether the finger is on the island itself, not on the empty space around it. */
    private fun hits(e: MotionEvent): Boolean {
        val (x, y) = place(painter.nowW, painter.nowH)
        return abs(e.rawX - x) < painter.nowW / 2 + 6 * density && abs(e.rawY - y) < painter.nowH / 2 + 6 * density
    }

    private val gestures = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true

        private fun tap(e: MotionEvent) {
            if (life.bead.to == 1f) { buzz(); if (seen.b("expand_open_from_bead")) openPanel() else closePanel(); return }
            val (x, y) = place(painter.nowW, painter.nowH)
            if (life.card.to == 1f) {
                val hit = painter.buttons.firstOrNull { (_, r) -> e.rawX - x in r[0]..r[2] && e.rawY - y in r[1]..r[3] }
                if (hit != null) { act(hit.first); return }
                if (seen.b("expand_lock")) return
                val what = seen.s("int_tap")
                if (what != "none") act(what)
                if (what == "collapse" || what == "none" && seen.b("expand_tap_again")) closePanel()
                return
            }
            act(seen.s("tap"))
        }

        // Waiting to see whether a second tap follows would make every tap feel slow, so only do it when it matters.
        override fun onSingleTapUp(e: MotionEvent): Boolean { if (seen.s("double") == "none") tap(e); return true }
        override fun onSingleTapConfirmed(e: MotionEvent): Boolean { if (seen.s("double") != "none") tap(e); return true }
        override fun onDoubleTap(e: MotionEvent): Boolean { if (seen.s("double") != "none") act(seen.s("double")); return true }
        override fun onLongPress(e: MotionEvent) { if (heldX == null) act(seen.s("hold")) }
    })

    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var speed: VelocityTracker? = null
    private var downX = 0f
    private var downY = 0f
    private var fromX = 0f
    private var fromY = 0f
    private var snapped = false

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (life.leavingAt >= 0) return false
        if (e.actionMasked == MotionEvent.ACTION_DOWN && !hits(e)) {
            if (life.card.to == 1f && seen.b("expand_tap_out")) closePanel()
            return false
        }
        gestures.onTouchEvent(e)
        // The window moves with the finger, so only positions on the screen say how fast it goes.
        val onScreen = MotionEvent.obtain(e).apply { setLocation(e.rawX, e.rawY) }
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                speed = VelocityTracker.obtain()
                downX = e.rawX
                downY = e.rawY
                val (x, y) = place(painter.nowW, painter.nowH)
                fromX = x
                fromY = y
            }
            MotionEvent.ACTION_MOVE -> if (seen.b("drag") && (heldX != null || hypot(e.rawX - downX, e.rawY - downY) > slop)) {
                removeCallbacks(end)
                var x = Island.setting(fromX + e.rawX - downX, painter.nowW, side(), screenW - side(), seen.b("hang"))
                var y = Island.setting(fromY + e.rawY - downY, painter.nowH, above(), screenH - side(), seen.b("hang"))
                val snap = seen.b("snap")
                if (snap && abs(x) < 34) x = 0f
                if (snap && abs(y) < 16) y = 0f
                val on = snap && (x == 0f || y == 0f)
                if (on && !snapped) buzz(HapticFeedbackConstants.CLOCK_TICK)
                snapped = on
                heldX = x
                heldY = y
                fit(true)
                invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                speed?.addMovement(onScreen)
                speed?.computeCurrentVelocity(1000)
                val up = -(speed?.yVelocity ?: 0f)
                speed?.recycle()
                speed = null
                val x = heldX
                val y = heldY
                val flick = e.actionMasked == MotionEvent.ACTION_UP && seen.b("swipe") && up > 900 * density && downY - e.rawY in slop.toFloat()..150 * density
                val pull = e.actionMasked == MotionEvent.ACTION_UP && life.card.to == 1f && seen.b("int_pull") && e.rawY - downY > 140 * density
                val side = -(speed?.xVelocity ?: 0f)
                heldX = null
                heldY = null
                if (life.card.to == 1f && seen.b("int_swipe") && abs(side) > 600 * density && abs(e.rawX - downX) > 90 * density) page(if (side > 0) pageAt + 1 else pageAt - 1)
                if (pull) { buzz(); refresh() }
                if (flick) { buzz(); if (life.card.to == 1f && seen.b("expand_swipe")) closePanel() else leave() }
                else if (x != null && y != null) {
                    IslandStore.values = IslandStore.values.with(Island.X, x).with(Island.Y, y)
                    busy()
                    if (life.card.to < 1) arm()
                }
            }
        }
        speed?.addMovement(onScreen)
        onScreen.recycle()
        return true
    }
}
