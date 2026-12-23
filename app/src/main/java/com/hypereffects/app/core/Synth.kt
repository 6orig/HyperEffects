package com.hypereffects.app.core

import android.content.Context
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

data class BuiltinSound(val id: String, val name: String, val description: String) {
    val ref get() = "builtin:$id"
}

/** The built-in charging sounds, synthesised on the phone the first time each is used. */
object Synth {
    private const val RATE = 44_100
    private const val VERSION = 1

    val sounds = listOf(
        BuiltinSound("glass", "Glass chime", "Two bright glass taps"),
        BuiltinSound("bloom", "Soft bloom", "Warm chord that swells"),
        BuiltinSound("droplet", "Droplet", "Single water drop"),
        BuiltinSound("powerup", "Power up", "Rising sweep"),
        BuiltinSound("marimba", "Marimba", "Four wooden notes"),
        BuiltinSound("zap", "Neon zap", "Short electric snap"),
        BuiltinSound("pulse", "Deep pulse", "Two low thumps"),
        BuiltinSound("arcade", "Arcade", "Coin-style blip"),
        BuiltinSound("crystal", "Crystal", "Sparkling cascade"),
        BuiltinSound("bowl", "Zen bowl", "Long singing bowl"),
        BuiltinSound("orbit", "Orbit", "Gentle fifth with vibrato"),
        BuiltinSound("unplug", "Step down", "Two falling notes, good for unplugging"),
    )

    @Synchronized
    fun file(context: Context, id: String): File? {
        if (sounds.none { it.id == id }) return null
        val f = File(context.filesDir, "builtin/$id-$VERSION.wav")
        if (f.length() > 44) return f
        f.parentFile!!.mkdirs()
        val tmp = File(f.path + ".tmp")
        tmp.writeBytes(wav(render(id)))
        tmp.renameTo(f)
        return f
    }

    fun render(id: String): FloatArray = when (id) {
        "bloom" -> mix(1.8f, 261.63f, 329.63f, 392f, 523.25f) { f, t -> (sine(f, t) + .25f * sine(f * 2.003f, t)) * swell(t, .28f, 2.6f) }
        "droplet" -> buffer(.45f) { t -> sweep(t, 520f, 1350f, .055f) * exp(-t * 13f) }
        "powerup" -> buffer(1.1f) { t ->
            val env = min(1f, t / .05f) * exp(-(t - .7f).coerceAtLeast(0f) * 9f)
            (sweep(t, 160f, 880f, .7f) + .4f * sweep(t, 320f, 1760f, .7f) + .2f * sweep(t, 480f, 2640f, .7f)) * env
        }
        "marimba" -> notes(1.2f, 523.25f to 0f, 659.25f to .11f, 783.99f to .22f, 1046.5f to .33f) { f, t -> (sine(f, t) + .35f * sine(f * 3.93f, t) * exp(-t * 28f)) * exp(-t * 7f) }
        "zap" -> buffer(.5f) { t -> (sweep(t, 2400f, 180f, .16f) * .7f + noise(t) * .35f * exp(-t * 40f)) * exp(-t * 11f) }
        "pulse" -> notes(.9f, 78f to 0f, 98f to .24f) { f, t -> (sine(f * (1f + .9f * exp(-t * 45f)), t) + .2f * sine(f * 2f, t)) * exp(-t * 8.5f) }
        "arcade" -> notes(.7f, 987.77f to 0f, 1318.5f to .08f) { f, t -> (if (sine(f, t) > 0) .5f else -.5f) * exp(-t * if (f > 1000) 7f else 40f) }
        "crystal" -> notes(1.8f, 2093f to 0f, 1567.98f to .09f, 2637f to .18f, 1975.5f to .27f, 3136f to .36f) { f, t -> (sine(f, t) + .4f * sine(f * 2.76f, t) * exp(-t * 9f)) * exp(-t * 4.6f) }
        "bowl" -> buffer(3.6f) { t -> (sine(220f, t) + .5f * sine(221.4f, t) + .45f * sine(597f, t) * exp(-t * 1.2f) + .2f * sine(1160f, t) * exp(-t * 2.5f)) * swell(t, .03f, 1.1f) }
        "orbit" -> notes(1.7f, 440f to 0f, 659.25f to .2f) { f, t -> sin(2 * PI.toFloat() * f * t + 1.2f * sine(5.5f, t)) * swell(t, .06f, 2.8f) }
        "unplug" -> notes(.9f, 783.99f to 0f, 523.25f to .13f) { f, t -> (sine(f, t) + .2f * sine(f * 2f, t)) * exp(-t * 7f) }
        else -> notes(1.5f, 1318.5f to 0f, 1975.5f to .12f) { f, t -> (sine(f, t) + .5f * sine(f * 2.76f, t) * exp(-t * 7f) + .25f * sine(f * 5.4f, t) * exp(-t * 14f)) * exp(-t * 4f) }
    }

    private fun sine(f: Float, t: Float) = sin(2 * PI * f * t).toFloat()
    private fun swell(t: Float, attack: Float, decay: Float) = min(1f, t / attack) * exp(-(t - attack).coerceAtLeast(0f) * decay)
    private fun noise(t: Float): Float = (sin(t * 91_233.17).times(43_758.5453).let { it - kotlin.math.floor(it) } * 2 - 1).toFloat()

    /** Exponential frequency sweep with continuous phase, holding at [to] after [dur]. */
    private fun sweep(t: Float, from: Float, to: Float, dur: Float): Float {
        val k = (to / from).toDouble()
        val x = min(t, dur) / dur
        val phase = from * dur * (k.pow(x.toDouble()) - 1) / kotlin.math.ln(k) + (t - dur).coerceAtLeast(0f) * to
        return sin(2 * PI * phase).toFloat()
    }

    private inline fun buffer(sec: Float, fn: (Float) -> Float) = FloatArray((sec * RATE).toInt()) { fn(it / RATE.toFloat()) }

    private inline fun mix(sec: Float, vararg f: Float, fn: (Float, Float) -> Float) = buffer(sec) { t -> var s = 0f; for (x in f) s += fn(x, t); s }

    private inline fun notes(sec: Float, vararg n: Pair<Float, Float>, fn: (Float, Float) -> Float) = buffer(sec) { t ->
        var s = 0f
        for ((f, at) in n) if (t >= at) s += fn(f, t - at) * min(1f, (t - at) / .002f)
        s
    }

    private fun wav(x: FloatArray): ByteArray {
        val peak = x.maxOf { abs(it) }.coerceAtLeast(1e-4f)
        val fade = (RATE * .03f).toInt()
        val pcm = ByteBuffer.allocate(x.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        x.forEachIndexed { i, v -> pcm.putShort((v / peak * .82f * min(1f, (x.size - i) / fade.toFloat()) * 32767).toInt().toShort()) }
        val head = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            .put("RIFF".toByteArray()).putInt(36 + pcm.capacity()).put("WAVEfmt ".toByteArray())
            .putInt(16).putShort(1).putShort(1).putInt(RATE).putInt(RATE * 2).putShort(2).putShort(16)
            .put("data".toByteArray()).putInt(pcm.capacity())
        return ByteArrayOutputStream().apply { write(head.array()); write(pcm.array()) }.toByteArray()
    }
}
