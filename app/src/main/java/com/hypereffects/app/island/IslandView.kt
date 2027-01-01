package com.hypereffects.app.island

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.os.SystemClock
import android.text.TextPaint
import android.text.TextUtils
import android.view.GestureDetector
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import com.hypereffects.app.core.BatteryInfo
import com.hypereffects.app.core.IslandStore
import com.hypereffects.app.render.IslandData
import com.hypereffects.app.render.IslandLife
import com.hypereffects.app.render.IslandPainter
import com.hypereffects.app.render.Palette
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** How the island looks and feels, copied from the settings. */
data class IslandLook(
    val style: IslandStyle = IslandStyles.find(""),
    val scale: Float = 1f,
    val widthScale: Float = 1f,
    val heightScale: Float = 1f,
    val alpha: Float = 1f,
    val bounce: Float = .72f,
    val speed: Float = 1f,
    val shake: Boolean = false,
    val blur: Boolean = true,
    val gradient: Boolean = true,
    val haptic: Boolean = true,
    val showIdle: Boolean = true,
    val fx: String = "waves:lime",
    /** Charging is drawn with the designer's looks rather than the animated presets. */
    val designed: Boolean = true,
)

/** Draws the island and turns touches into gestures. The host decides where it sits. */
@SuppressLint("ViewConstructor")
class IslandView(context: Context, private val host: Host, private val floating: Boolean = false) : View(context) {
    interface Host {
        fun tapped()
        fun doubleTapped()
        fun longPressed()
        fun swiped(sideways: Boolean, down: Boolean)
        fun outside()
        fun touched() = Unit
        /** A button on the charging card. */
        fun card(action: String) = Unit
        val waitsForDouble: Boolean get() = true
        val moving: Boolean get() = false
        /** A finger moved the island by this many pixels. */
        fun dragged(dx: Float, dy: Float) = Unit
        fun dropped(moved: Boolean) = Unit
        /** The space the island needs has changed. In dp. */
        fun resize(width: Float, height: Float)
    }

    var look = IslandLook()
        set(value) {
            field = value
            retarget()
        }
    private var event: IslandEvent? = null
    private var others: List<IslandEvent> = emptyList()
    private var badge = 0
    var expanded = false
        private set

    private val d = resources.displayMetrics.density
    private val w = Spring(look.style.shape.width)
    private val h = Spring(look.style.shape.height)
    private val content = Spring(1f)
    /** Sideways place of the island's middle, in dp from the middle of the screen. */
    private val shift = Spring(0f, 420f, 1f)
    private val at = IntArray(2)
    var offset = 0f
        set(value) {
            if (field == value) return
            field = value
            shift.value = value
            shift.target = value
            retarget()
        }
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var dragging = false

    /** An open island slides in only as far as it must to stay on the screen. */
    private fun shiftFor(width: Float): Float {
        if (!expanded) return offset
        val room = max(0f, (resources.displayMetrics.widthPixels / d - width) / 2 - 4)
        return offset.coerceIn(-room, room)
    }
    private var lastFrame = 0L
    private var shakeAt = -10_000L
    private val born = SystemClock.uptimeMillis()
    private var blurred = false

    // While charging, the designer's looks draw the pill and its card.
    private val painter = IslandPainter()
    private var life = IslandLife(0f)
    private var reading: IslandData? = null
    private var readAt = 0L
    private val cardButtons = mutableListOf<Pair<RectF, String>>()
    private val palette by lazy { Palette.current(context) }

    private fun designed(e: IslandEvent?) = e != null && look.designed &&
        (e.kind == Kind.CHARGING || e.kind == Kind.FAST_CHARGING || e.kind == Kind.SLOW_CHARGING || e.kind == Kind.FULL)

    private fun seconds() = (SystemClock.uptimeMillis() - born) / 1000f

    private fun data(e: IslandEvent): IslandData {
        val now = SystemClock.uptimeMillis()
        reading?.let { if (now - readAt < 2000) return it }
        val info = BatteryInfo.read(context)
        val level = e.level?.let { (it * 100).toInt() } ?: info.level
        readAt = now
        return (if (info.connected) IslandStore.data(info) else IslandStore.sample(level)).also { reading = it }
    }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val fxPath = Path()
    private val body = RectF()
    private val buttons = mutableListOf<Pair<RectF, IslandAction>>()

    fun show(top: IslandEvent?, rest: List<IslandEvent>, unseen: Int, open: Boolean) {
        val changed = top?.key != event?.key || open != expanded
        if (top?.key != event?.key) {
            life = IslandLife(seconds())
            reading = null
        }
        life.card.go(if (open && top != null) 1f else 0f, seconds())
        event = top
        others = rest
        badge = unseen
        expanded = open && top != null
        if (changed) {
            content.value = 0f
            content.velocity = 0f
        }
        content.target = 1f
        contentDescription = top?.let { "Island: ${it.title}. ${it.text}" } ?: "Island"
        retarget()
    }

    /** The size the island is heading for, in dp. */
    private fun wanted(): Pair<Float, Float> {
        val s = look.style.shape
        val bw = s.width * look.widthScale * look.scale
        val bh = s.height * look.heightScale * look.scale
        val e = event ?: return bw to bh
        val screen = resources.displayMetrics.widthPixels / d
        if (designed(e)) {
            painter.measure(IslandStore.values, data(e), d)
            val wide = if (expanded) painter.cardW else painter.restW
            val tall = if (expanded) painter.cardH else painter.restH
            return wide / d + IslandPainter.MARGIN to tall / d + IslandPainter.MARGIN
        }
        if (!expanded) {
            // A notch keeps its middle for the camera and grows a wing on each side.
            val wing = if (e.time != null) 62f else 46f
            return min(screen - 16, max(bw, 96f) + wing * 2 * look.scale) to bh
        }
        val tall = when (e.kind) {
            Kind.CHARGING, Kind.FAST_CHARGING, Kind.SLOW_CHARGING, Kind.FULL -> 228f
            Kind.RAIN -> 250f
            Kind.MUSIC -> 196f
            Kind.TIMER, Kind.STOPWATCH -> 176f
            else -> if (e.actions.isEmpty()) 104f else 156f
        }
        // Everything starts below the resting pill, so the camera never covers it.
        return min(screen - 16, 380f) to tall + max(0f, bh - 16)
    }

    /** Where the middle is heading, in dp from the middle of the screen. */
    val place get() = shift.target
    private val seekBar = RectF()
    private var scrub: Float? = null
    private var pressed: IslandAction? = null
    private var pressedAt = PointF()

    val morphing get() = !w.settled || !h.settled || !shift.settled || w.target != w.value || h.target != h.value

    private fun retarget() {
        val (tw, th) = wanted()
        for (s in listOf(w, h)) {
            s.ratio = look.bounce
            s.stiffness = 420f * look.speed * look.speed
        }
        content.stiffness = 260f * look.speed
        content.ratio = 1f
        w.target = tw
        h.target = th
        shift.target = shiftFor(tw)
        // Room for both ends of the movement, the overshoot and the side bubbles.
        val bubbles = if (!expanded && others.isNotEmpty()) 2 * 44f * min(others.size, 2) else 0f
        host.resize(max(w.value, tw) * 1.1f + 12 + bubbles, max(h.value, th) * 1.1f + look.style.shape.top + 16)
        lastFrame = 0
        invalidate()
    }

    /** A tiny shake and a flash of blur: the answer to every touch. */
    fun nudge() {
        if (look.haptic) performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        if (look.shake) {
            shakeAt = SystemClock.uptimeMillis()
            h.velocity -= 90f
            w.velocity += 120f
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val now = SystemClock.uptimeMillis()
        val dt = if (lastFrame == 0L) .016f else (now - lastFrame) / 1000f
        lastFrame = now
        val moving = !w.settled || !h.settled || !content.settled || !shift.settled
        w.step(dt)
        h.step(dt)
        content.step(dt)
        shift.step(dt)
        if (moving && w.settled && h.settled && shift.settled) host.resize(w.value * 1.1f + 12 + bubbleRoom(), h.value * 1.1f + look.style.shape.top + 16)

        val since = (now - shakeAt) / 1000f
        val shaking = since < .35f
        val dx = if (shaking && look.shake) sin(since * 70f) * 2.6f * exp(-since * 11f) * d else 0f
        motionBlur(since)

        val shape = look.style.shape
        val width = w.value * d
        val height = h.value * d
        val top = if (shape.style == CutStyle.NOTCH) 0f else shape.top * d
        // Placed by screen position, so it stays put while its window changes size.
        val middle = if (floating) {
            getLocationOnScreen(at)
            resources.displayMetrics.widthPixels / 2f + shift.value * d - at[0]
        } else this.width / 2f
        body.set(middle - width / 2 + dx, top, middle + width / 2 + dx, top + height)
        buttons.clear()
        cardButtons.clear()
        seekBar.setEmpty()
        val e = event
        if (e == null && !look.showIdle) return
        if (e != null && designed(e) && !host.moving) {
            drawDesigned(canvas, e, middle + dx, top)
            return
        }

        outline(shape.style, body)
        paint.style = Paint.Style.FILL
        paint.shader = null
        paint.color = if (look.style.finish == Finish.GLASS) 0xD9101014.toInt() else 0xFF000000.toInt()
        paint.alpha = ((paint.color ushr 24) * look.alpha).toInt()
        canvas.drawPath(path, paint)
        if (e != null && look.gradient && (e.kind == Kind.MUSIC || expanded)) {
            // Black above, a little of the thing's own colour along the bottom edge.
            val strength = if (e.kind == Kind.MUSIC) 0xB0 else 0x50
            paint.shader = LinearGradient(
                0f, body.top, 0f, body.bottom, intArrayOf(0, 0, (e.accent and 0xFFFFFF) or (strength shl 24)),
                floatArrayOf(0f, if (expanded) .68f else .45f, 1f), Shader.TileMode.CLAMP,
            )
            paint.alpha = (255 * look.alpha).toInt()
            canvas.drawPath(path, paint)
            paint.shader = null
        }
        rim(canvas, e)

        if (host.moving) {
            paint.shader = null
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 2 * d
            paint.color = 0xFF30D158.toInt()
            canvas.drawPath(path, paint)
            Glyphs.draw(canvas, Glyph.ARROW, body.centerX(), body.centerY(), 16 * d, 0xFF30D158.toInt())
        }

        if (e != null && !host.moving) {
            canvas.save()
            canvas.clipPath(path)
            val a = content.value.coerceIn(0f, 1f) * look.alpha
            canvas.scale(.92f + .08f * a, .92f + .08f * a, body.centerX(), body.centerY())
            if (expanded) drawExpanded(canvas, e, a, now) else drawCompact(canvas, e, a, now)
            canvas.restore()
            if (!expanded) bubbles(canvas, e)
        }

        val alive = e != null && (e.playing || (expanded && e.kind.group == "Power") || (expanded && e.kind == Kind.RAIN) || look.style.finish == Finish.GLOW)
        when {
            !w.settled || !h.settled || !content.settled || !shift.settled || shaking || alive -> postInvalidateOnAnimation()
            e?.time != null && e.time.frozenMs == null -> postInvalidateDelayed(250)
        }
    }

    private fun drawDesigned(canvas: Canvas, e: IslandEvent, middle: Float, top: Float) {
        val values = IslandStore.values
        val data = data(e)
        val t = seconds()
        painter.measure(values, data, d)
        var cy = 0f
        painter.draw(canvas, values, palette, data, life, t, d) { _, h ->
            cy = top + h / 2
            middle to cy
        }
        body.set(middle - painter.nowW / 2, top, middle + painter.nowW / 2, top + painter.nowH)
        if (expanded) painter.buttons.forEach { (name, r) -> cardButtons += RectF(middle + r[0], cy + r[1], middle + r[2], cy + r[3]) to name }
        if (t - life.shownAt < 2f || !w.settled || !h.settled || !shift.settled) postInvalidateOnAnimation() else postInvalidateDelayed(33)
    }

    private fun bubbleRoom() = if (!expanded && others.isNotEmpty()) 2 * 44f * min(others.size, 2) else 0f

    private fun motionBlur(since: Float) {
        if (Build.VERSION.SDK_INT < 31 || !isHardwareAccelerated) return
        val tap = if (since < .18f) (1 - since / .18f) * 3.5f else 0f
        // What is appearing comes into focus as it arrives.
        val arriving = (1 - content.value.coerceIn(0f, 1f)) * 7f
        val x = if (look.blur) min(14f, abs(w.velocity) / 200f + arriving + tap) else 0f
        val y = if (look.blur) min(14f, abs(h.velocity) / 200f + arriving + tap) else 0f
        if (x > .6f || y > .6f) {
            setRenderEffect(RenderEffect.createBlurEffect(max(.1f, x * d * .6f), max(.1f, y * d * .6f), Shader.TileMode.DECAL))
            blurred = true
        } else if (blurred) {
            setRenderEffect(null)
            blurred = false
        }
    }

    private fun outline(style: CutStyle, r: RectF) {
        path.rewind()
        val round = min(r.height() / 2, (if (expanded) 46f else 40f) * d)
        if (style == CutStyle.NOTCH) {
            val low = min(round, (if (expanded) 40f else 22f) * d)
            path.addRoundRect(r, floatArrayOf(0f, 0f, 0f, 0f, low, low, low, low), Path.Direction.CW)
        } else path.addRoundRect(r, round, round, Path.Direction.CW)
    }

    private fun rim(canvas: Canvas, e: IslandEvent?) {
        val finish = look.style.finish
        if (finish == Finish.BLACK) return
        val colour = e?.accent ?: 0xFF8E8E93.toInt()
        paint.style = Paint.Style.STROKE
        paint.color = if (finish == Finish.GLASS) 0xFFFFFFFF.toInt() else colour
        if (finish == Finish.GLOW) {
            val breathe = .5f + .5f * sin((SystemClock.uptimeMillis() - born) / 400f)
            paint.strokeWidth = 6 * d
            paint.alpha = ((40 + 50 * breathe) * look.alpha).toInt()
            canvas.drawPath(path, paint)
        }
        paint.strokeWidth = 1.2f * d
        paint.alpha = ((if (finish == Finish.GLASS) 70 else 200) * look.alpha).toInt()
        canvas.drawPath(path, paint)
    }

    private fun write(c: Canvas, s: String, x: Float, y: Float, size: Float, colour: Int, a: Float, room: Float, align: Paint.Align = Paint.Align.LEFT, bold: Boolean = false) {
        if (s.isEmpty() || room <= 0) return
        text.textSize = size * d
        text.typeface = Typeface.create("sans-serif-medium", if (bold) Typeface.BOLD else Typeface.NORMAL)
        text.fontFeatureSettings = "tnum"
        text.color = colour
        text.alpha = (a.coerceIn(0f, 1f) * (colour ushr 24)).toInt()
        text.textAlign = align
        c.drawText(TextUtils.ellipsize(s, text, room, TextUtils.TruncateAt.END).toString(), x, y, text)
    }

    private fun picture(c: Canvas, b: Bitmap, x: Float, y: Float, size: Float, a: Float) {
        val r = RectF(x - size / 2, y - size / 2, x + size / 2, y + size / 2)
        c.save()
        c.clipPath(Path().apply { addRoundRect(r, size * .28f, size * .28f, Path.Direction.CW) })
        paint.shader = null
        paint.style = Paint.Style.FILL
        paint.alpha = (a * 255).toInt()
        c.drawBitmap(b, null, r, paint)
        c.restore()
    }

    private fun lead(c: Canvas, e: IslandEvent, x: Float, y: Float, size: Float, a: Float) {
        val image = e.art ?: e.icon
        if (image != null) picture(c, image, x, y, size, a) else Glyphs.draw(c, e.kind.glyph, x, y, size * .8f, e.accent, a)
    }

    private fun equaliser(c: Canvas, e: IslandEvent, x: Float, y: Float, a: Float, now: Long) {
        paint.shader = null
        paint.style = Paint.Style.FILL
        paint.color = e.accent
        paint.alpha = (a * 255).toInt()
        for (i in 0..4) {
            val tall = if (e.playing) (5 + 13 * abs(sin(now / (130f + i * 37) + i))) * d else 4 * d
            c.drawRoundRect(x + (i - 2) * 5 * d - 1.5f * d, y - tall / 2, x + (i - 2) * 5 * d + 1.5f * d, y + tall / 2, 2 * d, 2 * d, paint)
        }
    }

    private fun trailing(e: IslandEvent): String = e.time?.let { clockText(it.millis(System.currentTimeMillis())) } ?: e.trailing

    private fun drawCompact(c: Canvas, e: IslandEvent, a: Float, now: Long) {
        val y = body.top + body.height() / 2
        val size = min(body.height() - 10 * d, 24 * d)
        lead(c, e, body.left + 10 * d + size / 2, y, size, a)
        val right = body.right - 12 * d
        if (e.kind == Kind.MUSIC) equaliser(c, e, right - 12 * d, y, a, now)
        else write(c, trailing(e).ifEmpty { e.title }, right, y + 5 * d, 14f, e.accent, a, 62 * d, Paint.Align.RIGHT, true)
        if (badge > 1) {
            paint.style = Paint.Style.FILL
            paint.color = 0xFFFF453A.toInt()
            paint.alpha = (a * 255).toInt()
            c.drawCircle(body.left + 10 * d + size, y - size / 2 + 2 * d, 6.5f * d, paint)
            write(c, min(badge, 9).toString(), body.left + 10 * d + size, y - size / 2 + 5 * d, 9f, -1, a, 14 * d, Paint.Align.CENTER, true)
        }
    }

    /** Up to two more activities as round bubbles beside the pill. */
    private fun bubbles(c: Canvas, top: IslandEvent) {
        others.take(2).forEachIndexed { i, e ->
            val r = min(h.value * d / 2, 18 * d)
            val x = if (i == 0) body.right + 8 * d + r else body.left - 8 * d - r
            val y = body.top + body.height() / 2
            paint.shader = null
            paint.style = Paint.Style.FILL
            paint.color = 0xFF000000.toInt()
            paint.alpha = (255 * look.alpha).toInt()
            c.drawCircle(x, y, r, paint)
            lead(c, e, x, y, r * 1.3f, look.alpha)
        }
    }

    private fun drawExpanded(c: Canvas, e: IslandEvent, a: Float, now: Long) {
        val pad = 20 * d
        val left = body.left + pad
        val right = body.right - pad
        var y = body.top + max(18f, look.style.shape.height * look.heightScale * look.scale + 2) * d
        val rise = (1 - content.value.coerceIn(0f, 1f)) * 14 * d
        val icon = (if (e.kind == Kind.MUSIC) 54 else 44) * d
        lead(c, e, left + icon / 2, y + icon / 2, icon, a)
        val tx = left + icon + 12 * d
        val time = trailing(e)
        val big = e.time != null && e.kind != Kind.MUSIC
        val room = right - tx - if (time.isEmpty()) 0f else if (big) 130 * d else 64 * d
        val playedMs = e.time?.millis(System.currentTimeMillis())
        write(c, e.title, tx, y + 19 * d, 16f, -1, a, room, bold = true)
        write(c, e.text, tx, y + 39 * d, 13f, 0xB3FFFFFF.toInt(), a, room)
        if (e.kind == Kind.MUSIC) equaliser(c, e, right - 14 * d, y + icon / 2, a, now)
        else write(c, time, right, y + if (big) 36 * d else 28 * d, if (big) 36f else 17f, e.accent, a, 130 * d, Paint.Align.RIGHT, true)
        y += icon + 14 * d

        val t = (now - born) / 1000f
        when (e.kind) {
            Kind.CHARGING, Kind.FAST_CHARGING, Kind.SLOW_CHARGING, Kind.FULL -> {
                val r = RectF(left, y, right, body.bottom - 18 * d)
                c.saveLayerAlpha(r, (a * 255).toInt())
                ChargeFx.draw(ChargeFx.find(look.fx), c, r, t, e.level ?: .5f, d, paint, fxPath)
                c.restore()
            }
            Kind.MUSIC -> if (e.length > 0 && playedMs != null) progress(c, e, left, right, y + rise, scrub ?: (playedMs / e.length.toFloat()), a)
            Kind.RAIN -> rain(c, e, RectF(left, y, right, body.bottom - (if (e.actions.isEmpty()) 16 else 66) * d), a, t)
            Kind.TIMER -> e.time?.let {
                val line = when {
                    it.frozenMs != null -> "Paused"
                    it.countDown -> "Rings at ${SimpleDateFormat("h:mm:ss a", Locale.getDefault()).format(Date(it.at))}"
                    else -> "Running"
                }
                write(c, line, body.centerX(), y + 8 * d, 13f, 0x99FFFFFF.toInt(), a, body.width() - pad * 2, Paint.Align.CENTER)
            }
            else -> (if (e.length > 0 && playedMs != null) playedMs / e.length.toFloat() else e.level)?.let { level ->
                paint.shader = null
                paint.style = Paint.Style.FILL
                paint.color = 0x33FFFFFF
                paint.alpha = (a * 60).toInt()
                c.drawRoundRect(left, y, right, y + 6 * d, 3 * d, 3 * d, paint)
                paint.color = e.accent
                paint.alpha = (a * 255).toInt()
                c.drawRoundRect(left, y, left + (right - left) * level.coerceIn(0f, 1f), y + 6 * d, 3 * d, 3 * d, paint)
            }
        }

        if (e.actions.isNotEmpty()) {
            val n = e.actions.size.coerceAtMost(4)
            val gap = 8 * d
            val bw = (right - left - gap * (n - 1)) / n
            val by = body.bottom - 58 * d + rise * 1.6f
            e.actions.take(n).forEachIndexed { i, action ->
                val r = RectF(left + i * (bw + gap), by, left + i * (bw + gap) + bw, by + 42 * d)
                paint.shader = null
                paint.style = Paint.Style.FILL
                // The middle one is the main control of a player.
                val main = if (e.kind == Kind.MUSIC) i == 1 else i == 0
                val down = pressed?.label == action.label
                paint.color = if (down) 0xFF5A5A5E.toInt() else if (main) e.accent else 0xFF2C2C2E.toInt()
                paint.alpha = (a * if (main && !down) 110 else 255).toInt()
                c.save()
                if (down) c.scale(.92f, .92f, r.centerX(), r.centerY())
                c.drawRoundRect(r, 21 * d, 21 * d, paint)
                if (action.glyph != null) Glyphs.draw(c, action.glyph, r.centerX(), r.centerY(), 20 * d, -1, a)
                else write(c, action.label, r.centerX(), r.centerY() + 5 * d, 13f, -1, a, bw - 10 * d, Paint.Align.CENTER, true)
                c.restore()
                buttons += r to action
            }
        }
    }

    /** The song's place, with the times. Touch or drag it to jump. */
    private fun progress(c: Canvas, e: IslandEvent, left: Float, right: Float, y: Float, level: Float, a: Float) {
        val f = level.coerceIn(0f, 1f)
        val thick = (if (scrub != null) 10 else 6) * d
        val mid = y + 3 * d
        paint.shader = null
        paint.style = Paint.Style.FILL
        paint.color = 0xFFFFFFFF.toInt()
        paint.alpha = (a * 60).toInt()
        c.drawRoundRect(left, mid - thick / 2, right, mid + thick / 2, thick / 2, thick / 2, paint)
        paint.color = e.accent
        paint.alpha = (a * 255).toInt()
        c.drawRoundRect(left, mid - thick / 2, left + (right - left) * f, mid + thick / 2, thick / 2, thick / 2, paint)
        write(c, clockText((e.length * f).toLong()), left, y + 20 * d, 10f, 0x99FFFFFF.toInt(), a, 60 * d)
        write(c, clockText(e.length), right, y + 20 * d, 10f, 0x99FFFFFF.toInt(), a, 60 * d, Paint.Align.RIGHT)
        if (e.seek != null) seekBar.set(left, mid - 16 * d, right, mid + 16 * d)
    }

    private fun scrubbing(e: MotionEvent) {
        val f = ((e.x - seekBar.left) / seekBar.width()).coerceIn(0f, 1f)
        when (e.actionMasked) {
            MotionEvent.ACTION_UP -> {
                event?.seek?.invoke(f)
                scrub = null
            }
            MotionEvent.ACTION_CANCEL -> scrub = null
            else -> scrub = f
        }
        invalidate()
    }

    /** Falling drops as heavy as the forecast, above a bar for each quarter hour. */
    private fun rain(c: Canvas, e: IslandEvent, r: RectF, a: Float, t: Float) {
        val peak = e.bars.maxOrNull() ?: 0f
        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.8f * d
        paint.strokeCap = Paint.Cap.ROUND
        paint.color = e.accent
        val drops = (14 + peak * 30).toInt().coerceAtMost(90)
        for (i in 0 until drops) {
            val seed = sin(i * 91.7f) * 4375.5f
            val x = r.left + (seed - kotlin.math.floor(seed)) * r.width()
            val f = (t * (1.1f + (i % 5) * .12f) + i * .137f) % 1f
            paint.alpha = (a * 130).toInt()
            c.drawLine(x, r.top + f * r.height(), x - 2 * d, r.top + f * r.height() + (5 + peak) * d, paint)
        }
        paint.style = Paint.Style.FILL
        val n = e.bars.size.coerceAtMost(12)
        if (n == 0) return
        val step = r.width() / n
        for (i in 0 until n) {
            val tall = (e.bars[i] / max(peak, 1f)) * (r.height() - 16 * d)
            paint.alpha = (a * 220).toInt()
            c.drawRoundRect(r.left + i * step + 3 * d, r.bottom - 14 * d - max(tall, 3 * d), r.left + (i + 1) * step - 3 * d, r.bottom - 14 * d, 4 * d, 4 * d, paint)
        }
        write(c, "Now", r.left, r.bottom, 10f, 0x99FFFFFF.toInt(), a, 60 * d)
        write(c, "+${n / 4} h", r.right, r.bottom, 10f, 0x99FFFFFF.toInt(), a, 60 * d, Paint.Align.RIGHT)
    }

    private val gestures = GestureDetector(
        context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent) = true
            override fun onSingleTapUp(e: MotionEvent): Boolean {
                cardButtons.firstOrNull { it.first.contains(e.x, e.y) }?.let {
                    host.card(it.second)
                    return true
                }
                val hit = buttons.firstOrNull { it.first.contains(e.x, e.y) }
                // With nothing on double-tap there is no reason to wait and see if a second tap comes.
                if (hit == null) {
                    if (!host.waitsForDouble) host.tapped()
                    return true
                }
                hit.second.run()
                if (!hit.second.keepOpen) host.swiped(sideways = false, down = false)
                return true
            }
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                if (host.waitsForDouble && buttons.none { it.first.contains(e.x, e.y) }) host.tapped()
                return true
            }
            override fun onDoubleTap(e: MotionEvent): Boolean {
                if (buttons.none { it.first.contains(e.x, e.y) }) host.doubleTapped()
                return true
            }
            override fun onLongPress(e: MotionEvent) = host.longPressed()
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
                host.swiped(abs(vx) > abs(vy), vy > 0)
                return true
            }
        },
    )

    private fun drag(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.rawX; downY = e.rawY; lastX = e.rawX; lastY = e.rawY
                dragging = false
            }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging && abs(e.rawX - downX) + abs(e.rawY - downY) < 6 * d) return true
                dragging = true
                host.dragged(e.rawX - lastX, e.rawY - lastY)
                lastX = e.rawX
                lastY = e.rawY
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> host.dropped(dragging)
        }
        return true
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        invalidate()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_OUTSIDE) {
            host.outside()
            return false
        }
        if (e.actionMasked == MotionEvent.ACTION_DOWN) {
            // The clear margin around the island isn't part of it.
            if (!RectF(body).apply { inset(-10 * d, -10 * d) }.contains(e.x, e.y)) return false
            host.touched()
            if (!host.moving) nudge()
        }
        if (host.moving) return drag(e)
        if (scrub != null || (e.actionMasked == MotionEvent.ACTION_DOWN && seekBar.contains(e.x, e.y))) {
            scrubbing(e)
            return true
        }
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                pressed = buttons.firstOrNull { it.first.contains(e.x, e.y) }?.second
                pressedAt.set(e.x, e.y)
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> if (pressed != null && abs(e.x - pressedAt.x) + abs(e.y - pressedAt.y) > 12 * d) { pressed = null; invalidate() }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { pressed = null; invalidate() }
        }
        return gestures.onTouchEvent(e)
    }
}
