package com.hypereffects.app.core

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.FrameLayout

/** Shows the ring over the lock screen, the way the charging animation does. Closes by itself. */
class FingerprintLockActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        val size = (resources.displayMetrics.density * 96).toInt()
        val screen = resources.displayMetrics.heightPixels
        val top = (screen * Prefs.fpYPercent / 100f - size / 2f).toInt().coerceAtLeast(0)
        val root = FrameLayout(this)
        root.addView(
            RingView(this),
            FrameLayout.LayoutParams(size, size, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = top },
        )
        setContentView(root)
        Handler(Looper.getMainLooper()).postDelayed({ finish() }, 3500)
    }
}
