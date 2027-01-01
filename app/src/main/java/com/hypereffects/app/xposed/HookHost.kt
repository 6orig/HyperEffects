package com.hypereffects.app.xposed

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import com.hypereffects.app.BuildConfig
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XSharedPreferences
import de.robv.android.xposed.XposedBridge
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.concurrent.atomic.AtomicInteger

/**
 * Settings as seen from a hooked process. The app hands them over whenever this process checks in;
 * until then LSPosed's shared preferences file is tried, which not every setup makes readable.
 */
class HookConfig {
    @Volatile var fromApp: Bundle? = null
    private val file by lazy { XSharedPreferences(BuildConfig.APPLICATION_ID, "hook_config") }

    private fun file(): XSharedPreferences = synchronized(this) { file.apply { if (hasFileChanged()) reload() } }

    private fun flag(key: String) = fromApp?.getBoolean(key) ?: file().getBoolean(key, false)

    val readable get() = fromApp != null || file().contains("token")
    val enabled get() = flag("enabled")
    val muteSound get() = flag("mute_sound")
    val muteVibration get() = flag("mute_vibration")
    val hideAnimation get() = flag("hide_animation")
    val ringOn get() = flag("fp_ring")
    val ringStyle: String? get() = fromApp?.getString("fp_style") ?: file().getString("fp_style", null)
    val blocked: Set<String>
        get() = fromApp?.let { it.getStringArrayList("blocked").orEmpty().toSet() }
            ?: file().getStringSet("blocked", emptySet()) ?: emptySet()
    val keywords: List<String>
        get() = (fromApp?.getString("keywords") ?: file().getString("keywords", "")).orEmpty()
            .split(',', '\n').map { it.trim().lowercase() }.filter { it.length >= 3 }
}

/** Helpers shared by both hooked processes: safe hooking, reporting and the link back to the app. */
class HookHost(val process: String) {
    val config = HookConfig()
    val hooks = java.util.Collections.synchronizedList(ArrayList<String>())
    val failures = java.util.Collections.synchronizedList(ArrayList<String>())
    val muted = AtomicInteger()
    @Volatile var context: Context? = null

    /** All calls into the app happen here so the host's own threads never wait for us. */
    val worker: Handler by lazy { Handler(HandlerThread("HyperEffects").apply { start() }.looper) }

    fun log(text: String) {
        XposedBridge.log("HyperEffects[$process]: $text")
        call("log", if (process == "android") "system" else "systemui", Bundle().apply { putString("text", text) })
    }

    /**
     * Fire-and-forget call to the app, [then] on the worker thread with the reply. The client is
     * unstable so an app crash can't kill this process, and held for [keepAliveMs] so Android
     * doesn't freeze the app while it is playing a sound.
     */
    fun call(method: String, arg: String? = null, extras: Bundle? = null, keepAliveMs: Long = 0, then: (Bundle?) -> Unit = {}) {
        val ctx = context ?: return
        worker.post {
            try {
                val client = ctx.contentResolver.acquireUnstableContentProviderClient(AUTHORITY)
                if (client == null) {
                    XposedBridge.log("HyperEffects[$process]: app not reachable for \"$method\"")
                    return@post
                }
                val reply = try {
                    client.call(method, arg, extras)
                } finally {
                    if (keepAliveMs > 0) worker.postDelayed({ client.close() }, keepAliveMs) else client.close()
                }
                then(reply)
            } catch (t: Throwable) {
                XposedBridge.log("HyperEffects[$process]: \"$method\" failed: $t")
            }
        }
    }

    /** Runs on the worker thread each time the app sends settings. */
    @Volatile var onConfig: () -> Unit = {}

    /** Checks in with the app: says what is hooked and gets the current settings back. */
    fun report(): Unit = call(
        "report", process,
        Bundle().apply {
            putInt("version", BuildConfig.VERSION_CODE)
            putStringArrayList("hooks", ArrayList(hooks))
            putStringArrayList("failures", ArrayList(failures))
            putInt("muted", muted.get())
            putBoolean("config", runCatching { config.readable }.getOrDefault(false))
        },
    ) { reply ->
        val fresh = reply?.getBundle("config") ?: return@call
        val first = config.fromApp == null
        config.fromApp = fresh
        onConfig()
        if (first) report()
    }

    fun find(loader: ClassLoader, name: String): Class<*>? = try {
        Class.forName(name, false, loader)
    } catch (_: Throwable) {
        null
    }

    /** Hooks every overload in [cls] whose name matches, and records what was hooked. */
    fun hook(cls: Class<*>, label: String, match: (Method) -> Boolean, hook: XC_MethodHook): Int {
        val methods = try {
            cls.declaredMethods.filter { !Modifier.isAbstract(it.modifiers) && match(it) }
        } catch (t: Throwable) {
            failures += "$label: ${t.javaClass.simpleName}"
            return 0
        }
        var n = 0
        for (m in methods) {
            try {
                XposedBridge.hookMethod(m, hook)
                n++
            } catch (t: Throwable) {
                failures += "$label.${m.name}: ${t.javaClass.simpleName}"
            }
        }
        if (n > 0) hooks += "$label (${methods.map { it.name }.distinct().joinToString()})"
        return n
    }

    fun register(ctx: Context, onBroadcast: (Intent) -> Unit, vararg actions: String) {
        val filter = IntentFilter().apply { actions.forEach { addAction(it) } }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                try {
                    onBroadcast(i)
                } catch (t: Throwable) {
                    XposedBridge.log(t)
                }
            }
        }
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            ctx.registerReceiver(receiver, filter, null, worker, Context.RECEIVER_EXPORTED)
        } else {
            ctx.registerReceiver(receiver, filter, null, worker)
        }
    }

    companion object {
        val AUTHORITY: String = Uri.parse("content://${BuildConfig.APPLICATION_ID}.bridge").authority!!
        const val PING = "com.hypereffects.app.PING"
        const val SCAN = "com.hypereffects.app.SCAN"
    }
}

/** Before-hook that swallows its own errors, so a bug here can never surface in the host. */
abstract class SafeHook : XC_MethodHook() {
    abstract fun before(param: MethodHookParam)

    override fun beforeHookedMethod(param: MethodHookParam) {
        try {
            before(param)
        } catch (t: Throwable) {
            XposedBridge.log(t)
        }
    }
}
