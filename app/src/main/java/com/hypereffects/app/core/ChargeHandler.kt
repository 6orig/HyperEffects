package com.hypereffects.app.core

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import com.hypereffects.app.ChargeActivity
import com.hypereffects.app.MainActivity
import com.hypereffects.app.R
import com.hypereffects.app.render.Presets
import java.util.Calendar
import java.util.concurrent.Executors

/** Single entry point for charger events, whether they come from the hooks, the service or a test. */
object ChargeHandler {
    const val EXTRA_TOKEN = "token"
    const val EXTRA_ANIMATION = "animation"
    const val EXTRA_TEST = "test"
    const val EXTRA_WAS_OFF = "was_off"

    private const val DUPLICATE_MS = 2500L
    private const val CHANNEL_ALERTS = "alerts"

    val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    private var lastConnected: Boolean? = null
    private var lastEventAt = -DUPLICATE_MS
    private var lastShownAt = -1L
    private var pluggedAt = 0L
    private var fullDone = false
    private var limitDone = false
    private var heatDone = false
    private var slowDone = false
    private var lastLevel = -1

    /** What the caller should launch. Null means there is nothing to show full screen. */
    class Launch(val animation: String, val wasOff: Boolean, val test: Boolean) {
        fun intent(context: Context) = Intent(context, ChargeActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
            .putExtra(EXTRA_TOKEN, Prefs.token)
            .putExtra(EXTRA_ANIMATION, animation)
            .putExtra(EXTRA_WAS_OFF, wasOff)
            .putExtra(EXTRA_TEST, test)
    }

    /** Blocks briefly while Android settles on the charger type; call off the main thread. */
    @Synchronized
    fun onPower(context: Context, connected: Boolean, source: String): Launch? {
        val now = SystemClock.elapsedRealtime()
        if (connected == lastConnected && now - lastEventAt < DUPLICATE_MS) return null // both engines saw it
        lastConnected = connected
        lastEventAt = now
        return if (connected) onConnected(context, source) else onDisconnected(context, source)
    }

    private fun onConnected(context: Context, source: String): Launch? {
        var info = BatteryInfo.read(context)
        repeat(5) {
            if (info.connected) return@repeat
            SystemClock.sleep(70)
            info = BatteryInfo.read(context)
        }
        pluggedAt = SystemClock.elapsedRealtime()
        fullDone = info.level >= 100
        limitDone = info.level >= Prefs.limitLevel
        lastLevel = info.level
        heatDone = false
        slowDone = false

        val s = situation(context, info)
        val d = Rules.decide(s)
        lastShownAt = pluggedAt
        val animation = pickAnimation(info.wireless, info.level, Calendar.getInstance()[Calendar.HOUR_OF_DAY])
        val parts = mutableListOf<String>()
        if (d.sound) {
            val sound = pickSound()
            parts += when (sound) {
                "stock" -> "phone's own sound"
                "silent" -> "no sound"
                else -> "sound \"${SoundPlayer.name(sound)}\""
            }
            SoundPlayer.play(context, sound)
            if (Prefs.speakLevel) SoundPlayer.speak(context, "Charging, ${info.level} percent")
        }
        if (d.sound || d.visual != Visual.NONE) Haptics.play(context)

        var visual = d.visual
        if (visual == Visual.PILL && !Settings.canDrawOverlays(context)) {
            AppLog.w("engine", "The island needs \"Display over other apps\", so the full-screen animation was used")
            visual = Visual.FULL
        }
        if (visual != Visual.NONE) parts += if (visual == Visual.PILL) "island" else "animation \"${Presets.nameOf(animation)}\""
        parts += d.notes
        record("Charger connected (${info.plugName}, ${info.level}%) via $source: ${parts.joinToString(", ").ifEmpty { "nothing to do" }}")
        History.begin(info, parts.joinToString(", "))

        return when (visual) {
            Visual.PILL -> null.also { main.post { IslandOverlay.show(context, info) } }
            Visual.FULL -> Launch(animation, !s.screenOn, false).also { watchLaunch(context, it) }
            Visual.NONE -> null
        }
    }

    private fun onDisconnected(context: Context, source: String): Launch? {
        val level = BatteryInfo.read(context).level
        main.post {
            ChargeActivity.current?.get()?.dismiss()
            IslandOverlay.leave()
            SoundPlayer.stop()
            val d = Rules.decide(situation(context, BatteryInfo(level)))
            if (d.sound) SoundPlayer.play(context, Prefs.soundDisconnect)
            if (IslandStore.values.b("on_unplug") && d.visual != Visual.NONE && IslandOverlay.welcome(context)) main.postDelayed({
                if (lastConnected == false) IslandOverlay.show(context, BatteryInfo.read(context), IslandOverlay.Why.NEWS, "Unplugged")
            }, 450)
        }
        record("Charger disconnected ($level%) via $source")
        History.finish(level)
        return null
    }

    /** Called as the battery changes while plugged in. */
    fun onBattery(context: Context, source: String) {
        val info = BatteryInfo.read(context)
        if (!info.connected || !Prefs.enabled) return
        History.update(info.tempC)
        news(context, info)
        if (!fullDone && (info.full || info.level >= 100)) {
            fullDone = true
            if (Prefs.soundFull != "silent") {
                SoundPlayer.play(context, Prefs.soundFull)
                record("Battery full, playing \"${SoundPlayer.name(Prefs.soundFull)}\" ($source)")
            }
        }
        if (Prefs.limitAlert && !limitDone && info.level >= Prefs.limitLevel) {
            limitDone = true
            SoundPlayer.play(context, Prefs.soundFull.takeIf { it != "silent" } ?: "builtin:marimba")
            alert(context, 11, "Battery at ${info.level}%", "You asked to be told at ${Prefs.limitLevel}%. Unplug to protect the battery.")
        }
        if (Prefs.heatAlert && !heatDone && info.tempC >= Prefs.heatLimit) {
            heatDone = true
            alert(context, 12, "Battery is hot: %.1f °C".format(info.tempC), "Take the phone off the charger or out of its case to cool it down.")
        }
        if (Prefs.slowAlert && !slowDone && pluggedAt > 0 && SystemClock.elapsedRealtime() - pluggedAt > 60_000) {
            slowDone = true
            if (info.watts in 0.1f..4f && info.level < 90) alert(context, 13, "Charging slowly", "Only %.1f W is reaching the battery. Try another cable or charger.".format(info.watts))
        }
    }

    /** The island can also come up by itself as the battery fills. */
    private fun news(context: Context, info: BatteryInfo) {
        val before = lastLevel
        lastLevel = info.level
        if (before < 0 || info.level <= before) return
        val v = IslandStore.values
        val full = info.level >= 100 && v.b("on_full")
        val step = v.s("on_step").toIntOrNull()
        if (!full && (step == null || info.level / step == before / step)) return
        if (ChargeActivity.current == null && IslandOverlay.welcome(context) && Rules.decide(situation(context, info)).visual != Visual.NONE) main.post { IslandOverlay.show(context, info, IslandOverlay.Why.NEWS, if (full) "Fully charged" else null) }
    }

    /** Runs the whole effect without touching the charger, ignoring the rules that would block it. */
    fun preview(context: Context, animation: String = pickAnimation(false), withSound: Boolean = true) {
        if (withSound) SoundPlayer.play(context, pickSound(), preview = true)
        if (withSound) Haptics.play(context)
        context.startActivity(Launch(animation, false, true).intent(context))
    }

    fun situation(context: Context, info: BatteryInfo): Situation {
        val pm = context.getSystemService(PowerManager::class.java)
        val c = Calendar.getInstance()
        val mode = context.getSystemService(AudioManager::class.java).mode
        return Situation(
            level = info.level,
            minuteOfDay = c[Calendar.HOUR_OF_DAY] * 60 + c[Calendar.MINUTE],
            inCall = mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION,
            batterySaver = pm.isPowerSaveMode,
            landscape = context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE,
            screenOn = pm.isInteractive,
            locked = context.getSystemService(KeyguardManager::class.java).isKeyguardLocked,
            secondsSinceLast = if (lastShownAt < 0) Long.MAX_VALUE else (SystemClock.elapsedRealtime() - lastShownAt) / 1000,
        )
    }

    /** [level] and [hour] are left out for previews, which show the usual animation. */
    fun pickAnimation(wireless: Boolean, level: Int = 101, hour: Int = -1): String {
        val pick = when {
            Prefs.crashCount >= 3 -> "preset:ripple"
            Prefs.animationLow.isNotEmpty() && level <= Prefs.lowLevel -> Prefs.animationLow
            Prefs.animationNight.isNotEmpty() && hour >= 0 && Rules.inQuietHours(hour * 60, Prefs.nightStart * 60, Prefs.nightEnd * 60) -> Prefs.animationNight
            Prefs.shuffleAnimation -> Prefs.favourites.ifEmpty { (Presets.all.map { it.ref } + Projects.list.map(Projects::ref)).toSet() }.random()
            wireless && Prefs.separateWireless -> Prefs.animationWireless
            else -> Prefs.animation
        }
        // Preview shows the design that was chosen; only a real charge changes it.
        if (Prefs.shuffleDesigns && level <= 100 && Prefs.crashCount < 3) Presets.family(pick)?.let { return it.random().ref }
        return if (Presets.exists(pick)) pick else "preset:liquid_glass"
    }

    fun pickSound(): String =
        if (Prefs.shuffleSound) {
            (Synth.sounds.map { it.ref } + MediaLibrary.items.value.filter { it.kind == MediaKind.SOUND }.map { it.ref }).random()
        } else Prefs.soundConnect

    /** If Android quietly refuses to open the animation, say so and retry through root. */
    private fun watchLaunch(context: Context, launch: Launch) {
        val asked = SystemClock.elapsedRealtime()
        main.postDelayed({
            if (ChargeActivity.lastCreated >= asked) return@postDelayed
            if (!Prefs.rootGranted) {
                AppLog.w("engine", "Android blocked the animation from opening. Open Fix problems to allow it.")
                return@postDelayed
            }
            worker.execute {
                AppLog.w("engine", "Android blocked the animation, retrying through root")
                Root.run("am start -n ${context.packageName}/${ChargeActivity::class.java.name} --es $EXTRA_TOKEN ${Prefs.token} --es $EXTRA_ANIMATION '${launch.animation}' --ez $EXTRA_WAS_OFF ${launch.wasOff}")
            }
        }, 2000)
    }

    private fun record(text: String) {
        AppLog.i("engine", text)
        Prefs.lastEvent = text
        Prefs.lastEventAt = System.currentTimeMillis()
    }

    private fun alert(context: Context, id: Int, title: String, text: String) {
        AppLog.i("alert", title)
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL_ALERTS, "Battery alerts", NotificationManager.IMPORTANCE_HIGH))
        nm.notify(
            id,
            Notification.Builder(context, CHANNEL_ALERTS)
                .setSmallIcon(R.drawable.ic_stat_hyper)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(text))
                .setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
                .build(),
        )
    }
}
