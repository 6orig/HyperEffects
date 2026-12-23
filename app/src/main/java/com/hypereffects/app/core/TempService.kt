package com.hypereffects.app.core

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import com.hypereffects.app.ChargeActivity
import com.hypereffects.app.MainActivity
import com.hypereffects.app.R
import com.hypereffects.app.TempActivity

/** Watches the battery temperature while TempDes is on, charging or not. */
class TempService : Service() {
    private val watch = TempWatch()

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val pm = context.getSystemService(PowerManager::class.java)
            val mode = context.getSystemService(AudioManager::class.java).mode
            // Nothing is marked as shown while it couldn't be seen, so it plays on the next reading.
            if (!pm.isInteractive || mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION) return
            if (ChargeActivity.current?.get() != null) return
            if (!Settings.canDrawOverlays(context)) return
            val temp = BatteryInfo.read(context, intent).tempC
            val hit = watch.check(
                temp, Prefs.coldLimit.takeIf { Prefs.coldOn }, Prefs.hotLimit.takeIf { Prefs.hotOn },
                SystemClock.elapsedRealtime(), Prefs.tempGapMin * 60_000L,
            ) ?: return
            val design = TempDesigns.find(if (hit == TempMode.COLD) Prefs.coldDesign else Prefs.hotDesign, hit, Prefs.tempCustom)
            AppLog.i("temp", "%.1f °C, showing \"%s\"".format(temp, design.name))
            try {
                context.startActivity(TempActivity.intent(context, design).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: Exception) {
                AppLog.e("temp", "Couldn't open the temperature screen", e)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel("temp", "TempDes watcher", NotificationManager.IMPORTANCE_MIN).apply { setShowBadge(false) },
        )
        val n = Notification.Builder(this, "temp")
            .setSmallIcon(R.drawable.ic_stat_hyper)
            .setContentTitle("TempDes is watching the temperature")
            .setOngoing(true)
            .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(2, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(2, n)
        registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        running = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Prefs.tempEnabled) stopSelf()
        return START_STICKY
    }

    override fun onDestroy() {
        unregisterReceiver(receiver)
        running = false
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        @Volatile private var running = false

        fun sync(context: Context) {
            val app = context.applicationContext
            val i = Intent(app, TempService::class.java)
            if (Prefs.tempEnabled) {
                if (!running) runCatching { app.startForegroundService(i) }.onFailure { AppLog.e("temp", "Android wouldn't start the watcher", it) }
            } else if (running) {
                app.stopService(i)
            }
        }
    }
}
