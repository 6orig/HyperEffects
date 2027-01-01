package com.hypereffects.app.core

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.core.content.ContextCompat
import com.hypereffects.app.MainActivity
import com.hypereffects.app.R
import kotlin.math.floor

/** Turns the fingerprint ring overlay on and off, and moves it up or down. */
object FingerprintOverlay {
    const val ACTION_START = "com.hypereffects.app.FINGERPRINT_START"
    const val ACTION_STOP = "com.hypereffects.app.FINGERPRINT_STOP"
    const val ACTION_MOVE = "com.hypereffects.app.FINGERPRINT_MOVE"

    /** Starts the service. The caller sets Prefs.fpOverlayOn or Prefs.fpLockOn first. */
    fun start(context: Context) {
        ContextCompat.startForegroundService(
            context, Intent(context, FingerprintOverlayService::class.java).setAction(ACTION_START),
        )
    }

    /** Tells the service to recheck what is on. The caller clears its pref first. */
    fun stop(context: Context) {
        context.startService(Intent(context, FingerprintOverlayService::class.java).setAction(ACTION_STOP))
    }

    fun move(context: Context) {
        if (!Prefs.fpOverlayOn) return
        context.startService(Intent(context, FingerprintOverlayService::class.java).setAction(ACTION_MOVE))
    }
}

/** Draws the ring in a window above other apps. It never takes touches, so the screen underneath still works. */
class FingerprintOverlayService : Service() {
    private var view: RingView? = null
    private var params: WindowManager.LayoutParams? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            FingerprintOverlay.ACTION_STOP -> {
                if (!Prefs.fpOverlayOn) removeView()
                if (!Prefs.fpOverlayOn && !Prefs.fpLockOn) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
            FingerprintOverlay.ACTION_MOVE -> place()
            else -> {
                // Start as a foreground service first, so Android doesn't kill it, then check permission.
                showNotification()
                if (Prefs.fpOverlayOn && !Settings.canDrawOverlays(this)) Prefs.fpOverlayOn = false
                if (Prefs.fpOverlayOn && view == null) addView()
                if (!Prefs.fpOverlayOn && !Prefs.fpLockOn) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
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

    private fun addView() {
        val size = (resources.displayMetrics.density * 96).toInt()
        val lp = WindowManager.LayoutParams(
            size, size,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL }
        val v = RingView(this)
        getSystemService(WindowManager::class.java).addView(v, lp)
        params = lp
        view = v
        place()
    }

    /** Puts the ring at the chosen height. Only up and down; the size never changes. */
    private fun place() {
        val v = view ?: return
        val lp = params ?: return
        val screen = resources.displayMetrics.heightPixels
        lp.y = (screen * Prefs.fpYPercent / 100f - lp.height / 2f).toInt().coerceAtLeast(0)
        getSystemService(WindowManager::class.java).updateViewLayout(v, lp)
    }

    private fun removeView() {
        val v = view ?: return
        runCatching { getSystemService(WindowManager::class.java).removeView(v) }
        view = null
        params = null
    }

    /** When the screen lights up, show the ring over the lock screen if that's turned on. */
    private val screenOn = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (!Prefs.fpLockOn) return
            runCatching {
                context.startActivity(Intent(context, FingerprintLockActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        registerReceiver(screenOn, IntentFilter(Intent.ACTION_SCREEN_ON))
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(screenOn) }
        removeView()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}

/** The ring: a white ring that grows and shrinks, with a blue fringe on the left and red on the right. */
internal class RingView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val started = SystemClock.uptimeMillis()

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val t = (SystemClock.uptimeMillis() - started) / 1000f
        val w = width.toFloat()
        val cx = w / 2f
        val cy = height / 2f
        val p = t / 4f - floor(t / 4f)
        val grow = if (p < .55f) smooth(p / .55f) else 1f - smooth((p - .55f) / .45f)
        val r = w * (.3f + .08f * grow)
        val stroke = w * .035f
        paint.strokeWidth = stroke
        val shift = stroke * .9f
        paint.color = Color.argb(150, 61, 123, 255)
        c.drawCircle(cx - shift, cy, r, paint)
        paint.color = Color.argb(150, 255, 59, 78)
        c.drawCircle(cx + shift, cy, r, paint)
        paint.color = Color.WHITE
        c.drawCircle(cx, cy, r, paint)
        postInvalidateOnAnimation()
    }

    private fun smooth(x: Float): Float {
        val k = x.coerceIn(0f, 1f)
        return k * k * (3 - 2 * k)
    }
}
