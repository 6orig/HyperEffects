package com.hypereffects.app.core

enum class Visual { NONE, FULL, PILL }

/** What the phone is doing at the moment the charger is connected. */
data class Situation(
    val level: Int = 50,
    val minuteOfDay: Int = 12 * 60,
    val inCall: Boolean = false,
    val batterySaver: Boolean = false,
    val landscape: Boolean = false,
    val screenOn: Boolean = true,
    val locked: Boolean = true,
    val secondsSinceLast: Long = Long.MAX_VALUE,
)

/** [notes] explains, in plain words, everything that was held back and why. */
data class Decision(val sound: Boolean, val visual: Visual, val notes: List<String> = emptyList())

object Rules {
    fun inQuietHours(minute: Int, start: Int, end: Int): Boolean =
        if (start <= end) minute in start until end else minute >= start || minute < end

    fun decide(s: Situation): Decision {
        fun blocked(why: String) = Decision(false, Visual.NONE, listOf(why))
        if (!Prefs.enabled) return blocked("Charging mode is off")
        if (s.level !in Prefs.minLevel..Prefs.maxLevel) return blocked("Battery is at ${s.level}%, outside your ${Prefs.minLevel}–${Prefs.maxLevel}% range")
        if (Prefs.cooldownSec > 0 && s.secondsSinceLast < Prefs.cooldownSec) return blocked("Cooldown is still running")
        if (Prefs.skipInCall && s.inCall) return blocked("You're in a call")
        if (Prefs.skipBatterySaver && s.batterySaver) return blocked("Battery saver is on")
        val quiet = Prefs.quietHours && inQuietHours(s.minuteOfDay, Prefs.quietStart, Prefs.quietEnd)
        if (quiet && !Prefs.quietSoundOnly) return blocked("Quiet hours are on")

        val notes = mutableListOf<String>()
        if (quiet) notes += "Quiet hours silenced the sound"
        val visual = when {
            !Prefs.animationsEnabled -> Visual.NONE.also { notes += "Animations are off" }
            Prefs.skipLandscape && s.landscape && s.screenOn -> Visual.NONE.also { notes += "Animation skipped in landscape" }
            !s.screenOn && !Prefs.wakeScreen -> Visual.NONE.also { notes += "Screen was off and Wake screen is off" }
            s.screenOn && !s.locked -> when (Prefs.unlockedMode) {
                "pill" -> Visual.PILL
                "none" -> Visual.NONE.also { notes += "Animation is off while you're using the phone" }
                else -> Visual.FULL
            }
            Prefs.lockedMode == "none" -> Visual.NONE.also { notes += "Animation is off on the lock screen" }
            else -> Visual.FULL
        }
        return Decision(!quiet, visual, notes)
    }
}
