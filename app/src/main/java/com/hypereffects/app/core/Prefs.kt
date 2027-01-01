package com.hypereffects.app.core

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import androidx.compose.runtime.mutableStateOf
import com.hypereffects.app.render.RingStyle
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/** Set by [com.hypereffects.app.xposed.HookEntry] when LSPosed loads the module into this app. */
object ModuleStatus {
    @JvmField @Volatile var active = false
    @JvmField @Volatile var apiVersion = 0
}

/**
 * Every user setting. Values are Compose state, so screens recompose on change, and are written
 * through to disk. The few values the hooks need are mirrored to a world-readable file.
 */
object Prefs {
    const val HOOK_FILE = "hook_config"

    private var sp: SharedPreferences? = null
    private lateinit var app: Context
    private val registry = linkedMapOf<String, Pref<*>>()
    private var loading = false
    private var written = false

    /** True when the hooks can read our settings through LSPosed's shared preferences. */
    val hookConfigShared = mutableStateOf(false)

    class Pref<T : Any>(val key: String, val default: T, val exported: Boolean) : ReadWriteProperty<Any?, T> {
        private val state = mutableStateOf(default)
        override fun getValue(thisRef: Any?, property: KProperty<*>): T = state.value
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: T) = set(value)

        fun set(value: T) {
            state.value = value
            write(key, value)
            if (!loading && exported) syncHooks()
        }

        @Suppress("UNCHECKED_CAST")
        internal fun load(sp: SharedPreferences) {
            if (!sp.contains(key)) {
                state.value = default
                return
            }
            // A value of the wrong type (hand-edited backup) falls back to the default.
            state.value = runCatching {
                when (default) {
                    is Boolean -> sp.getBoolean(key, default)
                    is Int -> sp.getInt(key, default)
                    is Long -> sp.getLong(key, default)
                    is Float -> sp.getFloat(key, default)
                    is String -> sp.getString(key, default)
                    else -> sp.getStringSet(key, emptySet())!!.toSet()
                } as T
            }.getOrDefault(default)
        }

        internal fun toJson(): Any = when (val v = state.value) {
            is Set<*> -> JSONArray(v.toList())
            is Float -> v.toDouble()
            else -> v
        }

        @Suppress("UNCHECKED_CAST")
        internal fun fromJson(o: JSONObject) {
            if (!o.has(key)) return
            val v: Any = when (default) {
                is Boolean -> o.getBoolean(key)
                is Int -> o.getInt(key)
                is Long -> o.getLong(key)
                is Float -> o.getDouble(key).toFloat()
                is String -> o.getString(key)
                else -> o.getJSONArray(key).let { a -> (0 until a.length()).map(a::getString).toSet() }
            }
            set(v as T)
        }
    }

    private fun <T : Any> pref(key: String, default: T, exported: Boolean = true) =
        Pref(key, default, exported).also { registry[key] = it }

    // Main
    var enabled by pref("enabled", true)
    var animationsEnabled by pref("animations_enabled", true)
    var engine by pref("engine", "auto") // auto | lsposed | service
    var onboarded by pref("onboarded", false, exported = false)

    // Animation choice
    var animation by pref("animation", "preset:liquid_glass")
    var separateWireless by pref("separate_wireless", false)
    var animationWireless by pref("animation_wireless", "preset:material_you")
    var animationLow by pref("animation_low", "") // empty means the usual one
    var lowLevel by pref("low_level", 20)
    var animationNight by pref("animation_night", "")
    var nightStart by pref("night_start", 22)
    var nightEnd by pref("night_end", 7)
    var editing by pref("editing", "", exported = false)
    var shuffleAnimation by pref("shuffle_animation", false)
    var shuffleDesigns by pref("shuffle_designs", false)
    var favourites by pref("favourites", emptySet<String>())

    // Animation look
    var speed by pref("speed", 1f)
    var density by pref("density", 1f)
    var scale by pref("scale", .8f)
    var mediaScale by pref("media_scale", 1f) // the user's own videos, pictures and Lottie files
    var animX by pref("anim_x", 0f) // -500 is the left edge, 500 the right one
    var animY by pref("anim_y", 0f) // -500 is the top, 500 the bottom
    var durationSec by pref("duration_sec", 6)
    var keepUntilUnplug by pref("keep_until_unplug", false)
    var fadeMs by pref("fade_ms", 450)
    var limitFps by pref("limit_fps", false)
    var fastest by pref("fastest", true)
    var backdrop by pref("backdrop", "glass") // glass | tonal | black
    var glassDim by pref("glass_dim", 0.30f)
    var glassBlur by pref("glass_blur", 90)
    var motionBlur by pref("motion_blur", 0.5f)
    var appMotionBlur by pref("app_motion_blur", true)
    var opening by pref("opening", true)
    var vivid by pref("vivid", 0.65f)
    var overrideBrightness by pref("override_brightness", false)
    var brightness by pref("brightness", 0.8f)
    var lockPortrait by pref("lock_portrait", true)
    var hideNavBar by pref("hide_nav_bar", false)
    var dismiss by pref("dismiss", "tap") // tap | double | off
    var videoFit by pref("video_fit", "crop") // crop | fit
    var videoSound by pref("video_sound", false)

    // Information shown over the animation
    var showPercent by pref("show_percent", true)
    var showClock by pref("show_clock", true)
    var showSpeed by pref("show_speed", true)
    var showWatts by pref("show_watts", true)
    var showTemp by pref("show_temp", false)
    var showEta by pref("show_eta", true)
    var showAmps by pref("show_amps", false)
    var showVolts by pref("show_volts", false)
    var showPlug by pref("show_plug", false)
    var showDate by pref("show_date", true)
    var clockStyle by pref("clock_style", "auto") // auto | 12 | 24
    var numberFont by pref("number_font", "sans")
    var numberColour by pref("number_colour", "white") // white | theme | level
    var numberBold by pref("number_bold", false)
    var numberSign by pref("number_sign", true)
    var countUp by pref("count_up", true)
    var message by pref("message", "")
    var textScale by pref("text_scale", 1f)

    // The island, as one piece of text each: see IslandStore
    var island by pref("island", "")
    var islandSaved by pref("island_saved", "")

    // Sounds
    var soundConnect by pref("sound_connect", "builtin:glass")
    var soundDisconnect by pref("sound_disconnect", "stock")
    var soundFull by pref("sound_full", "silent")
    var shuffleSound by pref("shuffle_sound", false)
    var volume by pref("volume", 1f)
    var stream by pref("stream", "media") // media | notification | system | alarm
    var forceVolume by pref("force_volume", false)
    var forceLevel by pref("force_level", 0.6f)
    var fadeInMs by pref("fade_in_ms", 0)
    var maxSoundSec by pref("max_sound_sec", 0)
    var startAtSec by pref("start_at_sec", 0)
    var soundDelayMs by pref("sound_delay_ms", 0)
    var loopSound by pref("loop_sound", false)
    var duckOthers by pref("duck_others", true)
    var respectSilent by pref("respect_silent", true)
    var speakLevel by pref("speak_level", false)
    var haptic by pref("haptic", "double") // off | tick | double | rise | heartbeat | long
    var hapticStrength by pref("haptic_strength", 0.7f)

    // Stock effects
    var muteStock by pref("mute_stock", true)
    var muteStockVibration by pref("mute_stock_vibration", false)
    var hideStockAnimation by pref("hide_stock_animation", true)
    var extraKeywords by pref("extra_keywords", "")
    var blockedHooks by pref("blocked_hooks", emptySet<String>())

    // Conditions
    var lockedMode by pref("locked_mode", "full") // full | none
    var unlockedMode by pref("unlocked_mode", "full") // full | pill | none
    var wakeScreen by pref("wake_screen", true)
    var sleepAfter by pref("sleep_after", false)
    var quietHours by pref("quiet_hours", false)
    var quietStart by pref("quiet_start", 23 * 60)
    var quietEnd by pref("quiet_end", 7 * 60)
    var quietSoundOnly by pref("quiet_sound_only", true)
    var minLevel by pref("min_level", 0)
    var maxLevel by pref("max_level", 100)
    var cooldownSec by pref("cooldown_sec", 0)
    var skipInCall by pref("skip_in_call", true)
    var skipBatterySaver by pref("skip_battery_saver", false)
    var skipLandscape by pref("skip_landscape", false)

    // Alerts
    var limitAlert by pref("limit_alert", false)
    var limitLevel by pref("limit_level", 80)
    var heatAlert by pref("heat_alert", false)
    var heatLimit by pref("heat_limit", 43)
    var slowAlert by pref("slow_alert", false)

    // TempDes
    var tempEnabled by pref("temp_enabled", false)
    var coldOn by pref("cold_on", true)
    var hotOn by pref("hot_on", true)
    var coldLimit by pref("cold_limit", 10)
    var hotLimit by pref("hot_limit", 42)
    var coldDesign by pref("cold_design", "cold_0_0")
    var hotDesign by pref("hot_design", "hot_0_0")
    var tempCustom by pref("temp_custom", "")
    var tempSeconds by pref("temp_seconds", 8)
    var tempGapMin by pref("temp_gap_min", 10)

    // Island
    var islandEnabled by pref("island_enabled", false)
    var islandStyle by pref("island_style", "ip17pro:black")
    var islandScale by pref("island_scale", 1f)
    var islandWidth by pref("island_width", 1f)
    var islandHeight by pref("island_height", 1f)
    var islandX by pref("island_x", 0f)
    var islandY by pref("island_y", 0f)
    var islandAlpha by pref("island_alpha", 1f)
    var islandBounce by pref("island_bounce", .72f)
    var islandSpeed by pref("island_speed", 1f)
    var islandShake by pref("island_shake", false)
    var islandBlur by pref("island_blur", true)
    var islandGradient by pref("island_gradient", true)
    var islandHaptic by pref("island_haptic", true)
    var islandIdle by pref("island_idle", true)
    var islandHideLandscape by pref("island_hide_landscape", true)
    var islandCharge by pref("island_charge", "looks")
    var islandFx by pref("island_fx", "waves:lime")
    var islandTap by pref("island_tap", "expand")
    var islandDouble by pref("island_double", "none")
    var islandLong by pref("island_long", "none")
    var islandSeconds by pref("island_seconds", 4)
    var islandOff by pref("island_off", setOf("unlock", "hour"))
    var islandPlace by pref("island_place", "")
    var islandLat by pref("island_lat", "")
    var islandLon by pref("island_lon", "")

    // App look
    var uiStyle by pref("ui_style", "material") // material | glass | oneui | miuix | nothing
    var themeMode by pref("theme_mode", "system") // system | light | dark
    var pureBlack by pref("pure_black", false)
    var colorSource by pref("color_source", "dynamic") // dynamic | icon | custom | set
    var colorSet by pref("color_set", "sunset")
    var customHue by pref("custom_hue", 265f)

    // Bookkeeping, never exported
    var token by pref("token", "", exported = false)
    var crashCount by pref("crash_count", 0, exported = false)
    var systemUiBoot by pref("systemui_boot", -1, exported = false)
    var serverBoot by pref("server_boot", -1, exported = false)
    var rootGranted by pref("root_granted", false, exported = false)
    var stockSoundBackup by pref("stock_sound_backup", "", exported = false)
    var volumeBackup by pref("volume_backup", "", exported = false)
    var lastEvent by pref("last_event", "", exported = false)

    // System tweaks. Original values live in the tweak_originals file, not here.
    var tweakGesture by pref("tweak_gesture", false, exported = false)
    var tweakPill by pref("tweak_pill", false, exported = false)
    var tweakRefresh by pref("tweak_refresh", false, exported = false)
    var tweakRefreshHz by pref("tweak_refresh_hz", 0, exported = false)
    var tweakAppRates by pref("tweak_app_rates", "", exported = false)
    var tweakLastApp by pref("tweak_last_app", "", exported = false)
    var tweakAnim by pref("tweak_anim", false, exported = false)
    var tweakAnimScale by pref("tweak_anim_scale", "1.0", exported = false)

    // Finger print ring: on the real sensor through LSPosed, or placed by hand over apps.
    var fpRing by pref("fp_ring", false)
    var fpOverlayOn by pref("fp_overlay_on", false, exported = false)
    var fpSize by pref("fp_size", 100)
    var fpXPercent by pref("fp_x_percent", 50)
    var fpYPercent by pref("fp_y_percent", 62)
    var fpColor by pref("fp_color", "original")
    var fpSparks by pref("fp_sparks", 100)
    var fpGlow by pref("fp_glow", 100)
    var fpSpeed by pref("fp_speed", 100)
    var fpHaptic by pref("fp_haptic", false)
    var fpFollow by pref("fp_follow", true)
    var fpDim by pref("fp_dim", true)
    var fpIdle by pref("fp_idle", false)

    fun ringStyle() = RingStyle(fpSize, fpXPercent, fpYPercent, fpColor, fpSparks, fpGlow, fpSpeed, fpHaptic, fpFollow, fpDim, fpIdle)
    var lastEventAt by pref("last_event_at", 0L, exported = false)

    fun init(context: Context) {
        app = context.applicationContext
        val p = app.getSharedPreferences("settings", Context.MODE_PRIVATE)
        sp = p
        if (p.getInt("look_version", 1) < 2) {
            // The see-through background became the default; installs from before get it too.
            p.edit().remove("backdrop").remove("glass_dim").remove("glass_blur").putInt("look_version", 2).apply()
        }
        if (p.contains("center_y")) {
            // Before 5.0 the animation could only be moved up and down.
            p.edit().putFloat("anim_y", movedFrom(runCatching { p.getFloat("center_y", CENTRE) }.getOrDefault(CENTRE))).remove("center_y").apply()
        }
        loading = true
        registry.values.forEach { it.load(p) }
        if (token.isEmpty()) token = UUID.randomUUID().toString()
        loading = false
        syncHooks()
    }

    private fun write(key: String, value: Any) {
        val e = sp?.edit() ?: return
        when (value) {
            is Boolean -> e.putBoolean(key, value)
            is Int -> e.putInt(key, value)
            is Long -> e.putLong(key, value)
            is Float -> e.putFloat(key, value)
            is String -> e.putString(key, value)
            is Set<*> -> e.putStringSet(key, value.map { it.toString() }.toSet())
        }
        e.apply()
    }

    /** Where animations sit unless they are moved: a little above the middle, which leaves room for the readings. */
    private const val CENTRE = .46f

    /** Where the middle of the animation is, as a part of the screen's width and height. */
    val centerX get() = .5f + animX / 1000
    val centerY get() = if (animY < 0) CENTRE * (1 + animY / 500) else CENTRE + (1 - CENTRE) * animY / 500

    private fun movedFrom(c: Float) = (if (c < CENTRE) (c - CENTRE) / CENTRE * 500 else (c - CENTRE) / (1 - CENTRE) * 500).coerceIn(-500f, 500f)

    /** Forces pending writes to disk; used where a crash may follow. */
    fun flush() {
        sp?.edit()?.commit()
    }

    /** True when the stock charging sound should be silenced. */
    val shouldMuteStock: Boolean
        get() = enabled && muteStock && (soundConnect != "stock" || shuffleSound)

    /** What the hooks need, sent to them each time they check in. */
    fun hookConfig() = Bundle().apply {
        putBoolean("enabled", enabled && engine != "service")
        putBoolean("mute_sound", shouldMuteStock)
        putBoolean("mute_vibration", enabled && muteStockVibration)
        putBoolean("hide_animation", enabled && animationsEnabled && hideStockAnimation)
        putString("keywords", extraKeywords)
        putBoolean("fp_ring", fpRing)
        putString("fp_style", ringStyle().encode())
        putStringArrayList("blocked", ArrayList(if (enabled) blockedHooks.sorted() else emptyList()))
    }

    /** Copies what the hooks need into the file LSPosed lets them read, and tells them to check in. */
    @SuppressLint("WorldReadableFiles")
    @Suppress("DEPRECATION")
    fun syncHooks(force: Boolean = false) {
        if (!::app.isInitialized) return
        // Most settings mean nothing to the hooks, and this is far too slow to do for every step of a slider.
        val changed = Engine.hookConfigChanged(hookConfig())
        if (!changed && written && !force) return
        written = true
        val shared = try {
            // Throws unless LSPosed has hooked this process and allows world-readable preferences.
            app.getSharedPreferences(HOOK_FILE, Context.MODE_WORLD_READABLE).also { hookConfigShared.value = true }
        } catch (_: SecurityException) {
            hookConfigShared.value = false
            app.getSharedPreferences(HOOK_FILE, Context.MODE_PRIVATE)
        }
        if (changed || force) app.sendBroadcast(Intent(Engine.ACTION_PING).addFlags(Intent.FLAG_RECEIVER_FOREGROUND))
        shared.edit()
            .putBoolean("enabled", enabled && engine != "service")
            .putBoolean("mute_sound", shouldMuteStock)
            .putBoolean("mute_vibration", enabled && muteStockVibration)
            .putBoolean("hide_animation", enabled && animationsEnabled && hideStockAnimation)
            .putString("keywords", extraKeywords)
            .putBoolean("fp_ring", fpRing)
            .putString("fp_style", ringStyle().encode())
            .putStringSet("blocked", if (enabled) blockedHooks else emptySet())
            .putString("token", token)
            .commit()
    }

    fun export(): JSONObject = JSONObject().apply {
        put("app", "HyperEffects")
        put("version", 1)
        put("animations", Projects.toJson())
        put("settings", JSONObject().apply { registry.values.filter { it.exported }.forEach { put(it.key, it.toJson()) } })
    }

    /** @throws org.json.JSONException or IllegalArgumentException if this isn't one of our backups. */
    fun importFrom(json: JSONObject) {
        require(json.optString("app") == "HyperEffects") { "This file isn't a HyperEffects backup" }
        val s = json.getJSONObject("settings")
        json.optJSONArray("animations")?.let { a -> runCatching { Projects.restore(a) } }
        loading = true
        try {
            registry.values.filter { it.exported }.forEach { p -> runCatching { p.fromJson(s) } }
            if (s.has("center_y") && !s.has("anim_y")) animY = movedFrom(s.optDouble("center_y", CENTRE.toDouble()).toFloat())
        } finally {
            loading = false
        }
        syncHooks()
    }

    fun reset() {
        loading = true
        try {
            registry.values.filter { it.exported }.forEach { resetOne(it) }
        } finally {
            loading = false
        }
        syncHooks()
    }

    /** Moves anything that used a deleted file or animation back to a default. */
    fun forget(ref: String) {
        if (animation == ref) animation = "preset:liquid_glass"
        if (animationWireless == ref) animationWireless = "preset:material_you"
        if (animationLow == ref) animationLow = ""
        if (animationNight == ref) animationNight = ""
        if (soundConnect == ref) soundConnect = "builtin:glass"
        if (soundDisconnect == ref) soundDisconnect = "stock"
        if (soundFull == ref) soundFull = "silent"
        if (ref in favourites) favourites = favourites - ref
    }

    private fun <T : Any> resetOne(p: Pref<T>) = p.set(p.default)

    val settingCount: Int get() = registry.values.count { it.exported }
}
