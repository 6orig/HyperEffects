package com.hypereffects.app.core

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Fires when a DPI change was not confirmed in time, and puts the density back. */
class DpiRevertReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val result = goAsync()
        Thread({
            try {
                Tweaks.revertDpi()
            } finally {
                result.finish()
            }
        }, "dpi-revert").start()
    }
}
