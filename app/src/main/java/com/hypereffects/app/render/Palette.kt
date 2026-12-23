package com.hypereffects.app.render

import android.content.Context
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.toArgb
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
) {
    companion object {
        fun of(s: ColorScheme) = Palette(
            s.primary.toArgb(), s.secondary.toArgb(), s.tertiary.toArgb(),
            s.primaryContainer.toArgb(), s.tertiaryContainer.toArgb(),
            s.surface.toArgb(), s.onSurface.toArgb(),
        )

        /** Animations are always drawn on dark, whatever theme the app itself uses. */
        fun current(context: Context) = of(schemeFor(context, dark = true, black = false))
    }
}
