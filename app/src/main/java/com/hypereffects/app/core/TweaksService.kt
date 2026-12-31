package com.hypereffects.app.core

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import com.hypereffects.app.MainActivity
import com.hypereffects.app.R

/**
 * Keeps the root-based tweaks in place while they need watching: re-applies gesture mode after a
 * launcher change, and switches the refresh rate when a per-app rate's app comes to the front.
 * It stops itself as soon as no tweak needs it.
 */
class TweaksService : Service() {
    @Volatile private var running = false
    private var lastPkg: String? = null
    private var ticks = 0

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel("tweaks", "System tweaks", NotificationManager.IMPORTANCE_MIN).apply { setShowBadge(false) },
        )
        val n = Notification.Builder(this, "tweaks")
            .setSmallIcon(R.drawable.ic_stat_hyper)
            .setContentTitle("System tweaks are active")
            .setOngoing(true)
            .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(3, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(3, n)
        running = true
        Thread({ loop() }, "tweaks").start()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Tweaks.needsService()) stopSelf()
        return START_STICKY
    }

    private fun loop() {
        while (running) {
            if (!Tweaks.needsService()) { stopSelf(); return }
            if (Root.granted) {
                runCatching { tick() }
            }
            Thread.sleep(2_000)
        }
    }

    private fun tick() {
        ticks++
        // Gesture mode can be reset by a launcher change, so check it about every 30 seconds.
        if (Prefs.tweakGesture && ticks % 15 == 0) Tweaks.ensureGesture()

        if (!Prefs.tweakRefresh) return
        val pkg = Tweaks.focusedPackage() ?: return
        if (pkg == packageName || pkg == lastPkg) return
        lastPkg = pkg
        Prefs.tweakLastApp = pkg
        val hz = Tweaks.appRates()[pkg] ?: Prefs.tweakRefreshHz.takeIf { it > 0 } ?: return
        Tweaks.applyRateFor(hz)
    }

    override fun onDestroy() {
        running = false
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
