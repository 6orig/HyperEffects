package com.hypereffects.app.core

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.speech.tts.TextToSpeech
import androidx.compose.runtime.mutableStateOf
import com.hypereffects.app.App
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

/** Plays the chosen sound. All state lives on the main thread. */
object SoundPlayer {
    private val main = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var focus: AudioFocusRequest? = null
    private var tts: TextToSpeech? = null

    /** Sound id currently playing, for play/stop buttons. */
    val playing = mutableStateOf<String?>(null)

    fun name(ref: String): String = when {
        ref == "stock" -> "Phone's own sound"
        ref == "silent" -> "No sound"
        ref.startsWith("builtin:") -> Synth.sounds.firstOrNull { it.ref == ref }?.name ?: "Missing sound"
        else -> MediaLibrary.item(ref)?.name ?: "Missing file"
    }

    fun resolve(context: Context, ref: String): File? = when {
        ref.startsWith("builtin:") -> Synth.file(context, ref.removePrefix("builtin:"))
        ref.startsWith("file:") -> MediaLibrary.file(ref)
        else -> null
    }

    fun streamType(): Int = when (Prefs.stream) {
        "notification" -> AudioManager.STREAM_NOTIFICATION
        "system" -> AudioManager.STREAM_SYSTEM
        "alarm" -> AudioManager.STREAM_ALARM
        else -> AudioManager.STREAM_MUSIC
    }

    private fun attributes(): AudioAttributes = AudioAttributes.Builder().apply {
        when (Prefs.stream) {
            "notification" -> setUsage(AudioAttributes.USAGE_NOTIFICATION)
            "system" -> setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            "alarm" -> setUsage(AudioAttributes.USAGE_ALARM)
            else -> setUsage(AudioAttributes.USAGE_MEDIA)
        }
        setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
    }.build()

    /** Plays [ref] with the user's sound settings. [preview] skips the silent-mode check and the delay. */
    fun play(context: Context, ref: String, preview: Boolean = false, onDone: () -> Unit = {}) {
        val app = context.applicationContext
        Thread {
            // Built-in sounds may need synthesising, so resolve off the main thread.
            val file = runCatching { resolve(app, ref) }.getOrNull()
            main.post {
                if (file == null) {
                    if (ref != "stock" && ref != "silent") AppLog.e("sound", "Sound file for \"${name(ref)}\" is missing")
                    onDone()
                } else {
                    start(app, ref, file, preview, onDone)
                }
            }
        }.start()
    }

    private fun start(app: Context, ref: String, file: File, preview: Boolean, onDone: () -> Unit) {
        val am = app.getSystemService(AudioManager::class.java)
        if (!preview && Prefs.respectSilent && am.ringerMode != AudioManager.RINGER_MODE_NORMAL) {
            AppLog.i("sound", "Phone is on silent, so no sound was played")
            onDone()
            return
        }
        stop()
        val loop = Prefs.loopSound && !preview
        val target = Prefs.volume.coerceIn(0f, 1f).let { it * it } // perceived loudness
        val mp = MediaPlayer()
        player = mp
        playing.value = ref
        fun finish() {
            if (player === mp) stop()
            onDone()
        }
        try {
            mp.setAudioAttributes(attributes())
            mp.setWakeMode(app, PowerManager.PARTIAL_WAKE_LOCK)
            file.inputStream().use { mp.setDataSource(it.fd) }
            mp.isLooping = loop
            mp.setOnCompletionListener { finish() }
            mp.setOnErrorListener { _, what, extra ->
                AppLog.e("sound", "Couldn't play \"${name(ref)}\" (error $what/$extra)")
                finish()
                true
            }
            mp.setOnPreparedListener {
                if (player !== mp) return@setOnPreparedListener
                val start = {
                    if (player === mp) {
                        if (Prefs.forceVolume) applyForcedVolume(am)
                        if (Prefs.duckOthers) requestFocus(am)
                        if (Prefs.startAtSec > 0 && Prefs.startAtSec * 1000 < mp.duration) mp.seekTo(Prefs.startAtSec * 1000)
                        if (Prefs.fadeInMs > 0) fade(mp, target, Prefs.fadeInMs) else mp.setVolume(target, target)
                        mp.start()
                        if (am.getStreamVolume(streamType()) == 0) AppLog.w("sound", "Playing, but the ${Prefs.stream} volume is at zero")
                        val cap = if (Prefs.maxSoundSec > 0) Prefs.maxSoundSec else if (loop && !Prefs.keepUntilUnplug) Prefs.durationSec else 0
                        if (cap > 0) main.postDelayed({ if (player === mp) finish() }, cap * 1000L)
                    }
                }
                if (Prefs.soundDelayMs > 0 && !preview) main.postDelayed(start, Prefs.soundDelayMs.toLong()) else start()
            }
            mp.prepareAsync()
        } catch (e: Exception) {
            AppLog.e("sound", "Couldn't play \"${name(ref)}\"", e)
            finish()
        }
    }

    private fun fade(mp: MediaPlayer, target: Float, ms: Int) {
        mp.setVolume(0f, 0f)
        for (i in 1..20) main.postDelayed({
            if (player === mp) runCatching { mp.setVolume(target * i / 20, target * i / 20) }
        }, ms * i / 20L)
    }

    fun stop() {
        val mp = player ?: return
        player = null
        playing.value = null
        runCatching { mp.stop() }
        mp.release()
        focus?.let { f -> App.instance.getSystemService(AudioManager::class.java).abandonAudioFocusRequest(f) }
        focus = null
        restoreVolume(App.instance)
    }

    private fun requestFocus(am: AudioManager) {
        val f = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(attributes()).build()
        if (am.requestAudioFocus(f) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) focus = f
    }

    private fun applyForcedVolume(am: AudioManager) {
        val s = streamType()
        // Remembered on disk so it is put back even if the app is killed mid-sound.
        if (Prefs.volumeBackup.isEmpty()) Prefs.volumeBackup = "$s:${am.getStreamVolume(s)}"
        try {
            am.setStreamVolume(s, (am.getStreamMaxVolume(s) * Prefs.forceLevel).roundToInt(), 0)
        } catch (_: SecurityException) {
            AppLog.w("sound", "Do Not Disturb blocked the fixed volume")
        }
    }

    fun restoreVolume(context: Context) {
        val (s, v) = Prefs.volumeBackup.split(':').mapNotNull { it.toIntOrNull() }.takeIf { it.size == 2 } ?: return
        Prefs.volumeBackup = ""
        runCatching { context.getSystemService(AudioManager::class.java).setStreamVolume(s, v, 0) }
    }

    fun speak(context: Context, text: String) {
        main.post {
            tts?.shutdown()
            tts = TextToSpeech(context.applicationContext) { status ->
                val t = tts
                if (status == TextToSpeech.SUCCESS && t != null) {
                    if (t.setLanguage(Locale.getDefault()) < TextToSpeech.LANG_AVAILABLE) t.language = Locale.US
                    t.setAudioAttributes(attributes())
                    t.speak(text, TextToSpeech.QUEUE_FLUSH, null, "level")
                } else {
                    AppLog.w("speech", "No text-to-speech engine is available")
                }
            }
        }
    }
}
