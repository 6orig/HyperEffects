package com.hypereffects.app.xposed

import com.hypereffects.app.BuildConfig
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.callbacks.XC_LoadPackage

/** LSPosed entry point, named in assets/xposed_init. */
class HookEntry : IXposedHookLoadPackage {
    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        try {
            when (lpparam.packageName) {
                BuildConfig.APPLICATION_ID -> markActive(lpparam.classLoader)
                "android", "system" -> SystemServerHooks.install(lpparam.classLoader)
                "com.android.systemui" -> if (lpparam.isFirstApplication) SystemUiHooks.install(lpparam.classLoader)
            }
        } catch (t: Throwable) {
            // A module must never take its host process down with it.
            XposedBridge.log("HyperEffects: setup failed in ${lpparam.packageName}")
            XposedBridge.log(t)
        }
    }

    private fun markActive(loader: ClassLoader) {
        val c = Class.forName("com.hypereffects.app.core.ModuleStatus", false, loader)
        c.getField("active").setBoolean(null, true)
        c.getField("apiVersion").setInt(null, XposedBridge.getXposedVersion())
    }
}
