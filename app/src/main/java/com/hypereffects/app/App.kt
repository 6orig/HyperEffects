package com.hypereffects.app

import android.app.Application
import com.hypereffects.app.core.AppLog
import com.hypereffects.app.core.History
import com.hypereffects.app.core.MediaLibrary
import com.hypereffects.app.core.Prefs
import com.hypereffects.app.core.Projects
import com.hypereffects.app.core.Root
import com.hypereffects.app.core.SoundPlayer
import com.hypereffects.app.core.Tweaks

class App : Application() {
    override fun attachBaseContext(base: android.content.Context) {
        super.attachBaseContext(base)
        instance = this
    }

    override fun onCreate() {
        super.onCreate()
        initOnce(this)
    }

    companion object {
        lateinit var instance: App
            private set

        private var ready = false

        /** Providers are created before [onCreate], so whoever comes first sets things up. */
        @Synchronized
        fun initOnce(app: App) {
            if (ready) return
            ready = true
            AppLog.init(app)
            Prefs.init(app)
            // The ring service doesn't outlive the process, so the switch must not say it does.
            Prefs.fpOverlayOn = false
            Tweaks.init(app)
            MediaLibrary.init(app)
            Projects.init(app)
            History.init(app)
            if (Prefs.rootGranted) Root.state.value = Root.State.GRANTED
            SoundPlayer.restoreVolume(app)

            val previous = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { t, e ->
                AppLog.crash(e)
                if (ChargeActivity.current?.get() != null) {
                    Prefs.crashCount += 1
                    Prefs.flush()
                }
                previous?.uncaughtException(t, e)
            }
        }
    }
}
