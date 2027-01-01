package com.hypereffects.app.core

import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/**
 * One Quick Settings tile per system tweak. Tiles run root in a background thread, so the tile
 * shows as unavailable when root isn't granted or the feature isn't supported here.
 */
abstract class TweakTile : TileService() {
    /** Whether the feature is on. */
    abstract fun isOn(): Boolean
    /** Whether the feature can be used here, and the reason when it can't. */
    abstract fun support(): String?
    /** Turns the feature on or off. Returns an error message, or null on success. */
    abstract fun set(on: Boolean): String?

    private fun render() {
        val tile = qsTile ?: return
        // Subtitles exist from Android 10 (API 29); minSdk is 28, so guard them.
        fun sub(text: String) { if (Build.VERSION.SDK_INT >= 29) tile.subtitle = text }
        when {
            !Root.granted -> {
                tile.state = Tile.STATE_UNAVAILABLE
                sub("Needs root")
            }
            support() != null -> {
                tile.state = Tile.STATE_UNAVAILABLE
                sub("Not supported")
            }
            else -> {
                tile.state = if (isOn()) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
                sub(if (isOn()) "On" else "Off")
            }
        }
        tile.updateTile()
    }

    override fun onStartListening() = render()

    override fun onClick() {
        Thread({
            // Probe here, off the main thread, so the support check is current.
            if (Root.granted) Tweaks.probe()
            if (Root.granted && support() == null) {
                val err = set(!isOn())
                if (err != null) AppLog.i("tweaks", err)
            }
            render()
        }, "tweak-tile").start()
    }
}

class GestureTile : TweakTile() {
    override fun isOn() = Prefs.tweakGesture
    override fun support(): String? = Tweaks.caps?.gesture
    override fun set(on: Boolean) = Tweaks.setGesture(on)
}

class PillTile : TweakTile() {
    override fun isOn() = Prefs.tweakPill
    override fun support(): String? = Tweaks.caps?.pill
    override fun set(on: Boolean) = Tweaks.setPill(on)
}

class RefreshTile : TweakTile() {
    override fun isOn() = Prefs.tweakRefresh
    override fun support(): String? = Tweaks.caps?.refresh
    override fun set(on: Boolean) = Tweaks.setRefresh(on)
}

class AnimTile : TweakTile() {
    override fun isOn() = Prefs.tweakAnim
    override fun support(): String? = null
    override fun set(on: Boolean) = Tweaks.setAnim(on)
}
