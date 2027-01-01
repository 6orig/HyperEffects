package com.hypereffects.app.xposed

import android.app.Application
import android.app.Instrumentation
import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import android.os.Bundle
import android.os.Process
import android.os.UserHandle
import com.hypereffects.app.BuildConfig
import dalvik.system.DexFile
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import java.lang.reflect.Modifier
import java.util.concurrent.atomic.AtomicBoolean

/**
 * SystemUI side. Notices the charger, asks the app what to do and opens the animation (SystemUI is
 * allowed to do that over the lock screen), and hides the stock charging animation.
 */
object SystemUiHooks {
    private val installed = AtomicBoolean()

    /** Stock animations by class. Classes a phone doesn't have are skipped. */
    private val stockAnimations = listOf(
        "com.android.systemui.charging.WirelessChargingAnimation" to setOf("show"),
        "com.android.systemui.charging.WiredChargingRippleController" to setOf("startRipple", "startRippleWithDebounce"),
        // HyperOS and MIUI
        "com.android.keyguard.charge.MiuiChargeController" to
            setOf("showChargeAnimation", "showWirelessChargeAnimation", "showWiredChargeAnimation", "showRapidChargeAnimation", "startContainerAnimation"),
        "com.android.keyguard.charge.container.MiuiChargeContainerView" to setOf("startContainerAnimation"),
        "com.android.keyguard.charge.MiuiChargeAnimationView" to setOf("startChargeAnimation", "startContainerAnimation"),
        "com.miui.charge.MiuiChargeController" to
            setOf("showChargeAnimation", "showWirelessChargeAnimation", "showWiredChargeAnimation", "showRapidChargeAnimation"),
        "com.miui.charge.container.MiuiChargeContainerView" to setOf("startContainerAnimation"),
        "com.miui.charge.view.MiuiChargeAnimationView" to setOf("startChargeAnimation", "startContainerAnimation"),
    )

    fun install(loader: ClassLoader) {
        if (!installed.compareAndSet(false, true)) return
        val host = HookHost("com.android.systemui")
        SoundMuter(host).install()

        val hide = object : SafeHook() {
            override fun before(param: MethodHookParam) {
                if (!host.config.hideAnimation) return
                param.result = null
                host.log("Hid the stock charging animation")
            }
        }
        for ((name, methods) in stockAnimations) {
            val cls = host.find(loader, name) ?: continue
            host.hook(cls, cls.simpleName, { it.returnType == Void.TYPE && it.name in methods }, hide)
        }
        installUserBlocks(host, loader)

        val ring = FingerprintHooks(host)
        runCatching { ring.install(loader) }.onFailure { host.failures += "Fingerprint ring: ${it.javaClass.simpleName}" }

        val started = AtomicBoolean()
        XposedBridge.hookAllMethods(Instrumentation::class.java, "callApplicationOnCreate", object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                if (!started.compareAndSet(false, true)) return
                try {
                    connect(host, param.args[0] as Application, loader, ring)
                } catch (t: Throwable) {
                    XposedBridge.log(t)
                }
            }
        })
        XposedBridge.log("HyperEffects: SystemUI ready, hooks ${host.hooks}, problems ${host.failures}")
    }

    private val userBlocks = HashSet<String>()

    /** Methods the user picked in the hook finder, for skins this module doesn't know. */
    @Synchronized
    private fun installUserBlocks(host: HookHost, loader: ClassLoader) {
        for (entry in host.config.blocked) {
            if (!userBlocks.add(entry)) continue
            val (name, method) = entry.split('#').takeIf { it.size == 2 } ?: continue
            val cls = host.find(loader, name)
            val n = cls?.let {
                host.hook(it, "Yours: ${it.simpleName}", { m -> m.returnType == Void.TYPE && m.name == method }, object : SafeHook() {
                    override fun before(param: MethodHookParam) {
                        if (host.config.enabled && entry in host.config.blocked) param.result = null
                    }
                })
            } ?: 0
            if (n == 0) host.failures += "$entry no longer exists"
        }
    }

    private fun connect(host: HookHost, app: Application, loader: ClassLoader, ring: FingerprintHooks) {
        host.context = app
        host.onConfig = {
            installUserBlocks(host, loader)
            ring.refresh(app)
        }
        runCatching { ring.listen(app) }
        var lastKey = ""
        host.register(app, { i ->
            when (i.action) {
                Intent.ACTION_POWER_CONNECTED, Intent.ACTION_POWER_DISCONNECTED -> {
                    // Without settings yet, let the app decide.
                    if (host.config.enabled || !host.config.readable) onPower(host, app, i.action == Intent.ACTION_POWER_CONNECTED)
                }
                Intent.ACTION_BATTERY_CHANGED -> {
                    if (i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) == 0) return@register
                    val key = "${i.getIntExtra(BatteryManager.EXTRA_LEVEL, 0)}/${i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10}/${i.getIntExtra(BatteryManager.EXTRA_STATUS, 0)}"
                    if (key != lastKey && host.config.enabled) host.call("battery", keepAliveMs = 15_000)
                    lastKey = key
                }
                HookHost.PING, Intent.ACTION_USER_UNLOCKED -> host.report()
                HookHost.SCAN -> scan(host, app, loader)
            }
        }, Intent.ACTION_POWER_CONNECTED, Intent.ACTION_POWER_DISCONNECTED, Intent.ACTION_BATTERY_CHANGED, HookHost.PING, HookHost.SCAN, Intent.ACTION_USER_UNLOCKED)
        host.report()
    }

    private fun onPower(host: HookHost, ctx: Context, connected: Boolean) {
        host.call("power", extras = Bundle().apply { putBoolean("connected", connected) }, keepAliveMs = 60_000) { reply ->
            val animation = reply?.getString("animation") ?: return@call
            val intent = Intent()
                .setClassName(BuildConfig.APPLICATION_ID, "com.hypereffects.app.ChargeActivity")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
                .putExtra("animation", animation)
                .putExtra("was_off", reply.getBoolean("was_off"))
                .putExtra("token", reply.getString("token"))
            try {
                Context::class.java.getMethod("startActivityAsUser", Intent::class.java, UserHandle::class.java)
                    .invoke(ctx, intent, Process.myUserHandle())
            } catch (_: ReflectiveOperationException) {
                ctx.startActivity(intent)
            }
        }
    }

    /** Lists methods in SystemUI that look like they start a charging animation. */
    private fun scan(host: HookHost, ctx: Context, loader: ClassLoader) {
        val found = ArrayList<String>()
        val start = Regex("^(show|start|play|animate|begin|trigger).*")
        val info = ctx.applicationInfo
        for (apk in listOf(info.sourceDir) + info.splitSourceDirs.orEmpty()) {
            @Suppress("DEPRECATION") // still the only way to list class names
            val dex = runCatching { DexFile(apk) }.getOrNull() ?: continue
            for (name in dex.entries()) {
                if (found.size >= 300) break
                if (!name.contains("charg", ignoreCase = true) || name.contains("\$\$") || name.contains("Lambda")) continue
                val cls = host.find(loader, name) ?: continue
                runCatching {
                    cls.declaredMethods
                        .filter { it.returnType == Void.TYPE && !Modifier.isAbstract(it.modifiers) && start.matches(it.name) }
                        .map { "$name#${it.name}" }.distinct()
                }.getOrNull()?.let(found::addAll)
            }
            runCatching { dex.close() }
        }
        found.sort()
        host.call("scan", extras = Bundle().apply { putStringArrayList("found", found) })
    }
}
