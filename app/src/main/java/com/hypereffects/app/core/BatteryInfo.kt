package com.hypereffects.app.core

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

data class BatteryInfo(
    val level: Int = 50,
    val plugged: Int = 0,
    val charging: Boolean = false,
    val full: Boolean = false,
    val tempC: Float = 0f,
    val volts: Float = 0f,
    val amps: Float = 0f,
    val etaMs: Long = -1,
    val health: String = "Unknown",
    val technology: String = "",
) {
    val watts get() = volts * amps
    val connected get() = plugged != 0
    val wireless get() = plugged == BatteryManager.BATTERY_PLUGGED_WIRELESS

    val plugName
        get() = when (plugged) {
            BatteryManager.BATTERY_PLUGGED_AC -> "Wall charger"
            BatteryManager.BATTERY_PLUGGED_USB -> "USB"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless"
            8 -> "Dock"
            else -> "On battery"
        }

    val speedLabel
        get() = when {
            full -> "Fully charged"
            !connected -> "On battery"
            wireless -> if (watts >= 12) "Fast wireless charging" else "Wireless charging"
            watts >= 30 -> "Super fast charging"
            watts >= 14 -> "Fast charging"
            watts in 0.2f..4f -> "Charging slowly"
            else -> "Charging"
        }

    val etaLabel: String?
        get() {
            if (etaMs <= 0 || full) return null
            val m = (etaMs / 60_000).toInt()
            return when {
                m < 1 -> "Almost full"
                m < 60 -> "$m min until full"
                else -> "${m / 60} h ${m % 60} min until full"
            }
        }

    companion object {
        fun read(context: Context, sticky: Intent? = null): BatteryInfo {
            val i = sticky ?: context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return BatteryInfo()
            val bm = context.getSystemService(BatteryManager::class.java)
            val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
            val status = i.getIntExtra(BatteryManager.EXTRA_STATUS, 0)
            val eta = if (Build.VERSION.SDK_INT >= 28) runCatching { bm.computeChargeTimeRemaining() }.getOrDefault(-1) else -1
            return BatteryInfo(
                level = (i.getIntExtra(BatteryManager.EXTRA_LEVEL, 50) * 100f / scale).roundToInt().coerceIn(0, 100),
                plugged = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0),
                charging = status == BatteryManager.BATTERY_STATUS_CHARGING,
                full = status == BatteryManager.BATTERY_STATUS_FULL,
                tempC = i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f,
                volts = i.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0).let { if (it > 100) it / 1000f else it.toFloat() },
                amps = ampsFrom(bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)),
                etaMs = eta,
                health = when (i.getIntExtra(BatteryManager.EXTRA_HEALTH, 0)) {
                    BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
                    BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheating"
                    BatteryManager.BATTERY_HEALTH_DEAD -> "Dead"
                    BatteryManager.BATTERY_HEALTH_COLD -> "Cold"
                    BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over voltage"
                    BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> "Failure"
                    else -> "Unknown"
                },
                technology = i.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY).orEmpty(),
            )
        }

        /** The API says microamps, but some phones report milliamps and the sign varies by maker. */
        fun ampsFrom(raw: Int): Float {
            if (raw == Int.MIN_VALUE) return 0f
            val a = abs(raw.toLong())
            return if (a < 20_000) a / 1000f else a / 1_000_000f
        }
    }
}

/** Live battery readings: broadcast-driven, with current and power polled every two seconds. */
@Composable
fun rememberBattery(): State<BatteryInfo> {
    val context = LocalContext.current
    val state = remember { mutableStateOf(BatteryInfo.read(context)) }
    DisposableEffect(context) {
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                state.value = BatteryInfo.read(context, i)
            }
        }
        context.registerReceiver(r, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        onDispose { context.unregisterReceiver(r) }
    }
    LaunchedEffect(context) {
        while (true) {
            delay(2000)
            state.value = BatteryInfo.read(context)
        }
    }
    return state
}
