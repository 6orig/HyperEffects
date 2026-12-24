package com.hypereffects.app.core

import android.app.KeyguardManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import com.hypereffects.app.island.Island
import com.hypereffects.app.island.IslandEvent
import com.hypereffects.app.island.IslandService
import com.hypereffects.app.island.Kind

/** How the charging side of the app reaches the island. The island itself is in the island package. */
object IslandOverlay {
    enum class Why { CHARGE, NEWS, TRIAL }

    private val main = Handler(Looper.getMainLooper())

    /** Whether a real charging event belongs to the island right now. */
    fun welcome(context: Context): Boolean =
        Prefs.enabled && Prefs.animationsEnabled && Prefs.islandEnabled &&
            context.getSystemService(PowerManager::class.java).isInteractive && !context.getSystemService(KeyguardManager::class.java).isKeyguardLocked

    /** The island follows the charger by itself, so only a try-out has anything to add. */
    fun show(context: Context, info: BatteryInfo, why: Why = Why.CHARGE) {
        IslandService.sync(context)
        if (why != Why.TRIAL) return
        main.postDelayed({
            Island.post(IslandEvent(Kind.CHARGING, "Charging", info.speedLabel, trailing = "${info.level}%", level = info.level / 100f))
        }, 300)
    }
}
