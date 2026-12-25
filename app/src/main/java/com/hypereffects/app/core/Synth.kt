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

    private val classics = listOf(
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

    /** Written as id, name, description, instrument, seconds, notes (MIDI numbers) and the gap between them. */
    private const val TUNES = """
harp|Harp|Seven strings going up|pluck|2.2|60 64 67 71 72 76 79|.08
kalimba|Kalimba|Thumb piano phrase|kalimba|1.6|67 72 76 74 79|.12
musicbox|Music box|A little wound-up tune|box|2.2|84 88 91 88 96|.16
vibes|Vibraphone|Slow, shimmering chord|vibes|2.4|60 64 67 71|.07
celesta|Celesta|Bright falling bells|box|1.8|96 91 88 84 79|.09
churchbell|Bell tower|One deep bell|bell|3.4|48|0
handbells|Hand bells|Three small bells|bell|2.2|72 76 79|.18
gong|Gong|Wide metal wash|bell|3.8|36 43|.02
flute|Flute|Two breathy notes|flute|1.4|74 81|.22
strings|Strings|A chord that opens up|strings|2.6|55 62 67 71 74|.06
choir|Choir|Four warm voices|strings|2.8|48 60 64 67|0
organ|Organ|A short, full chord|organ|1.3|60 64 67 72|0
bass|Bass drop|One low note after another|bass|1.2|40 28|.18
synthup|Synth riser|Stepping up fast|saw|1.2|48 55 60 67 72 79|.07
retro|Retro win|Eight-bit fanfare|square|1.1|67 72 76 79 76 84|.08
levelup|Level up|Game-style run|square|1.0|72 76 79 84|.07
coin|Coin|Quick double blip|square|.6|83 88|.06
laser|Laser|Falling zap|drop|.5|96|0
sonar|Sonar|A ping under water|sonar|2.4|74|0
doublesonar|Two pings|Sonar with an answer|sonar|2.6|74 69|.6
woodblock|Wood blocks|Three dry taps|wood|.6|79 76 84|.11
tick|Tick|The shortest one|wood|.25|91|0
knock|Knock knock|Two soft knocks|wood|.6|48 48|.17
heartbeat|Heartbeat|Low double beat|bass|1.3|33 31 33 31|.22
sunrise|Sunrise|Major chord growing brighter|strings|3.0|52 59 64 68 71 76|.18
moonlight|Moonlight|Quiet minor phrase|vibes|2.6|57 60 64 69|.2
lofi|Lo-fi keys|Mellow seventh chord|keys|2.2|53 57 60 64|.03
epiano|Electric piano|Six rolling notes|keys|2.2|60 64 67 65 69 72|.12
guitar|Guitar|One strummed chord|pluck|2.4|40 47 52 56 59 64|.035
koto|Koto|Japanese scale|pluck|2.0|69 70 74 76 81|.11
steel|Steel drum|Island phrase|steel|1.6|72 76 79 76|.13
raindrops|Raindrops|Scattered drops|drip|1.8|84 91 79 88 95 81|.17
bubble|Bubbles|Rising pops|drip|1.0|72 79 86 93|.1
spark|Spark|Tiny electric shimmer|box|.9|103 98 108 100|.05
neon|Neon hum|Switching a sign on|organ|1.6|36 48|.25
victory|Victory|Four proud notes|organ|1.8|60 64 67 72|.16
arrive|Arrive|Airport-style chime|vibes|2.2|67 64 60 72|.24
goodbye|Goodbye|Gentle falling phrase|kalimba|1.6|79 76 72 67|.14
"""
    private class Tune(val sound: BuiltinSound, val voice: String, val sec: Float, val notes: List<Pair<Float, Float>>)

    private val tunes = TUNES.trim().lines().map { l ->
        val p = l.split('|')
        val gap = p[6].toFloat()
        Tune(BuiltinSound(p[0], p[1], p[2]), p[3], p[4].toFloat(), p[5].split(' ').mapIndexed { i, n -> 440f * 2f.pow((n.toInt() - 69) / 12f) to i * gap })
    }

    /** Instruments that each play every phrase: id, name, lowest note and how long the last note rings. */
    private val players = listOf(
        Player("pluck", "Harp", 60, 1.2f), Player("kalimba", "Kalimba", 67, .9f), Player("box", "Music box", 84, .9f), Player("vibes", "Vibraphone", 60, 1.6f), Player("bell", "Bells", 60, 2f),
        Player("flute", "Flute", 72, .8f), Player("strings", "Strings", 48, 1.8f), Player("organ", "Organ", 60, 1f), Player("saw", "Synth", 60, .8f), Player("square", "Game", 72, .6f),
        Player("sonar", "Sonar", 72, 1.4f), Player("wood", "Marimba wood", 72, .3f), Player("keys", "Electric piano", 60, 1.4f), Player("steel", "Steel drum", 72, .8f), Player("drip", "Water drop", 84, .4f),
    )
    private class Player(val voice: String, val name: String, val base: Int, val ring: Float)
    private class Phrase(val id: String, val name: String, val about: String, val gap: Float, vararg val steps: Int)
    private val phrases = listOf(
        Phrase("rise", "rising", "Five notes going up", .1f, 0, 4, 7, 12, 16), Phrase("fall", "falling", "Five notes coming down, good for unplugging", .1f, 16, 12, 7, 4, 0),
        Phrase("hello", "hello", "Three open notes", .14f, 0, 7, 12), Phrase("ask", "question", "A phrase that ends in the air", .16f, 0, 4, 2, 9),
        Phrase("chord", "chord", "Four notes nearly together", .025f, 0, 4, 7, 11), Phrase("lull", "lullaby", "Six slow, soft notes", .22f, 7, 4, 7, 9, 7, 4),
        Phrase("dance", "dance", "Six quick, bouncy notes", .11f, 0, 7, 4, 7, 12, 7),
    )
    private val phrased = players.flatMap { p -> phrases.map { q ->
        Tune(BuiltinSound("${p.voice}_${q.id}", "${p.name} ${q.name}", q.about), p.voice, (q.steps.size - 1) * q.gap + p.ring, q.steps.mapIndexed { i, n -> 440f * 2f.pow((p.base + n - 69) / 12f) to i * q.gap })
    } }

    val sounds = classics + tunes.map { it.sound } + phrased.map { it.sound }

    /** The sounds one under the other by instrument, for the list's filter. */
    val groups = listOf("classic" to "Classics") + players.map { it.voice to it.name }
    fun group(id: String) = id.substringBeforeLast('_', "classic").takeIf { v -> players.any { it.voice == v } } ?: "classic"

    /** One note of an instrument, [t] seconds after it starts. */
    private fun voice(name: String, f: Float, t: Float): Float = when (name) {
        "pluck" -> (sine(f, t) + .5f * sine(f * 2, t) * exp(-t * 6) + .3f * sine(f * 3, t) * exp(-t * 10) + .15f * sine(f * 4, t) * exp(-t * 16)) * exp(-t * 3.4f)
        "kalimba" -> (sine(f, t) + .3f * sine(f * 5.4f, t) * exp(-t * 26) + .12f * noise(t) * exp(-t * 90)) * exp(-t * 5)
        "box" -> (sine(f, t) + .35f * sine(f * 3.01f, t) * exp(-t * 12) + .1f * sine(f * 6.2f, t) * exp(-t * 24)) * exp(-t * 5.5f)
        "vibes" -> (sine(f, t) * (1 + .22f * sine(5.2f, t)) + .22f * sine(f * 4, t) * exp(-t * 9)) * exp(-t * 2.1f)
        "bell" -> (sine(f, t) + .7f * sine(f * 2, t) * exp(-t * 1.2f) + .55f * sine(f * 2.76f, t) * exp(-t * 2) + .35f * sine(f * 5.4f, t) * exp(-t * 4) + .2f * sine(f * 8.9f, t) * exp(-t * 9)) * exp(-t * 1.3f)
        "flute" -> (sine(f, t) + .18f * sine(f * 2, t) + .05f * noise(t)) * (1 + .08f * sine(5f, t)) * swell(t, .07f, 3f)
        "strings" -> (sine(f, t) + .45f * sine(f * 2.004f, t) + .28f * sine(f * 3.002f, t) + .5f * sine(f * 1.004f, t) + .12f * sine(f * 4.01f, t)) * swell(t, .35f, 1.7f)
        "organ" -> (sine(f, t) + .5f * sine(f * 2, t) + .3f * sine(f * 3, t) + .2f * sine(f * 4, t)) * swell(t, .02f, 2.6f)
        "bass" -> (sin(2 * PI.toFloat() * f * t + 2.4f * (1 - exp(-t * 40))) + .4f * sine(f * 2, t) + .2f * sine(f * 3, t)) * exp(-t * 5)
        "saw" -> (sine(f, t) + sine(f * 2, t) / 2 + sine(f * 3, t) / 3 + sine(f * 4, t) / 4 + sine(f * 5, t) / 5 + sine(f * 6, t) / 6) * exp(-t * 5)
        "square" -> (if (sine(f, t) > 0) .5f else -.5f) * exp(-t * 6)
        "drop" -> sweep(t, f, f / 14, .22f) * exp(-t * 9)
        "sonar" -> sine(f, t) * swell(t, .01f, 2.2f) * (1 + .15f * sine(7f, t))
        "wood" -> (sine(f, t) + .5f * sine(f * 2.57f, t) + .2f * noise(t) * exp(-t * 200)) * exp(-t * 32)
        "keys" -> (sine(f, t) + .5f * sin(2 * PI.toFloat() * f * t + 1.1f * exp(-t * 5) * sine(f * 14, t)) + .2f * sine(f * 2, t)) * (1 + .1f * sine(4.4f, t)) * exp(-t * 2.3f)
        "steel" -> (sine(f, t) + .6f * sine(f * 2.01f, t) * exp(-t * 5) + .3f * sine(f * 3.03f, t) * exp(-t * 9)) * swell(t, .008f, 4f)
        else -> sweep(t, f * .55f, f, .05f) * exp(-t * 14)
    }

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

    fun render(id: String): FloatArray = (tunes + phrased).firstOrNull { it.sound.id == id }?.let { t -> notes(t.sec, *t.notes.toTypedArray()) { f, x -> voice(t.voice, f, x) } } ?: when (id) {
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
