package com.hypereffects.app.ui

import android.content.Context
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.graphics.ColorUtils
import com.hypereffects.app.core.Prefs
import kotlin.math.cos
import kotlin.math.sin

/** Hue of the app icon's blue, in CIE LCh. */
private const val ICON_HUE = 272f

/** A colour of the given perceptual lightness, so roles keep their contrast at any hue. */
private fun tone(hue: Float, chroma: Float, light: Int): Color {
    val a = Math.toRadians(hue.toDouble())
    return Color(ColorUtils.LABToColor(light.toDouble(), chroma * cos(a), chroma * sin(a)))
}

private fun seedScheme(hue: Float, dark: Boolean): ColorScheme {
    fun p(l: Int) = tone(hue, 38f, l)
    fun s(l: Int) = tone(hue, 14f, l)
    fun t(l: Int) = tone(hue + 55, 30f, l)
    fun n(l: Int) = tone(hue, 3.5f, l)
    fun v(l: Int) = tone(hue, 7f, l)
    return if (dark) darkColorScheme(
        primary = p(80), onPrimary = p(20), primaryContainer = p(30), onPrimaryContainer = p(90), inversePrimary = p(40),
        secondary = s(80), onSecondary = s(20), secondaryContainer = s(30), onSecondaryContainer = s(90),
        tertiary = t(80), onTertiary = t(20), tertiaryContainer = t(30), onTertiaryContainer = t(90),
        background = n(6), onBackground = n(90), surface = n(6), onSurface = n(90), surfaceTint = p(80),
        surfaceVariant = v(30), onSurfaceVariant = v(80), inverseSurface = n(90), inverseOnSurface = n(20),
        outline = v(60), outlineVariant = v(30), surfaceDim = n(6), surfaceBright = n(24),
        surfaceContainerLowest = n(4), surfaceContainerLow = n(10), surfaceContainer = n(12), surfaceContainerHigh = n(17), surfaceContainerHighest = n(22),
    ) else lightColorScheme(
        primary = p(40), onPrimary = p(100), primaryContainer = p(90), onPrimaryContainer = p(10), inversePrimary = p(80),
        secondary = s(40), onSecondary = s(100), secondaryContainer = s(90), onSecondaryContainer = s(10),
        tertiary = t(40), onTertiary = t(100), tertiaryContainer = t(90), onTertiaryContainer = t(10),
        background = n(98), onBackground = n(10), surface = n(98), onSurface = n(10), surfaceTint = p(40),
        surfaceVariant = v(90), onSurfaceVariant = v(30), inverseSurface = n(20), inverseOnSurface = n(95),
        outline = v(50), outlineVariant = v(80), surfaceDim = n(87), surfaceBright = n(98),
        surfaceContainerLowest = n(100), surfaceContainerLow = n(96), surfaceContainer = n(94), surfaceContainerHigh = n(92), surfaceContainerHighest = n(90),
    )
}

/** Colours for the app and for animations, from the wallpaper, the icon or a hue the user picked. */
fun schemeFor(context: Context, dark: Boolean, black: Boolean): ColorScheme {
    val base = when {
        Prefs.colorSource == "dynamic" && Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        Prefs.colorSource == "custom" -> seedScheme(Prefs.customHue, dark)
        else -> seedScheme(ICON_HUE, dark)
    }
    return if (dark && black) {
        base.copy(background = Color.Black, surface = Color.Black, surfaceContainerLowest = Color.Black, surfaceContainerLow = Color(0xFF0B0B0D), surfaceContainer = Color(0xFF111114))
    } else base
}

@Composable
fun isDark() = when (Prefs.themeMode) {
    "light" -> false
    "dark" -> true
    else -> isSystemInDarkTheme()
}

@Composable
fun HyperTheme(dark: Boolean = isDark(), content: @Composable () -> Unit) {
    val context = LocalContext.current
    val config = LocalConfiguration.current
    val scheme = remember(dark, Prefs.pureBlack, Prefs.colorSource, Prefs.customHue, config) { schemeFor(context, dark, Prefs.pureBlack) }
    val base = Typography()
    MaterialTheme(
        colorScheme = scheme,
        typography = base.copy(
            headlineLarge = base.headlineLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp),
            titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
            titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        ),
        content = content,
    )
}
