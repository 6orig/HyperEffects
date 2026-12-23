package com.hypereffects.app.core

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.view.WindowManager
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * The blurred view of whatever is behind the animation.
 *
 * Android blurs the screen behind a window itself, but many phones leave that feature out or turn
 * it off. With root we can still do it: take one picture of the screen before drawing, blur it and
 * use it as the background. The picture only ever exists in our private cache and is deleted at once.
 */
object Behind {
    /** True when Android will blur what's behind a window on this phone right now. */
    fun systemBlur(context: Context): Boolean =
        Build.VERSION.SDK_INT >= 31 && context.getSystemService(WindowManager::class.java).isCrossWindowBlurEnabled

    val wanted get() = Prefs.backdrop == "glass" && Prefs.glassBlur > 0

    /** A small blurred picture of the screen, or null. Needs root; blocks for a fraction of a second. */
    fun capture(context: Context, radius: Int = Prefs.glassBlur): Bitmap? {
        val file = File(context.cacheDir, "behind.raw")
        return try {
            file.writeBytes(ByteArray(0)) // ours, so we may read what root writes into it
            val r = Root.run("screencap > '${file.path}'", 2)
            if (!r.ok || file.length() < 1000) {
                AppLog.w("blur", "Couldn't take the picture to blur: ${r.out.ifBlank { "code ${r.code}" }}")
                return null
            }
            val small = shrink(ByteBuffer.wrap(file.readBytes()), 8) ?: return null
            blur(small, (radius / 8f / 1.7f).toInt().coerceAtLeast(1))
            Bitmap.createBitmap(small.pixels, small.w, small.h, Bitmap.Config.ARGB_8888)
        } catch (e: Exception) {
            AppLog.e("blur", "Couldn't blur the screen", e)
            null
        } finally {
            file.delete()
        }
    }

    class Picture(val w: Int, val h: Int, val pixels: IntArray)

    /** Reads `screencap`'s raw output (a short header, then RGBA rows) at 1/[step] of its size. */
    fun shrink(raw: ByteBuffer, step: Int): Picture? {
        raw.order(ByteOrder.LITTLE_ENDIAN)
        if (raw.limit() < 16) return null
        val w = raw.getInt(0)
        val h = raw.getInt(4)
        if (w !in 1..20_000 || h !in 1..20_000) return null
        // The header is 12 bytes, or 16 on versions that add the colour space.
        val header = raw.limit() - w.toLong() * h * 4
        if (header !in 12..64) return null
        val sw = (w / step).coerceAtLeast(1)
        val sh = (h / step).coerceAtLeast(1)
        val out = IntArray(sw * sh)
        for (y in 0 until sh) for (x in 0 until sw) {
            var r = 0
            var g = 0
            var b = 0
            for (k in 0 until 4) {
                val px = (x * step + (k % 2) * step / 2).coerceAtMost(w - 1)
                val py = (y * step + (k / 2) * step / 2).coerceAtMost(h - 1)
                val v = raw.getInt(header.toInt() + (py * w + px) * 4)
                r += v and 255
                g += v shr 8 and 255
                b += v shr 16 and 255
            }
            out[y * sw + x] = (0xFF shl 24) or (r / 4 shl 16) or (g / 4 shl 8) or b / 4
        }
        return Picture(sw, sh, out)
    }

    /** Three box blurs in each direction, which is as good as a Gaussian. */
    fun blur(p: Picture, radius: Int) {
        val line = IntArray(maxOf(p.w, p.h))
        repeat(3) {
            for (y in 0 until p.h) box(p.pixels, y * p.w, 1, p.w, radius, line)
            for (x in 0 until p.w) box(p.pixels, x, p.w, p.h, radius, line)
        }
    }

    private fun box(px: IntArray, from: Int, stride: Int, n: Int, radius: Int, line: IntArray) {
        for (i in 0 until n) line[i] = px[from + i * stride]
        val size = radius * 2 + 1
        var r = 0
        var g = 0
        var b = 0
        fun add(i: Int, sign: Int) {
            val v = line[i.coerceIn(0, n - 1)]
            r += sign * (v shr 16 and 255)
            g += sign * (v shr 8 and 255)
            b += sign * (v and 255)
        }
        for (i in -radius..radius) add(i, 1)
        for (i in 0 until n) {
            px[from + i * stride] = (0xFF shl 24) or (r / size shl 16) or (g / size shl 8) or b / size
            add(i - radius, -1)
            add(i + radius + 1, 1)
        }
    }
}
