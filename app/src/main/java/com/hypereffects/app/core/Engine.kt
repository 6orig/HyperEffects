package com.hypereffects.app.core

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Binder
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import com.hypereffects.app.App
import com.hypereffects.app.MainActivity
import com.hypereffects.app.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

data class HookReport(
    val process: String,
    val version: Int,
    val hooks: List<String>,
    val failures: List<String>,
    val muted: Int,
    val configReadable: Boolean,
)

/** Tracks which engine is listening for the charger and keeps exactly one running. */
object Engine {
    const val SERVER = "android"
    const val SYSTEM_UI = "com.android.systemui"
    const val ACTION_PING = "com.hypereffects.app.PING"
    const val ACTION_SCAN = "com.hypereffects.app.SCAN"

    /** Reports received from the hooks since the last ping, keyed by process. */
    val reports = mutableStateMapOf<String, HookReport>()

    /** When each process last checked in. */
    private val answered = ConcurrentHashMap<String, Long>()
    val scan = mutableStateOf<List<String>?>(null)
    val serviceRunning = mutableStateOf(false)

    private val announced = mutableSetOf<String>()
    private var sentConfig = ""

    /** True when the hooks need to hear about new settings. */
    @Synchronized
    fun hookConfigChanged(b: Bundle): Boolean {
        @Suppress("DEPRECATION")
        val text = b.keySet().sorted().joinToString { "$it=${b.get(it)}" }
        return (text != sentConfig).also { sentConfig = text }
    }

    fun bootCount(context: Context): Int = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)

    fun systemUiAlive(context: Context) = Prefs.systemUiBoot == bootCount(context)
    fun serverAlive(context: Context) = Prefs.serverBoot == bootCount(context)

    fun wantsService(context: Context): Boolean = Prefs.enabled && when (Prefs.engine) {
        "service" -> true
        "lsposed" -> false
        else -> !systemUiAlive(context)
    }

    fun onReport(context: Context, r: HookReport) {
        answered[r.process] = SystemClock.elapsedRealtime()
        reports[r.process] = r
        val boot = bootCount(context)
        if (r.process == SYSTEM_UI) Prefs.systemUiBoot = boot else Prefs.serverBoot = boot
        if (synchronized(announced) { announced.add(r.process) }) {
            AppLog.i("hook", "${label(r.process)} connected, ${r.hooks.size} hooks active")
            r.failures.forEach { AppLog.w("hook", "${label(r.process)}: $it") }
        }
        sync(context)
    }

    fun label(process: String) = if (process == SYSTEM_UI) "SystemUI" else "System framework"

    /** Asks both hooks to check in, and forgets whichever doesn't answer. */
    suspend fun ping(context: Context) = withContext(Dispatchers.Default) {
        val asked = SystemClock.elapsedRealtime()
        fun silent() = listOf(SYSTEM_UI, SERVER).filter { (answered[it] ?: -1) < asked }
        context.sendBroadcast(Intent(ACTION_PING).addFlags(Intent.FLAG_RECEIVER_FOREGROUND))
        for (i in 0 until 20) {
            if (silent().isEmpty()) break
            delay(100)
        }
        silent().forEach { reports.remove(it) }
        if (SYSTEM_UI !in reports) Prefs.systemUiBoot = -1
        if (SERVER !in reports) Prefs.serverBoot = -1
        sync(context)
    }

    /** Starts or stops the fallback service, and applies or undoes the root-only stock sound mute. */
    fun sync(context: Context) {
        val app = context.applicationContext
        val i = Intent(app, ChargeService::class.java)
        if (wantsService(app)) {
            if (!serviceRunning.value) {
                try {
                    app.startForegroundService(i)
                } catch (e: Exception) {
                    AppLog.e("engine", "Android wouldn't start the listener", e)
                }
            }
        } else if (serviceRunning.value) {
            app.stopService(i)
        }
        ChargeHandler.worker.execute { StockSound.sync(app) }
    }
}

/**
 * Without the system framework hook, the stock sound can still be silenced with root by turning off
 * Android's own charging-sound setting. The previous value is kept and put back afterwards.
 */
object StockSound {
    private const val KEY = "charging_sounds_enabled"

    @Synchronized
    fun sync(context: Context) {
        if (!Prefs.rootGranted) return
        val want = Prefs.shouldMuteStock && !Engine.serverAlive(context)
        val backup = Prefs.stockSoundBackup
        if (want && backup.isEmpty()) {
            val old = Root.run("settings get secure $KEY")
            if (!old.ok) return
            if (Root.run("settings put secure $KEY 0").ok) {
                Prefs.stockSoundBackup = old.out.trim().ifEmpty { "null" }
                AppLog.i("sound", "Turned off the stock charging sound through root")
            }
        } else if (!want && backup.isNotEmpty()) {
            val value = backup.toIntOrNull()
            val r = Root.run(if (value == null) "settings delete secure $KEY" else "settings put secure $KEY $value")
            if (r.ok) {
                Prefs.stockSoundBackup = ""
                AppLog.i("sound", "Put the stock charging sound setting back")
            }
        }
    }
}

/** The hooks' only way into the app. Callers are limited to the system, SystemUI, root and ourselves. */
class BridgeProvider : ContentProvider() {
    override fun onCreate(): Boolean {
        // Calls can arrive before Application.onCreate has run.
        App.initOnce(App.instance)
        return true
    }

    private fun allowed(uid: Int): Boolean {
        val appId = uid % 100_000
        if (uid == Process.myUid() || appId == Process.SYSTEM_UID || uid == 0) return true
        return runCatching { context!!.packageManager.getPackageUid(Engine.SYSTEM_UI, 0) % 100_000 == appId }.getOrDefault(false)
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        val ctx = context ?: return null
        if (!allowed(Binder.getCallingUid())) throw SecurityException("Not allowed")
        val id = Binder.clearCallingIdentity()
        try {
            when (method) {
                "power" -> {
                    if (Prefs.engine == "service") return null
                    val launch = ChargeHandler.onPower(ctx, extras?.getBoolean("connected") == true, "LSPosed") ?: return null
                    // Plain values, not an Intent: the hook builds its own from them.
                    return Bundle().apply {
                        putString(ChargeHandler.EXTRA_ANIMATION, launch.animation)
                        putBoolean(ChargeHandler.EXTRA_WAS_OFF, launch.wasOff)
                        putString(ChargeHandler.EXTRA_TOKEN, Prefs.token)
                    }
                }
                "battery" -> ChargeHandler.onBattery(ctx, "LSPosed")
                "report" -> if (extras != null) with(extras) {
                    Engine.onReport(
                        ctx,
                        HookReport(
                            process = arg.orEmpty(),
                            version = getInt("version"),
                            hooks = getStringArrayList("hooks").orEmpty(),
                            failures = getStringArrayList("failures").orEmpty(),
                            muted = getInt("muted"),
                            configReadable = getBoolean("config"),
                        ),
                    )
                    return Bundle().apply { putBundle("config", Prefs.hookConfig()) }
                }
                "log" -> AppLog.i(arg ?: "hook", extras?.getString("text").orEmpty())
                "scan" -> Engine.scan.value = extras?.getStringArrayList("found").orEmpty()
            }
            return Bundle()
        } finally {
            Binder.restoreCallingIdentity(id)
        }
    }

    override fun query(uri: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?) = null
    override fun getType(uri: Uri) = null
    override fun insert(uri: Uri, values: ContentValues?) = null
    override fun delete(uri: Uri, s: String?, a: Array<String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<String>?) = 0
}

/** Fallback engine for when LSPosed isn't available: a foreground service listening for the charger. */
class ChargeService : Service() {
    private val receiver = object : BroadcastReceiver() {
        private var lastKey = ""
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_POWER_CONNECTED, Intent.ACTION_POWER_DISCONNECTED -> {
                    val connected = intent.action == Intent.ACTION_POWER_CONNECTED
                    ChargeHandler.worker.execute {
                        val launch = ChargeHandler.onPower(context, connected, "service") ?: return@execute
                        try {
                            context.startActivity(launch.intent(context))
                        } catch (e: Exception) {
                            AppLog.e("engine", "Couldn't open the animation", e)
                        }
                    }
                }
                Intent.ACTION_BATTERY_CHANGED -> {
                    val key = "${intent.getIntExtra("level", 0)}/${intent.getIntExtra("temperature", 0) / 5}/${intent.getIntExtra("status", 0)}"
                    if (key != lastKey) ChargeHandler.worker.execute { ChargeHandler.onBattery(context, "service") }
                    lastKey = key
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel("engine", "Charger listener", NotificationManager.IMPORTANCE_MIN).apply { setShowBadge(false) },
        )
        val n = Notification.Builder(this, "engine")
            .setSmallIcon(R.drawable.ic_stat_hyper)
            .setContentTitle("Ready for the charger")
            .setContentText("Needed only while LSPosed isn't active")
            .setOngoing(true)
            .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(1, n)
        registerReceiver(
            receiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_POWER_CONNECTED)
                addAction(Intent.ACTION_POWER_DISCONNECTED)
                addAction(Intent.ACTION_BATTERY_CHANGED)
            },
        )
        Engine.serviceRunning.value = true
        AppLog.i("engine", "Service engine started")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Engine.wantsService(this)) stopSelf()
        return START_STICKY
    }

    override fun onDestroy() {
        unregisterReceiver(receiver)
        Engine.serviceRunning.value = false
        AppLog.i("engine", "Service engine stopped")
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}

class BootReceiver : BroadcastReceiver() {
    @SuppressLint("UnsafeProtectedBroadcastReceiver")
    override fun onReceive(context: Context, intent: Intent) {
        Engine.sync(context)
        TempService.sync(context)
        com.hypereffects.app.island.IslandService.sync(context)
        if (Prefs.fpLockOn || Prefs.fpOverlayOn) FingerprintOverlay.start(context)
        // Undo an unconfirmed density change, then put back the tweaks that were on.
        Thread({ Tweaks.reapplyAll() }, "tweaks-boot").start()
    }
}

class EffectTile : TileService() {
    private fun render() {
        qsTile?.apply {
            state = if (Prefs.enabled) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            updateTile()
        }
    }

    override fun onStartListening() = render()

    override fun onClick() {
        Prefs.enabled = !Prefs.enabled
        Engine.sync(this)
        render()
    }
}
