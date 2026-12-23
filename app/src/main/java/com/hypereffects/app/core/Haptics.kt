package com.hypereffects.app.core

import android.content.Context
import android.os.VibrationEffect
import android.os.Vibrator

object Haptics {
    val patterns = listOf("off" to "Off", "tick" to "Tick", "double" to "Double", "rise" to "Rising", "heartbeat" to "Heartbeat", "long" to "Long",
        "triple" to "Triple", "fall" to "Falling", "wave" to "Wave", "buzz" to "Buzz", "gallop" to "Gallop", "morse" to "Morse OK", "rain" to "Raindrops", "engine" to "Engine start", "knock" to "Knock", "pop" to "Pop", "sos" to "SOS", "fanfare" to "Fanfare",
    )

    /** "30:9 70 30:5" is 30 ms at full strength, a 70 ms pause, then 30 ms at about half. */
    fun beats(s: Int, text: String): Pair<LongArray, IntArray> {
        val t = text.split(' ')
        return longArrayOf(0) + t.map { it.substringBefore(':').toLong() } to intArrayOf(0) + t.map { if (':' in it) (s * it.substringAfter(':').toInt() / 9).coerceAtLeast(1) else 0 }
    }

    fun play(context: Context, pattern: String = Prefs.haptic) {
        val v = context.getSystemService(Vibrator::class.java) ?: return
        if (pattern == "off" || !v.hasVibrator()) return
        val s = (Prefs.hapticStrength * 255).toInt().coerceIn(1, 255)
        val (times, amps) = when (pattern) {
            "tick" -> longArrayOf(0, 25) to intArrayOf(0, s)
            "rise" -> longArrayOf(0, 60, 60, 60, 60, 90) to intArrayOf(0, s / 5 + 1, s / 3 + 1, s / 2 + 1, s * 3 / 4 + 1, s)
            "heartbeat" -> longArrayOf(0, 45, 90, 70, 380, 45, 90, 70) to intArrayOf(0, s, 0, s / 2 + 1, 0, s, 0, s / 2 + 1)
            "long" -> longArrayOf(0, 450) to intArrayOf(0, s)
            "triple" -> beats(s, "30:9 70 30:9 70 30:9")
            "fall" -> beats(s, "90:9 60 70:7 60 50:5 60 40:3 60 30:2")
            "wave" -> beats(s, "60:2 60:4 60:7 60:9 60:7 60:4 60:2")
            "buzz" -> beats(s, "160:9 60 160:9")
            "gallop" -> beats(s, "25:9 60 25:5 130 25:9 60 25:5 130 25:9 60 25:5")
            "morse" -> beats(s, "120:9 50 120:9 50 120:9 180 120:9 50 40:9 50 120:9")
            "rain" -> beats(s, "15:5 90 12:3 40 18:7 150 12:4 60 15:6 110 20:8 50 12:3")
            "engine" -> beats(s, "40:4 40 40:4 40 40:5 30 40:5 30 40:6 20 260:9 200:5 200:3")
            "knock" -> beats(s, "28:9 110 28:9 260 28:9")
            "pop" -> beats(s, "12:9")
            "sos" -> beats(s, "40:9 50 40:9 50 40:9 120 120:9 50 120:9 50 120:9 120 40:9 50 40:9 50 40:9")
            "fanfare" -> beats(s, "45:5 45 45:6 45 45:7 45 220:9")
            else -> longArrayOf(0, 35, 80, 35) to intArrayOf(0, s, 0, s)
        }
        runCatching { v.vibrate(VibrationEffect.createWaveform(times, amps, -1)) }
            .onFailure { AppLog.e("haptic", "Vibration failed", it) }
    }
}
