package com.hypereffects.app.core

import android.content.Context
import android.os.VibrationEffect
import android.os.Vibrator

object Haptics {
    /** Id, name and beats, see [beats]. */
    private const val MORE = """
purr|Cat purr|40:2 30 40:3 30 40:4 30 40:4 30 40:3 30 40:2 30 40:3 30 40:4
drumroll|Drum roll|15:3 25 15:3 25 15:4 25 15:5 25 15:6 25 15:7 25 15:8 25 15:9 25 180:9
march|March|40:9 160 25:5 60 25:5 60 40:9 160 25:5 60 25:5
waltz|Waltz|60:9 180 30:4 180 30:4 180 60:9 180 30:4 180 30:4
swing|Swing|50:9 180 20:5 60 50:9 180 20:5 60 50:9
clap|Clap clap|25:9 90 25:9 40 25:9
stadium|Stadium|60:9 160 60:9 160 25:6 60 180:9
train|Train|30:8 60 30:5 240 30:8 60 30:5 240 30:8 60 30:5
zipper|Zipper|10:3 14 10:3 14 10:4 14 10:4 14 10:5 14 10:5 14 10:6 14 10:7 14 10:8 14 10:9
bounce|Bouncing ball|45:9 260 38:7 190 30:6 130 24:5 90 18:4 60 14:3 40 10:2
thunder|Thunder|30:9 40 220:9 180:6 180:4 180:2
ocean|Ocean wave|120:1 120:3 120:5 120:7 120:5 120:3 120:1
breath|Breath|200:1 200:2 200:3 200:4 200:3 200:2 200:1
charge|Power up|40:1 40:2 40:3 40:4 40:5 40:6 40:7 40:8 160:9
drain|Power down|160:9 60:7 60:6 60:5 60:4 60:3 60:2 60:1
laser|Laser|15:9 15 15:8 15 15:7 15 15:6 15 15:5 15 15:4 15 15:3
spring|Spring|30:9 30 26:7 30 22:6 30 18:5 30 14:4 30 10:3
clockwork|Clockwork|12:7 230 12:4 230 12:7 230 12:4 230 12:7
typewriter|Typewriter|10:6 70 10:6 50 10:7 90 10:6 60 10:6 160 40:9
dice|Rolling dice|14:8 40 14:5 70 14:7 50 14:4 110 14:6 160 26:9
footsteps|Footsteps|30:6 320 30:5 320 30:6 320 30:5
woodpecker|Woodpecker|12:8 45 12:8 45 12:8 45 12:8 45 12:8 45 12:8
helicopter|Helicopter|30:6 30 30:6 30 30:6 30 30:6 30 30:6 30 30:6 30 30:6
magic|Magic|10:2 60 10:3 50 10:4 40 10:6 30 10:7 20 90:9
hello|Morse HI|35:8 45 35:8 45 35:8 45 35:8 150 35:8 45 35:8
morse_c|Morse C|110:9 50 40:9 50 110:9 50 40:9
shave|Shave and a haircut|50:9 170 30:6 60 30:6 60 50:8 170 50:8 380 50:9 170 50:9
double_long|Two long|260:8 120 260:8
crescendo|Crescendo|50:2 70 60:4 70 70:6 70 90:9
echo|Echo|60:9 160 50:5 160 40:3 160 30:1
"""
    private val more = MORE.trim().lines().map { it.split('|') }.associate { it[0] to it[2] }

    val patterns = listOf("off" to "Off", "tick" to "Tick", "double" to "Double", "rise" to "Rising", "heartbeat" to "Heartbeat", "long" to "Long",
        "triple" to "Triple", "fall" to "Falling", "wave" to "Wave", "buzz" to "Buzz", "gallop" to "Gallop", "morse" to "Morse OK", "rain" to "Raindrops", "engine" to "Engine start", "knock" to "Knock", "pop" to "Pop", "sos" to "SOS", "fanfare" to "Fanfare",
    ) + MORE.trim().lines().map { it.substringBefore('|') to it.split('|')[1] }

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
            in more -> beats(s, more.getValue(pattern))
            else -> longArrayOf(0, 35, 80, 35) to intArrayOf(0, s, 0, s)
        }
        runCatching { v.vibrate(VibrationEffect.createWaveform(times, amps, -1)) }
            .onFailure { AppLog.e("haptic", "Vibration failed", it) }
    }
}
