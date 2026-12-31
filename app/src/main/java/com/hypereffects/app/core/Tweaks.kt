package com.hypereffects.app.core

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.ContextCompat

/**
 * System tweaks. Every change goes through root (`su`) and saves the original value first,
 * so Restore defaults can put it back. Nothing here writes to a system partition.
 *
 * Blocking calls (Root.run) must stay off the main thread.
 */
object Tweaks {
    const val REVERT_SECONDS = 15
    val REFRESH_STEPS = listOf(60, 90, 120, 144)
    val ANIM_VALUES = listOf("0", "0.5", "1.0", "1.5", "2.0")
    val ANIM_LABELS = listOf("Off (0x)", "Faster (0.5x)", "Default (1x)", "Slower (1.5x)", "Slowest (2x)")

    private const val UNSET = "null"
    private const val FILE = "tweak_originals"
    private const val DPI_REQUEST = 4711
    private val SETTING_NS = setOf("global", "secure", "system")
    private val REFRESH_KEYS = listOf(
        "system" to "peak_refresh_rate", "system" to "min_refresh_rate",
        "global" to "peak_refresh_rate", "global" to "min_refresh_rate",
    )
    private val ANIM_KEYS = listOf("window_animation_scale", "transition_animation_scale", "animator_duration_scale")
    private val OVERLAY = Regex("""^\[([x ])\]\s+(\S+)""")
    private val FOCUS = Regex("""\s([A-Za-z][\w.]*)/""")
    private val PHYSICAL = Regex("""Physical density: (\d+)""")
    private val OVERRIDE = Regex("""Override density: (\d+)""")
    private val FPS = Regex("""fps=([0-9]+(?:\.[0-9]+)?)""")

    private lateinit var app: Context

    fun init(context: Context) {
        app = context.applicationContext
    }

    /** What this phone can do. Built off the main thread. */
    data class Caps(
        val rom: String,
        val gesture: String?,
        val pill: String?,
        val rates: List<Int>,
        val refresh: String?,
        val dpi: String?,
        val physDpi: Int?,
    )

    /** Last probe result. Read on the main thread, so it never runs root itself. */
    @Volatile var caps: Caps? = null
        private set

    /** Runs root, so call it off the main thread. Also refreshes [caps]. */
    fun probe(): Caps {
        val rates = supportedRates()
        val phys = physicalDpi()
        return Caps(
            rom = romName(),
            gesture = if (Build.VERSION.SDK_INT < 29) "Needs Android 10 or newer." else null,
            pill = if (pillNamespace() == null) "This ROM has no gesture-pill setting, so it can't be hidden. Nothing was changed." else null,
            rates = rates,
            refresh = if (rates.size < 2) "This panel reports ${if (rates.isEmpty()) "no" else rates.joinToString()} Hz, so there is nothing to switch between." else null,
            dpi = if (phys == null) "Couldn't read the density with wm density." else null,
            physDpi = phys,
        ).also { caps = it }
    }

    // ---- settings helpers -------------------------------------------------------------

    private fun originals() = app.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    private fun settingGet(ns: String, key: String): String =
        Root.run("settings get $ns $key").out.ifBlank { UNSET }

    /** Remembers what a setting was before the first change. Keeps the first value only. */
    private fun save(ns: String, key: String) {
        val k = "$ns.$key"
        if (!originals().contains(k)) originals().edit().putString(k, settingGet(ns, key)).apply()
    }

    /** Writes a setting, saves the original first, and reads it back to confirm. */
    private fun put(ns: String, key: String, value: String): Boolean {
        save(ns, key)
        return Root.run("settings put $ns $key $value").ok && settingGet(ns, key) == value
    }

    /** Puts back every saved entry whose key matches [pred]. Returns false if any write failed. */
    private fun restoreWhere(pred: (String) -> Boolean): Boolean {
        val sp = originals()
        var ok = true
        for (k in sp.all.keys.toList()) {
            if (!pred(k)) continue
            when {
                k.startsWith("overlay.") -> {
                    val pkg = k.removePrefix("overlay.")
                    val on = sp.getString(k, "off") == "on"
                    if (Root.run("cmd overlay ${if (on) "enable" else "disable"} --user 0 $pkg").ok) sp.edit().remove(k).apply()
                    else ok = false
                }
                k.substringBefore('.') in SETTING_NS -> {
                    val ns = k.substringBefore('.')
                    val key = k.substringAfter('.')
                    val v = sp.getString(k, UNSET) ?: UNSET
                    val r = if (v == UNSET) Root.run("settings delete $ns $key") else Root.run("settings put $ns $key $v")
                    if (r.ok) sp.edit().remove(k).apply() else ok = false
                }
            }
        }
        return ok
    }

    private fun prop(key: String): String = runCatching {
        ProcessBuilder("getprop", key).redirectErrorStream(true).start()
            .inputStream.bufferedReader().use { it.readText().trim() }
    }.getOrDefault("")

    fun romName(): String {
        val hyper = prop("ro.mi.os.version.name")
        val miui = prop("ro.miui.ui.version.name")
        return when {
            hyper.isNotEmpty() -> "HyperOS $hyper"
            miui.isNotEmpty() -> "MIUI $miui"
            prop("ro.build.version.oneui").isNotEmpty() -> "One UI"
            else -> Build.MANUFACTURER.replaceFirstChar { it.uppercase() }
        }
    }

    // ---- 1 + 2: gesture navigation and gesture pill ------------------------------------

    /** Re-checks the flag after a reboot, a launcher change, or a ROM reset. */
    fun ensureGesture() {
        if (settingGet("global", "force_fsg_nav_bar") != "1") Root.run("settings put global force_fsg_nav_bar 1")
    }

    /** The gestural navbar overlay, if this ROM ships one: its package and whether it is on. */
    private fun gestureOverlay(): Pair<String, Boolean>? =
        Root.run("cmd overlay list").out.lines().asSequence()
            .mapNotNull { OVERLAY.find(it.trim()) }
            .firstOrNull { m -> m.groupValues[2].let { it.contains("navbar", true) && it.contains("gestur", true) } }
            ?.let { it.groupValues[2] to (it.groupValues[1] == "x") }

    private fun applyGesture(): String? {
        if (!put("global", "force_fsg_nav_bar", "1")) return "Your ROM refused force_fsg_nav_bar."
        gestureOverlay()?.let { (pkg, on) ->
            if (!originals().contains("overlay.$pkg")) originals().edit().putString("overlay.$pkg", if (on) "on" else "off").apply()
            Root.run("cmd overlay enable --user 0 $pkg")
        }
        return null
    }

    fun setGesture(on: Boolean): String? {
        val err = if (on) applyGesture()
        else if (restoreWhere { it == "global.force_fsg_nav_bar" || it.startsWith("overlay.") }) null
        else "Couldn't put the gesture bar back. Try again."
        Prefs.tweakGesture = on && err == null
        syncService()
        return err
    }

    /** Which namespace holds the gesture-pill key on this ROM, or null when it has none. */
    fun pillNamespace(): String? = listOf("global", "secure").firstOrNull { settingGet(it, "hide_gesture_line") != UNSET }

    fun setPill(on: Boolean): String? {
        if (!on) {
            val ok = restoreWhere { it.endsWith(".hide_gesture_line") }
            Prefs.tweakPill = false
            return if (ok) null else "Couldn't restore the gesture pill. Try again."
        }
        val ns = pillNamespace() ?: return "This ROM has no gesture-pill setting."
        if (!put(ns, "hide_gesture_line", "1")) return "Your ROM refused the gesture-pill setting."
        Prefs.tweakPill = true
        return null
    }

    // ---- 3: refresh rate ----------------------------------------------------------------

    /** Rates from the list that the panel reports in `dumpsys display`. */
    fun supportedRates(): List<Int> {
        val seen = FPS.findAll(Root.run("dumpsys display").out)
            .mapNotNull { m -> m.groupValues[1].toDoubleOrNull()?.let { Math.round(it).toInt() } }
            .toSet()
        return REFRESH_STEPS.filter { it in seen }
    }

    fun currentRateHz(): Int = Prefs.tweakRefreshHz.takeIf { it > 0 } ?: supportedRates().maxOrNull() ?: 60

    private fun applyRate(hz: Int): Boolean =
        REFRESH_KEYS.map { (ns, key) -> put(ns, key, hz.toString()) }.all { it }

    /** Used by the service when the front app changes. Returns false if the ROM refused. */
    fun applyRateFor(hz: Int): Boolean = applyRate(hz)

    fun setRefresh(on: Boolean): String? {
        if (!on) {
            val ok = restoreWhere { it.endsWith("refresh_rate") }
            Prefs.tweakRefresh = false
            return if (ok) null else "Couldn't restore the refresh rate. Try again."
        }
        if (!applyRate(currentRateHz())) return "Your ROM refused the refresh rate."
        Prefs.tweakRefresh = true
        syncService()
        return null
    }

    fun setRefreshHz(hz: Int): String? {
        Prefs.tweakRefreshHz = hz
        if (!Prefs.tweakRefresh) return null
        return if (applyRate(hz)) null else "Your ROM refused that rate."
    }

    /** Per-app rates, stored as "package=hz;package=hz". */
    fun appRates(): Map<String, Int> {
        val out = linkedMapOf<String, Int>()
        for (entry in Prefs.tweakAppRates.split(';')) {
            val parts = entry.split('=')
            val hz = parts.getOrNull(1)?.toIntOrNull() ?: continue
            if (parts.size == 2 && parts[0].isNotBlank()) out[parts[0]] = hz
        }
        return out
    }

    fun setAppRate(pkg: String, hz: Int?) {
        val map = appRates().toMutableMap()
        if (hz == null) map.remove(pkg) else map[pkg] = hz
        Prefs.tweakAppRates = map.entries.joinToString(";") { "${it.key}=${it.value}" }
        syncService()
    }

    /** The app in front, from `dumpsys window`. */
    fun focusedPackage(): String? =
        FOCUS.find(Root.run("dumpsys window | grep -m1 mCurrentFocus").out)?.groupValues?.get(1)

    // ---- 4: animation speed -------------------------------------------------------------

    private fun applyAnim(v: String): Boolean = ANIM_KEYS.map { put("global", it, v) }.all { it }

    fun setAnim(on: Boolean): String? {
        if (!on) {
            val ok = restoreWhere { it.startsWith("global.") && it.endsWith("_scale") }
            Prefs.tweakAnim = false
            return if (ok) null else "Couldn't restore the animation speed. Try again."
        }
        if (!applyAnim(Prefs.tweakAnimScale)) return "Your ROM refused the animation speed."
        Prefs.tweakAnim = true
        return null
    }

    fun setAnimScale(v: String) {
        Prefs.tweakAnimScale = v
        if (Prefs.tweakAnim) applyAnim(v)
    }

    // ---- 5: DPI changer with auto-revert ------------------------------------------------

    fun physicalDpi(): Int? = PHYSICAL.find(Root.run("wm density").out)?.groupValues?.get(1)?.toIntOrNull()

    private fun overrideDpi(): Int? = OVERRIDE.find(Root.run("wm density").out)?.groupValues?.get(1)?.toIntOrNull()

    fun dpiPending(): Boolean = originals().getLong("dpi.deadline", 0L) > 0L

    private fun alarm(): AlarmManager = app.getSystemService(AlarmManager::class.java)

    private fun revertIntent(): PendingIntent = PendingIntent.getBroadcast(
        app, DPI_REQUEST, Intent(app, DpiRevertReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Sets the density and schedules the revert. Null on success, otherwise the reason. */
    fun applyDpi(dpi: Int): String? {
        if (dpi !in 120..960) return "Pick a value from 120 to 960."
        val sp = originals()
        if (!sp.contains("dpi.override")) sp.edit().putString("dpi.override", overrideDpi()?.toString() ?: UNSET).apply()
        if (!Root.run("wm density $dpi").ok) return "Changing the density failed on this phone."
        val at = System.currentTimeMillis() + REVERT_SECONDS * 1000L
        sp.edit().putLong("dpi.deadline", at).apply()
        alarm().set(AlarmManager.RTC_WAKEUP, at, revertIntent())
        return null
    }

    /** The user kept the new density. */
    fun confirmDpi() {
        alarm().cancel(revertIntent())
        originals().edit().remove("dpi.deadline").apply()
    }

    private fun resetDpi(): Boolean {
        val ov = originals().getString("dpi.override", UNSET) ?: UNSET
        return if (ov == UNSET) Root.run("wm density reset").ok else Root.run("wm density $ov").ok
    }

    /** Puts the density back, if a change is waiting to be kept or undone. Idempotent. */
    fun revertDpi(): String? {
        if (!dpiPending()) return null
        val ok = resetDpi()
        alarm().cancel(revertIntent())
        originals().edit().remove("dpi.deadline").apply()
        return if (ok) null else "Couldn't put the density back. Run wm density reset as root."
    }

    private fun restoreDpiDefault(): String? {
        if (!dpiPending() && !originals().contains("dpi.override")) return null
        val ok = resetDpi()
        alarm().cancel(revertIntent())
        originals().edit().remove("dpi.deadline").remove("dpi.override").apply()
        return if (ok) null else "Couldn't reset the density. Run wm density reset as root."
    }

    // ---- 6 + shared: service, boot, restore ---------------------------------------------

    fun needsService(): Boolean = Prefs.tweakGesture || (Prefs.tweakRefresh && appRates().isNotEmpty())

    /** Starts the background service when a tweak needs it. The service stops itself when nothing does. */
    fun syncService() {
        if (!needsService()) return
        runCatching { ContextCompat.startForegroundService(app, Intent(app, TweaksService::class.java)) }
    }

    /** Runs at boot and after an update: undoes a density change that was never kept, and re-applies what is on. */
    fun reapplyAll() {
        if (!Root.granted) return
        if (dpiPending()) revertDpi()
        if (Prefs.tweakGesture) applyGesture()
        if (Prefs.tweakPill) setPill(true)
        if (Prefs.tweakRefresh) applyRate(currentRateHz())
        if (Prefs.tweakAnim) applyAnim(Prefs.tweakAnimScale)
        syncService()
    }

    /** Restore defaults: every saved value back, all tweaks off, per-app rates cleared, density reset. */
    fun restoreDefaults(): String? {
        val settingsOk = restoreWhere { true }
        Prefs.tweakGesture = false
        Prefs.tweakPill = false
        Prefs.tweakRefresh = false
        Prefs.tweakAnim = false
        Prefs.tweakAppRates = ""
        val dpiErr = restoreDpiDefault()
        syncService()
        return when {
            !settingsOk -> "Some settings couldn't be put back. Try again."
            dpiErr != null -> dpiErr
            else -> null
        }
    }
}
