package com.hypereffects.app.core

import android.content.Context
import android.os.VibrationEffect
import android.os.Vibrator

object Haptics {
    val patterns = listOf("off" to "Off", "tick" to "Tick", "double" to "Double", "rise" to "Rising", "heartbeat" to "Heartbeat", "long" to "Long")

    fun play(context: Context, pattern: String = Prefs.haptic) {
        val v = context.getSystemService(Vibrator::class.java) ?: return
        if (pattern == "off" || !v.hasVibrator()) return
        val s = (Prefs.hapticStrength * 255).toInt().coerceIn(1, 255)
        val (times, amps) = when (pattern) {
            "tick" -> longArrayOf(0, 25) to intArrayOf(0, s)
            "rise" -> longArrayOf(0, 60, 60, 60, 60, 90) to intArrayOf(0, s / 5 + 1, s / 3 + 1, s / 2 + 1, s * 3 / 4 + 1, s)
            "heartbeat" -> longArrayOf(0, 45, 90, 70, 380, 45, 90, 70) to intArrayOf(0, s, 0, s / 2 + 1, 0, s, 0, s / 2 + 1)
            "long" -> longArrayOf(0, 450) to intArrayOf(0, s)
            else -> longArrayOf(0, 35, 80, 35) to intArrayOf(0, s, 0, s)
        }
        runCatching { v.vibrate(VibrationEffect.createWaveform(times, amps, -1)) }
            .onFailure { AppLog.e("haptic", "Vibration failed", it) }
    }
}
