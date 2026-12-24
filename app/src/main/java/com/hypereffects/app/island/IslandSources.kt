package com.hypereffects.app.island

import android.app.AlarmManager
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.text.format.DateFormat
import com.hypereffects.app.core.BatteryInfo
import com.hypereffects.app.core.Prefs
import java.util.Date

/** The phone's own events. Everything here is pushed by Android; nothing is polled. */
class IslandSources(private val app: Context) {
    private val main = Handler(Looper.getMainLooper())
    private val audio = app.getSystemService(AudioManager::class.java)
    private val cameras = app.getSystemService(CameraManager::class.java)
    private val network = app.getSystemService(ConnectivityManager::class.java)

    private var plugged: Boolean? = null
    private var level = -1
    private var full = false
    private var fast = false
    private var hot = false
    private var cold = false
    private var torch = false
    private var net: Kind? = null
    private var ready = false

    private fun say(kind: Kind, title: String = kind.label, text: String = "", trailing: String = "", level: Float? = null, actions: List<IslandAction> = emptyList(), key: String = kind.id) {
        Island.post(IslandEvent(kind, title, text, key = key, trailing = trailing, level = level, actions = actions))
    }

    private fun open(action: String) = IslandAction("Settings") {
        runCatching { app.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    private fun battery(i: Intent) {
        val b = BatteryInfo.read(app, i)
        val percent = "${b.level}%"
        val detail = listOfNotNull("%.1f W".format(b.watts).takeIf { b.watts > .1f }, "%.1f °C".format(b.tempC), b.etaLabel).joinToString(" · ")
        fun power(kind: Kind, title: String = kind.label) = say(kind, title, detail, percent, b.level / 100f, key = "power")
        if (plugged != null && plugged != b.connected) {
            if (b.connected) power(Kind.CHARGING, b.speedLabel) else power(Kind.UNPLUGGED)
            fast = false
        } else if (b.connected) {
            // The wattage settles a few seconds after plugging in.
            if (!fast && b.watts >= 14) { fast = true; power(Kind.FAST_CHARGING, "%.0f W fast charging".format(b.watts)) }
            if (level in 0 until b.level) when (b.level) {
                50 -> power(Kind.CHARGE_50)
                80 -> power(Kind.CHARGE_80)
            }
            if (!full && b.level >= 100) power(Kind.FULL)
        } else if (level > b.level) {
            if (b.level == 20) power(Kind.BATTERY_20)
            if (b.level == 10 || b.level == 5) power(Kind.BATTERY_10)
        }
        if (b.tempC >= Prefs.hotLimit && !hot) say(Kind.BATTERY_HOT, text = "Let the phone cool down", trailing = "%.0f °C".format(b.tempC))
        if (b.tempC <= Prefs.coldLimit && !cold && b.tempC != 0f) say(Kind.BATTERY_COLD, trailing = "%.0f °C".format(b.tempC))
        hot = b.tempC >= Prefs.hotLimit - 1.5f && (hot || b.tempC >= Prefs.hotLimit)
        cold = b.tempC <= Prefs.coldLimit + 1.5f && (cold || b.tempC <= Prefs.coldLimit)
        plugged = b.connected
        level = b.level
        full = b.level >= 100
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.action == Intent.ACTION_BATTERY_CHANGED) return battery(i)
            // Sticky broadcasts replay the present state on registering, which isn't an event.
            if (isInitialStickyBroadcast) return
            if (i.action == Intent.ACTION_SCREEN_ON || i.action == Intent.ACTION_SCREEN_OFF || i.action == Intent.ACTION_USER_PRESENT) Island.redraw()
            when (i.action) {
                Intent.ACTION_USER_PRESENT -> say(Kind.UNLOCK, "Unlocked", trailing = "${level}%")
                Intent.ACTION_TIME_TICK -> {
                    val now = Date()
                    val time = DateFormat.getTimeFormat(app).format(now)
                    val cal = java.util.Calendar.getInstance()
                    if (cal[java.util.Calendar.MINUTE] == 0) {
                        if (cal[java.util.Calendar.HOUR_OF_DAY] == 0) say(Kind.NEW_DAY, DateFormat.getLongDateFormat(app).format(now), trailing = time)
                        else say(Kind.HOUR, "It's $time", trailing = time)
                    }
                }
                Intent.ACTION_TIMEZONE_CHANGED -> say(Kind.TIME_ZONE, text = java.util.TimeZone.getDefault().displayName)
                AudioManager.RINGER_MODE_CHANGED_ACTION -> when (i.getIntExtra(AudioManager.EXTRA_RINGER_MODE, -1)) {
                    AudioManager.RINGER_MODE_SILENT -> say(Kind.SILENT, trailing = "Silent", key = "ringer")
                    AudioManager.RINGER_MODE_VIBRATE -> say(Kind.VIBRATE, trailing = "Vibrate", key = "ringer")
                    AudioManager.RINGER_MODE_NORMAL -> say(Kind.RING, trailing = "Ring", key = "ringer")
                }
                "android.media.VOLUME_CHANGED_ACTION" -> {
                    val stream = i.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1)
                    val value = i.getIntExtra("android.media.EXTRA_VOLUME_STREAM_VALUE", -1)
                    val before = i.getIntExtra("android.media.EXTRA_PREV_VOLUME_STREAM_VALUE", value)
                    if (stream == AudioManager.STREAM_MUSIC && value != before) {
                        val part = value / audio.getStreamMaxVolume(stream).toFloat()
                        fun change(way: Int) = audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, way, 0)
                        say(Kind.VOLUME, trailing = "${(part * 100).toInt()}%", level = part, actions = listOf(
                            IslandAction("Lower", keepOpen = true) { change(AudioManager.ADJUST_LOWER) },
                            IslandAction("Higher", keepOpen = true) { change(AudioManager.ADJUST_RAISE) },
                        ))
                    }
                }
                NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED -> {
                    val on = app.getSystemService(NotificationManager::class.java).currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL
                    say(if (on) Kind.DND_ON else Kind.DND_OFF, trailing = if (on) "On" else "Off", key = "dnd")
                }
                PowerManager.ACTION_POWER_SAVE_MODE_CHANGED -> {
                    val on = app.getSystemService(PowerManager::class.java).isPowerSaveMode
                    say(if (on) Kind.SAVER_ON else Kind.SAVER_OFF, trailing = if (on) "On" else "Off", key = "saver")
                }
                Intent.ACTION_AIRPLANE_MODE_CHANGED -> {
                    val on = i.getBooleanExtra("state", false)
                    say(if (on) Kind.AIRPLANE_ON else Kind.AIRPLANE_OFF, trailing = if (on) "On" else "Off", key = "airplane", actions = listOf(open(Settings.ACTION_AIRPLANE_MODE_SETTINGS)))
                }
                AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED -> {
                    val next = app.getSystemService(AlarmManager::class.java).nextAlarmClock
                    if (next != null) {
                        val time = DateFormat.getTimeFormat(app).format(Date(next.triggerTime))
                        say(Kind.ALARM_SET, "Alarm set", DateFormat.getMediumDateFormat(app).format(Date(next.triggerTime)), time)
                    }
                }
            }
        }
    }

    private val packages = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return
            val pkg = i.data?.schemeSpecificPart ?: return
            val name = runCatching { app.packageManager.getApplicationLabel(app.packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)
            say(if (i.action == Intent.ACTION_PACKAGE_ADDED) Kind.APP_ADDED else Kind.APP_REMOVED, text = name)
        }
    }

    private val devices = object : AudioDeviceCallback() {
        private fun headset(d: AudioDeviceInfo) = d.isSink && d.type in setOf(
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        )

        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) {
            if (!ready) return
            val d = added.firstOrNull(::headset) ?: return
            val wireless = d.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
            say(if (wireless) Kind.BLUETOOTH else Kind.HEADPHONES, d.productName.toString().ifBlank { "Headphones" }, "Connected", key = "audio")
        }

        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) {
            val d = removed.firstOrNull(::headset) ?: return
            say(Kind.AUDIO_GONE, d.productName.toString().ifBlank { "Headphones" }, "Disconnected", key = "audio")
        }
    }

    private val torches = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            if (ready && enabled != torch) {
                val off = IslandAction("Turn off") { runCatching { cameras.setTorchMode(cameraId, false) } }
                say(if (enabled) Kind.TORCH_ON else Kind.TORCH_OFF, trailing = if (enabled) "On" else "Off", actions = if (enabled) listOf(off) else emptyList(), key = "torch")
            }
            torch = enabled
        }
    }

    private val networks = object : ConnectivityManager.NetworkCallback() {
        private fun change(kind: Kind) {
            if (ready && kind != net) say(kind, key = "network", actions = listOf(open(Settings.ACTION_WIRELESS_SETTINGS)))
            net = kind
        }

        override fun onCapabilitiesChanged(n: Network, c: NetworkCapabilities) = change(
            when {
                c.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> Kind.VPN
                c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> Kind.WIFI
                else -> Kind.MOBILE
            },
        )

        override fun onLost(n: Network) = change(Kind.OFFLINE)
    }

    fun start() {
        val filter = IntentFilter().apply {
            listOf(
                Intent.ACTION_BATTERY_CHANGED, Intent.ACTION_USER_PRESENT, Intent.ACTION_SCREEN_ON, Intent.ACTION_SCREEN_OFF, Intent.ACTION_TIME_TICK, Intent.ACTION_TIMEZONE_CHANGED,
                AudioManager.RINGER_MODE_CHANGED_ACTION, "android.media.VOLUME_CHANGED_ACTION", NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED,
                PowerManager.ACTION_POWER_SAVE_MODE_CHANGED, Intent.ACTION_AIRPLANE_MODE_CHANGED, AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED,
            ).forEach(::addAction)
        }
        val apps = IntentFilter().apply { addAction(Intent.ACTION_PACKAGE_ADDED); addAction(Intent.ACTION_PACKAGE_REMOVED); addDataScheme("package") }
        androidx.core.content.ContextCompat.registerReceiver(app, receiver, filter, androidx.core.content.ContextCompat.RECEIVER_EXPORTED)
        androidx.core.content.ContextCompat.registerReceiver(app, packages, apps, androidx.core.content.ContextCompat.RECEIVER_EXPORTED)
        audio.registerAudioDeviceCallback(devices, main)
        runCatching { cameras.registerTorchCallback(torches, main) }
        runCatching { network.registerDefaultNetworkCallback(networks, main) }
        // What is already plugged in or connected when the island starts isn't announced.
        main.postDelayed({ ready = true }, 1500)
    }

    fun stop() {
        main.removeCallbacksAndMessages(null)
        runCatching { app.unregisterReceiver(receiver) }
        runCatching { app.unregisterReceiver(packages) }
        audio.unregisterAudioDeviceCallback(devices)
        runCatching { cameras.unregisterTorchCallback(torches) }
        runCatching { network.unregisterNetworkCallback(networks) }
    }
}
