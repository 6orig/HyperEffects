package com.hypereffects.app.xposed

import android.content.Context
import android.content.Intent
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import java.util.concurrent.atomic.AtomicBoolean

/**
 * System framework side. Android plays the stock charging sound from here, in
 * PowerManagerService's Notifier, so this is where it is silenced.
 */
object SystemServerHooks {
    private val installed = AtomicBoolean()
    private val ready = AtomicBoolean()

    fun install(loader: ClassLoader) {
        if (!installed.compareAndSet(false, true)) return
        val host = HookHost("android")
        val muter = SoundMuter(host)
        muter.install()

        val notifier = host.find(loader, "com.android.server.power.Notifier")
        if (notifier == null) {
            host.failures += "Power notifier not found"
        } else {
            // playChargingStartedFeedback on Android 9+, playChargingStartedSound and friends before and on some skins.
            val n = host.hook(notifier, "Notifier", { it.name.startsWith("play") && it.name.contains("Charging") }, object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    try {
                        val sound = host.config.muteSound
                        val vibration = host.config.muteVibration
                        val name = (param.method as java.lang.reflect.Method).name
                        when {
                            sound && vibration || vibration && name.contains("Vibration") -> {
                                param.result = null
                                if (sound) host.muted.incrementAndGet()
                                host.log("Skipped the stock charging feedback")
                                host.report()
                            }
                            sound -> muter.insideStockFeedback.set(true)
                        }
                    } catch (t: Throwable) {
                        XposedBridge.log(t)
                    }
                }

                override fun afterHookedMethod(param: MethodHookParam) = muter.insideStockFeedback.remove()
            })
            if (n == 0) host.failures += "No charging sound method in the power notifier"
        }

        val ams = host.find(loader, "com.android.server.am.ActivityManagerService")
        if (ams != null) {
            host.hook(ams, "ActivityManager", { it.name == "systemReady" }, object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    if (ready.compareAndSet(false, true)) runCatching { connect(host) }.onFailure { XposedBridge.log(it) }
                }
            })
        }
        XposedBridge.log("HyperEffects: system framework ready, hooks ${host.hooks}, problems ${host.failures}")
    }

    private fun connect(host: HookHost) {
        val at = Class.forName("android.app.ActivityThread")
        val thread = at.getMethod("currentActivityThread").invoke(null)
        val ctx = at.getMethod("getSystemContext").invoke(thread) as Context
        host.context = ctx
        host.register(ctx, { host.report() }, HookHost.PING, Intent.ACTION_USER_UNLOCKED, Intent.ACTION_BOOT_COMPLETED)
    }
}
