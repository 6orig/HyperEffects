package com.hypereffects.app.core

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.WindowManager
import androidx.core.content.ContextCompat
import com.hypereffects.app.MainActivity
import com.hypereffects.app.R

/** Turns the fingerprint ring overlay on and off, and moves it up or down. */
object FingerprintOverlay {
    const val ACTION_START = "com.hypereffects.app.FINGERPRINT_START"
    const val ACTION_STOP = "com.hypereffects.app.FINGERPRINT_STOP"
    const val ACTION_MOVE = "com.hypereffects.app.FINGERPRINT_MOVE"

    fun start(context: Context) {
        Prefs.fpOverlayOn = true
        ContextCompat.startForegroundService(
            context, Intent(context, FingerprintOverlayService::class.java).setAction(ACTION_START),
        )
    }

    fun stop(context: Context) {
        Prefs.fpOverlayOn = false
        context.startService(Intent(context, FingerprintOverlayService::class.java).setAction(ACTION_STOP))
    }

    fun move(context: Context) {
        if (!Prefs.fpOverlayOn) return
        context.startService(Intent(context, FingerprintOverlayService::class.java).setAction(ACTION_MOVE))
    }
}

/** Draws the ring in a window above other apps. It never takes touches, so the screen underneath still works. */
class FingerprintOverlayService : Service() {
    private var ring: RingWindow? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            FingerprintOverlay.ACTION_STOP -> {
                removeRing()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            FingerprintOverlay.ACTION_MOVE -> ring?.let {
                it.style = Prefs.ringStyle()
                it.show()
            }
            else -> {
                // Start as a foreground service first, so Android doesn't kill it, then check permission.
                showNotification()
                if (!Settings.canDrawOverlays(this)) {
                    Prefs.fpOverlayOn = false
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                } else if (ring == null) {
                    // Android 12 and later drop touches that pass through an overlay more opaque than 0.8.
                    ring = RingWindow(this, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, .8f).also {
                        it.style = Prefs.ringStyle()
                        it.loop = true
                        it.show()
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun showNotification() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel("fingerprint", "Finger print ring", NotificationManager.IMPORTANCE_MIN).apply { setShowBadge(false) },
        )
        val n = Notification.Builder(this, "fingerprint")
            .setSmallIcon(R.drawable.ic_stat_hyper)
            .setContentTitle("Finger print ring is on")
            .setOngoing(true)
            .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(4, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(4, n)
    }

    private fun removeRing() {
        ring?.hide()
        ring = null
    }

    override fun onDestroy() {
        removeRing()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
