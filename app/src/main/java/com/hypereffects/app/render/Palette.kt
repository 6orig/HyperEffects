package com.hypereffects.app.render

import android.content.Context
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.toArgb
import com.hypereffects.app.core.Prefs
import com.hypereffects.app.ui.schemeFor

/** The Material You colours an animation draws with, as plain ints. */
class Palette(
    val primary: Int,
    val secondary: Int,
    val tertiary: Int,
    val primaryContainer: Int,
    val tertiaryContainer: Int,
    val surface: Int,
    val onSurface: Int,
    vivid: Float = .65f,
) {
    /** The accents with their colour turned up. Light needs more of it than flat shapes do. */
    val v1 = primary.vivid(vivid)
    val v2 = tertiary.vivid(vivid)
    val v3 = mixColor(secondary, primary, .35f).vivid(vivid)

    /** Near-black in the wallpaper's hue, for the solid cores that numbers sit on. */
    val deep = mixColor(primaryContainer, 0xFF000000.toInt(), .62f)

    companion object {
        fun of(s: ColorScheme) = Palette(
            s.primary.toArgb(), s.secondary.toArgb(), s.tertiary.toArgb(),
            s.primaryContainer.toArgb(), s.tertiaryContainer.toArgb(),
            s.surface.toArgb(), s.onSurface.toArgb(), Prefs.vivid,
        )

        /** Animations are always drawn on dark, whatever theme the app itself uses. */
        fun current(context: Context) = of(schemeFor(context, dark = true, black = false))
    }
}

// ---
/** Pulls the channels apart around their maximum, which raises saturation and keeps the hue. */
fun Int.vivid(amount: Float): Int {
    val r = this shr 16 and 255
    val g = this shr 8 and 255
    val b = this and 255
    val hi = maxOf(r, g, b)
    val lo = minOf(r, g, b)
    if (hi == lo) return this
    val sat = (hi - lo) / hi.toFloat()
    val want = sat + (maxOf(sat, .78f) - sat) * amount.coerceIn(0f, 1f)
    val k = want / sat
    val top = lerp(hi.toFloat(), 255f, amount.coerceIn(0f, 1f)) / hi
    fun ch(v: Int) = ((hi - (hi - v) * k) * top).toInt().coerceIn(0, 255)
    return (0xFF shl 24) or (ch(r) shl 16) or (ch(g) shl 8) or ch(b)
}
