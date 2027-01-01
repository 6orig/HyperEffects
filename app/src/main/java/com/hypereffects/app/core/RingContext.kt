package com.hypereffects.app.core

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import com.hypereffects.app.render.RingStyle
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** What the ring needs to know about the phone right now. Used by the app and by SystemUI. */
object RingContext {
    private val RANDOM = listOf("ice", "fire", "neon", "mint", "ruby", "gold", "violet", "sakura", "aurora", "candy")

    private fun battery(context: Context): Pair<Int, Boolean> {
        val i = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, 100) ?: 100
        return level to ((i?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0)
    }

    /** False when the user's own rules say to stay out of the way. */
    fun allowed(context: Context, style: RingStyle): Boolean {
        val (level, plugged) = battery(context)
        return !(style.on("onlyCharging") && !plugged) && !(style.on("lowOff") && level < 20 && !plugged)
    }

    /** The style for one press, with the automatic choices filled in. */
    fun resolve(context: Context, style: RingStyle): RingStyle {
        var out = style
        if (style.on("random")) out = out.with("color", RANDOM.random())
        if (style.on("byBattery")) {
            val level = battery(context).first
            out = out.with("color", if (level >= 50) "emerald" else if (level >= 20) "gold" else "ruby")
        }
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        if (style.on("night") && (hour >= 22 || hour < 7)) out = out.with("glow", (style.number("glow") * 2 / 5).toString())
        return out
    }

    private var labelKind = ""
    private var labelText: String? = null
    private var labelAt = 0L

    /** Asked for on every frame, so it is only worked out once a second. */
    @Synchronized
    fun label(context: Context, style: RingStyle): String? {
        val kind = style.text("inside")
        val now = SystemClock.uptimeMillis()
        if (kind != labelKind || now - labelAt >= 1_000) {
            labelKind = kind
            labelAt = now
            labelText = write(context, kind)
        }
        return labelText
    }

    private fun write(context: Context, kind: String): String? = when (kind) {
        "clock" -> SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
        "date" -> SimpleDateFormat("d MMM", Locale.getDefault()).format(Date())
        "battery" -> "${battery(context).first}%"
        else -> null
    }

    /** [strength] is 1..100. */
    fun buzz(context: Context, strength: Int, millis: Long = 25) {
        if (strength <= 0) return
        val vibrator = context.getSystemService(Vibrator::class.java) ?: return
        runCatching {
            vibrator.vibrate(VibrationEffect.createOneShot(millis, (strength * 255 / 100).coerceIn(1, 255)))
        }
    }
}
