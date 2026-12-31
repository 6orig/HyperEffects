package com.hypereffects.app.xposed

import android.content.Context
import android.content.res.AssetFileDescriptor
import android.media.MediaPlayer
import android.media.Ringtone
import android.media.SoundPool
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.system.Os
import de.robv.android.xposed.XC_MethodHook
import java.io.File
import java.io.FileDescriptor
import java.util.Collections
import java.util.WeakHashMap

/**
 * Turns the volume of the stock charging sound down to zero inside a hooked process. It works on the
 * players themselves rather than on one phone maker's code, so it covers skins that play the sound
 * from their own classes. The sound still "plays", which keeps the caller's state machine happy.
 */
class SoundMuter(private val host: HookHost) {
    private val players = Collections.synchronizedMap(WeakHashMap<Any, String>())
    private val pools = Collections.synchronizedMap(WeakHashMap<Any, MutableMap<Int, String>>())

    /** Set while the system's own charging feedback runs; anything played then is the stock sound. */
    val insideStockFeedback = ThreadLocal<Boolean>()

    private fun isStock(source: String?) =
        insideStockFeedback.get() == true || StockSoundFilter.matches(source, host.config.keywords)

    private var lastNote = 0L

    private fun note(source: String) {
        // A Ringtone starts a MediaPlayer underneath; count the pair once.
        val now = SystemClock.elapsedRealtime()
        if (now - lastNote < 1000) return
        lastNote = now
        host.muted.incrementAndGet()
        host.log("Muted the stock charging sound ($source)")
        host.report()
    }

    fun install() {
        host.hook(Ringtone::class.java, "Ringtone", { it.name == "play" }, object : SafeHook() {
            override fun before(param: MethodHookParam) {
                if (!host.config.muteSound) return
                val source = ringtoneSource(param.thisObject)
                if (isStock(source)) {
                    (param.thisObject as Ringtone).volume = 0f
                    players[param.thisObject] = source ?: "ringtone"
                    note(source ?: "ringtone")
                }
            }
        })
        host.hook(MediaPlayer::class.java, "MediaPlayer", { it.name == "setDataSource" }, object : SafeHook() {
            override fun before(param: MethodHookParam) {
                val source = param.args.firstNotNullOfOrNull { describe(it) }
                if (isStock(source)) players[param.thisObject] = source ?: "player"
            }
        })
        host.hook(MediaPlayer::class.java, "MediaPlayer", { it.name == "reset" }, object : SafeHook() {
            override fun before(param: MethodHookParam) {
                players.remove(param.thisObject)
            }
        })
        host.hook(MediaPlayer::class.java, "MediaPlayer", { it.name == "start" && it.parameterCount == 0 }, object : SafeHook() {
            override fun before(param: MethodHookParam) {
                val source = players[param.thisObject] ?: return
                if (!host.config.muteSound) return
                (param.thisObject as MediaPlayer).setVolume(0f, 0f)
                note(source)
            }
        })
        host.hook(MediaPlayer::class.java, "MediaPlayer", { it.name == "setVolume" }, object : SafeHook() {
            override fun before(param: MethodHookParam) {
                if (param.thisObject !in players || !host.config.muteSound) return
                for (i in param.args.indices) if (param.args[i] is Float) param.args[i] = 0f
            }
        })
        host.hook(SoundPool::class.java, "SoundPool", { it.name == "load" }, object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                try {
                    val id = param.result as? Int ?: return
                    val source = describeLoad(param.args) ?: return
                    if (StockSoundFilter.matches(source, host.config.keywords)) {
                        pools.getOrPut(param.thisObject) { Collections.synchronizedMap(HashMap()) }[id] = source
                    }
                } catch (_: Throwable) {
                }
            }
        })
        host.hook(SoundPool::class.java, "SoundPool", { it.name == "play" && it.parameterCount == 6 }, object : SafeHook() {
            override fun before(param: MethodHookParam) {
                val source = pools[param.thisObject]?.get(param.args[0] as Int) ?: return
                if (!host.config.muteSound) return
                param.args[1] = 0f
                param.args[2] = 0f
                note(source)
            }
        })
    }

    private fun ringtoneSource(r: Any): String? {
        for (name in listOf("mUri", "mSoundUri")) {
            runCatching { r.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(r) as? Uri }.getOrNull()?.let { return it.toString() }
        }
        return runCatching { r.javaClass.getMethod("getUri").invoke(r)?.toString() }.getOrNull()
    }

    private fun describe(arg: Any?): String? = when (arg) {
        is String -> arg
        is Uri -> arg.toString()
        is AssetFileDescriptor -> path(arg.fileDescriptor)
        is FileDescriptor -> path(arg)
        else -> null
    }

    private fun path(fd: FileDescriptor): String? = runCatching {
        ParcelFileDescriptor.dup(fd).use { Os.readlink("/proc/self/fd/${it.fd}") }
    }.getOrNull()?.takeIf { File(it).extension != "apk" }

    private fun describeLoad(args: Array<Any?>): String? {
        val ctx = args.getOrNull(0)
        val res = args.getOrNull(1)
        if (ctx is Context && res is Int) return "res:/" + runCatching { ctx.resources.getResourceEntryName(res) }.getOrNull()
        return args.firstNotNullOfOrNull { describe(it) }
    }
}
