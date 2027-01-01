package com.hypereffects.app.core

import android.Manifest
import android.app.ActivityManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.StatFs
import android.provider.Settings
import com.hypereffects.app.BuildConfig
import com.hypereffects.app.render.Presets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

enum class Health { OK, INFO, WARN, FAIL }

/** One thing that was checked. [fix] returns a message for the user, or null if it speaks for itself. */
class Check(
    val title: String,
    val detail: String,
    val health: Health,
    val fixLabel: String? = null,
    val auto: Boolean = false,
    val fix: (suspend (Context) -> String?)? = null,
)

object Diagnostics {
    internal fun open(action: String, withPackage: Boolean = true): suspend (Context) -> String? = { c ->
        val i = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (withPackage) i.data = Uri.parse("package:${c.packageName}")
        runCatching { c.startActivity(i) }.exceptionOrNull()?.let { "This phone doesn't have that settings page" }
    }

    /** Uses root when it's there, otherwise opens the matching settings page. */
    internal fun grant(action: String, withPackage: Boolean = true): suspend (Context) -> String? = { c ->
        if (Root.granted) withContext(Dispatchers.IO) { Root.grantAll(c); null } else open(action, withPackage)(c)
    }

    suspend fun run(context: Context): List<Check> {
        Engine.ping(context)
        return withContext(Dispatchers.IO) { checks(context) }
    }

    private fun checks(c: Context): List<Check> = buildList {
        val rooted = Root.granted
        val ui = Engine.reports[Engine.SYSTEM_UI]
        val server = Engine.reports[Engine.SERVER]
        val serviceMode = Prefs.engine == "service"

        // Basics
        add(
            if (Prefs.enabled) Check("Charging mode", "On", Health.OK)
            else Check("Charging mode", "Off, so nothing happens when you plug in", Health.FAIL, "Turn on", true) { Prefs.enabled = true; Engine.sync(it); null },
        )
        if (Prefs.crashCount >= 3) add(
            Check("Safe mode", "\"${Presets.nameOf(Prefs.animation)}\" crashed three times, so Ripple Bloom is used instead", Health.FAIL, "Try again", true) { Prefs.crashCount = 0; null },
        )

        // Engines
        add(
            when {
                ModuleStatus.active -> Check("LSPosed module", "Loaded, API ${ModuleStatus.apiVersion}", Health.OK)
                ui != null || server != null -> Check("LSPosed module", "Hooks are answering", Health.OK)
                serviceMode -> Check("LSPosed module", "Not used, you chose the background service", Health.INFO)
                else -> Check("LSPosed module", "Not active. Turn on HyperEffects in LSPosed, tick System framework and SystemUI, then reboot. Until then the background service does the work.", Health.WARN)
            },
        )
        add(hookCheck(ui, Engine.SYSTEM_UI, "Detects the charger and opens the animation", rooted, "Restart SystemUI") {
            Root.sh("killall com.android.systemui || pkill -f com.android.systemui").let { r -> if (r.ok) "SystemUI is restarting" else "Couldn't restart SystemUI: ${r.out}" }
        })
        add(hookCheck(server, Engine.SERVER, "Mutes the stock charging sound", rooted, "Reboot") { Root.sh("svc power reboot || reboot"); null })
        if ((ui != null || server != null) && listOfNotNull(ui, server).any { !it.configReadable }) add(
            Check("Settings reach the hooks", "The hooks haven't received your settings, so they stay idle", Health.FAIL, "Send again", true) { Prefs.syncHooks(force = true); Engine.ping(it); "Settings sent. Reboot if this comes back." },
        )
        (ui?.failures.orEmpty() + server?.failures.orEmpty()).takeIf { it.isNotEmpty() }?.let { add(Check("Hook details", it.joinToString("\n"), Health.INFO)) }
        if (Engine.wantsService(c)) add(
            if (Engine.serviceRunning.value) Check("Background service", "Listening for the charger", Health.OK)
            else Check("Background service", "Should be running but isn't", Health.FAIL, "Start", true) { Engine.sync(it); null },
        )

        // Permissions
        add(
            when (Root.state.value) {
                Root.State.GRANTED -> Check("Root", "Granted", Health.OK)
                else -> Check("Root", "Not granted. Needed for one-tap fixes, and to mute the stock sound without LSPosed.", Health.INFO, "Ask for root") { if (Root.request()) null else "No root access. Allow HyperEffects in your root manager." }
            },
        )
        val needsOverlay = Engine.wantsService(c) || Prefs.unlockedMode == "pill" || IslandStore.values.b("after_full")
        add(
            if (Settings.canDrawOverlays(c)) Check("Display over other apps", "Allowed", Health.OK)
            else Check("Display over other apps", if (needsOverlay) "Android won't let the animation open without this" else "Only needed for the island and the background service", if (needsOverlay) Health.FAIL else Health.INFO, "Allow", rooted, grant(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)),
        )
        if (Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) add(
            Check("Notifications", "Off, so battery alerts can't be shown", if (Prefs.limitAlert || Prefs.heatAlert || Prefs.slowAlert) Health.WARN else Health.INFO, "Allow", rooted) { ctx ->
                if (Root.granted) withContext(Dispatchers.IO) { Root.grantAll(ctx) }
                else ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                null
            },
        )
        add(
            if (c.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(c.packageName)) Check("Battery optimisation", "Unrestricted", Health.OK)
            else Check("Battery optimisation", "Android may put the app to sleep and delay the effect", Health.WARN, "Allow", rooted, grant(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)),
        )
        if (c.getSystemService(ActivityManager::class.java).isBackgroundRestricted) add(
            Check("Background activity", "Restricted by Android, which stops the service engine", Health.FAIL, "Allow", rooted, grant(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)),
        )
        if (listOf("xiaomi", "redmi", "poco").any { Build.MANUFACTURER.equals(it, true) || Build.BRAND.equals(it, true) }) add(
            Check("HyperOS permissions", "Allow \"Show on Lock screen\", \"Display pop-up windows while running in the background\" and Autostart", Health.INFO, "Allow", rooted) { ctx ->
                if (Root.granted) withContext(Dispatchers.IO) { Root.grantAll(ctx); "Allowed through root" }
                else runCatching {
                    ctx.startActivity(Intent("miui.intent.action.APP_PERM_EDITOR").putExtra("extra_pkgname", ctx.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    null
                }.getOrElse { open(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)(ctx) }
            },
        )

        // Files
        for ((label, ref) in listOf("Animation" to Prefs.animation, "Plug-in sound" to Prefs.soundConnect)) {
            val custom = ref.startsWith("file:")
            if (custom && MediaLibrary.file(ref) == null) add(
                Check(label, "The file you chose is missing", Health.FAIL, "Use the default", true) { if (label == "Animation") Prefs.animation = "preset:liquid_glass" else Prefs.soundConnect = "builtin:glass"; null },
            ) else add(Check(label, if (label == "Animation") Presets.nameOf(ref) else SoundPlayer.name(ref), Health.OK))
        }
        val free = StatFs(c.filesDir.path).availableBytes
        if (free < 100L shl 20) add(Check("Storage", "Only ${formatSize(free)} free, importing files may fail", Health.WARN))

        // The see-through background
        if (Behind.wanted) add(
            when {
                Behind.systemBlur(c) -> Check("Background blur", "Android blurs what's behind the animation", Health.OK)
                Build.VERSION.SDK_INT >= 31 && Settings.Global.getInt(c.contentResolver, "disable_window_blurs", 0) == 1 ->
                    Check("Background blur", "Window blurs are turned off in Developer options", Health.WARN, "Turn on", rooted) {
                        if (Root.granted) Root.sh("settings put global disable_window_blurs 0").let { r -> if (r.ok) null else r.out }
                        else open(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)(it)
                    }
                rooted -> Check("Background blur", "Android isn't blurring right now, so a picture of the screen is blurred through root", Health.OK)
                c.getSystemService(PowerManager::class.java).isPowerSaveMode -> Check("Background blur", "Battery saver has turned blur off, so the background is only darkened", Health.INFO)
                else -> Check("Background blur", "This phone can't blur windows, so the background is only darkened. With root it can be blurred too.", Health.INFO, "Ask for root") { if (Root.request()) null else "No root access. Allow HyperEffects in your root manager." }
            },
        )

        // Sound
        val am = c.getSystemService(AudioManager::class.java)
        val stream = SoundPlayer.streamType()
        val vol = am.getStreamVolume(stream)
        val max = am.getStreamMaxVolume(stream).coerceAtLeast(1)
        if (Prefs.soundConnect != "silent" && Prefs.soundConnect != "stock") {
            add(
                when {
                    Prefs.volume < .05f -> Check("Volume", "The volume slider in Sound is at zero", Health.FAIL, "Set to full", true) { Prefs.volume = 1f; null }
                    vol == 0 && !Prefs.forceVolume -> Check("Volume", "The phone's ${Prefs.stream} volume is at zero", Health.FAIL, "Turn up", true) { am.setStreamVolume(stream, (max * .5f).roundToInt(), 0); null }
                    else -> Check("Volume", "${Prefs.stream.replaceFirstChar { it.uppercase() }} at ${vol * 100 / max}%", Health.OK)
                },
            )
            if (am.ringerMode != AudioManager.RINGER_MODE_NORMAL && Prefs.respectSilent) add(
                Check("Silent mode", "The phone is on silent, so your sound won't play", Health.WARN, "Play anyway") { Prefs.respectSilent = false; null },
            )
            if (c.getSystemService(NotificationManager::class.java).currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL && Prefs.stream != "media" && Prefs.stream != "alarm") add(
                Check("Do Not Disturb", "On, and it silences ${Prefs.stream} sounds", Health.WARN, "Use media volume") { Prefs.stream = "media"; null },
            )
        }
        add(
            when {
                !Prefs.shouldMuteStock -> Check("Stock sound", "Left on, as you chose", Health.INFO)
                server != null -> Check("Stock sound", "Muted by LSPosed, ${server.muted + (ui?.muted ?: 0)} times since boot", Health.OK)
                Prefs.stockSoundBackup.isNotEmpty() -> Check("Stock sound", "Turned off through root", Health.OK)
                rooted -> Check("Stock sound", "Still on", Health.WARN, "Mute with root", true) { ctx -> withContext(Dispatchers.IO) { StockSound.sync(ctx) }; null }
                else -> Check("Stock sound", "You'll hear both sounds until LSPosed is active or root is granted", Health.WARN)
            },
        )

        // Rules that would stop it at this very moment
        val now = Rules.decide(ChargeHandler.situation(c, BatteryInfo.read(c)))
        add(
            if (Prefs.enabled && now.notes.isNotEmpty()) Check("Your conditions", "If you plugged in now: ${now.notes.joinToString(", ").lowercase()}", Health.INFO)
            else Check("Your conditions", "Nothing is holding the effect back right now", Health.OK),
        )
    }

    private fun hookCheck(r: HookReport?, process: String, job: String, rooted: Boolean, action: String, fix: suspend () -> String?): Check {
        val name = "${Engine.label(process)} hook"
        val button = action.takeIf { rooted }
        return when {
            r == null -> Check(name, "Not answering. $job.", if (Prefs.engine == "service") Health.INFO else Health.WARN, button.takeIf { ModuleStatus.active }) { fix() }
            r.version != BuildConfig.VERSION_CODE -> Check(name, "Still running the version from before the update", Health.WARN, button) { fix() }
            else -> Check(name, "Active, ${r.hooks.size} hook points", Health.OK)
        }
    }

    /** Unplugs and replugs the charger as far as Android is concerned, exercising the real path end to end. */
    suspend fun realPlugTest(): String {
        val before = System.currentTimeMillis()
        val r = Root.sh("cmd battery unplug; sleep 3; cmd battery set ac 1; sleep 4; cmd battery reset", 30)
        val seen = AppLog.lines.value.lastOrNull { it.time >= before && it.text.startsWith("Charger connected") }
        return when {
            !r.ok -> "Android refused the simulated charger: ${r.out}"
            seen == null -> "The charger was simulated but nothing noticed. Check the hooks and the background service above."
            else -> "It works. ${seen.text}"
        }
    }

    suspend fun report(context: Context): String {
        val checks = run(context)
        return buildString {
            appendLine("HyperEffects ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            appendLine("${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), ${Build.DISPLAY}")
            appendLine("Engine: ${Prefs.engine}, module active: ${ModuleStatus.active}, root: ${Root.state.value}")
            appendLine("\nChecks")
            checks.forEach { appendLine("[${it.health}] ${it.title}: ${it.detail}") }
            Engine.reports.values.forEach { r ->
                appendLine("\nHooks in ${r.process}")
                r.hooks.forEach { appendLine("  $it") }
            }
            appendLine("\nSettings\n${Prefs.export().getJSONObject("settings").toString(2)}")
            appendLine("\nLog")
            AppLog.lines.value.takeLast(150).forEach { appendLine(it.format()) }
        }
    }
}
