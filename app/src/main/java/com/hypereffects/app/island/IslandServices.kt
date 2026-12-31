package com.hypereffects.app.island

import android.accessibilityservice.AccessibilityService
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.IBinder
import android.provider.Settings
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import com.hypereffects.app.MainActivity
import com.hypereffects.app.R
import com.hypereffects.app.core.AppLog
import com.hypereffects.app.core.Prefs

/**
 * Hosts the island above the status bar. It asks for no window content and reads no events:
 * accessibility is used only for the window layer an ordinary overlay can't reach.
 */
class IslandAccess : AccessibilityService() {
    override fun onServiceConnected() {
        running = this
        Island.attach(this, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        Island.apply()
    }

    override fun onDestroy() {
        running = null
        Island.detach(this)
        super.onDestroy()
    }

    companion object {
        @Volatile var running: IslandAccess? = null
    }
}

/** Keeps the island alive with "Display over other apps" when accessibility is off. */
class IslandService : Service() {
    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("island", "Island", NotificationManager.IMPORTANCE_MIN).apply { setShowBadge(false) })
        val n = Notification.Builder(this, "island")
            .setSmallIcon(R.drawable.ic_stat_hyper)
            .setContentTitle("Island is on")
            .setOngoing(true)
            .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(3, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(3, n)
        running = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Prefs.islandEnabled || IslandAccess.running != null) stopSelf()
        else if (Settings.canDrawOverlays(this)) Island.attach(this, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY)
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        Island.detach(this)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        Island.apply()
    }

    companion object {
        @Volatile private var running = false

        /** Puts the island in the right host for the settings and permissions as they are now. */
        fun sync(context: Context) {
            val app = context.applicationContext
            if (Looper.myLooper() != Looper.getMainLooper()) {
                Handler(Looper.getMainLooper()).post { sync(app) }
                return
            }
            val i = Intent(app, IslandService::class.java)
            val access = IslandAccess.running
            if (!Prefs.islandEnabled) {
                Island.detach()
                if (running) app.stopService(i)
            } else if (access != null) {
                if (running) app.stopService(i)
                Island.attach(access, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY)
                Island.apply()
            } else if (Settings.canDrawOverlays(app)) {
                runCatching { app.startForegroundService(i) }.onFailure { AppLog.e("island", "Android wouldn't start the island", it) }
                Island.apply()
            }
        }
    }
}
