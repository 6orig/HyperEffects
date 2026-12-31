package com.hypereffects.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The five looks of the app's own screens. They change the app, not the charging animations. */
enum class UiStyle(
    val id: String,
    val label: String,
    val corner: Dp,
    val innerCorner: Dp,
    val gap: Dp,
    val titleTop: Dp = 0.dp,
    val titleWeight: FontWeight = FontWeight.SemiBold,
    val font: FontFamily = FontFamily.Default,
) {
    MATERIAL("material", "Material You", 26.dp, 6.dp, 2.dp),
    GLASS("glass", "Liquid Glass", 30.dp, 0.dp, 1.dp, titleWeight = FontWeight.Bold),
    ONEUI("oneui", "One UI", 28.dp, 0.dp, 1.dp, titleTop = 72.dp),
    MIUIX("miuix", "HyperOS (MiuiX)", 18.dp, 0.dp, 0.dp, titleTop = 16.dp, titleWeight = FontWeight.Light),
    NOTHING("nothing", "Nothing OS", 16.dp, 16.dp, 8.dp, titleWeight = FontWeight.Normal, font = FontFamily.Monospace);

    companion object {
        fun of(id: String) = entries.firstOrNull { it.id == id } ?: MATERIAL
    }

    /** Material You keeps the colours it was given; the others use their own system colours. */
    fun colours(base: ColorScheme, dark: Boolean, black: Boolean): ColorScheme {
        if (this == MATERIAL) return base
        val accent = when (this) {
            GLASS -> if (dark) Color(0xFF0A84FF) else Color(0xFF007AFF)
            ONEUI -> if (dark) Color(0xFF3E91FF) else Color(0xFF0072DE)
            MIUIX -> if (dark) Color(0xFF277AF7) else Color(0xFF3482FF)
            else -> Color(0xFFD71921)
        }
        val page = when {
            dark && black -> Color.Black
            this == NOTHING -> if (dark) Color.Black else Color(0xFFF1F1F1)
            dark -> if (this == GLASS) Color(0xFF0B0B12) else Color.Black
            this == MIUIX -> Color(0xFFF7F7F7)
            this == ONEUI -> Color(0xFFF2F2F4)
            else -> Color(0xFFF2F2F7)
        }
        val card = if (dark) Color(if (this == NOTHING) 0xFF1B1B1D else 0xFF1C1C1E) else Color.White
        val high = if (dark) Color(0xFF2C2C2E) else Color(0xFFE9E9EE)
        val ink = if (dark) Color(0xFFF5F5F5) else Color(0xFF111113)
        val soft = if (dark) Color(0xFFA0A0A8) else Color(0xFF6C6C72)
        val wash = accent.copy(alpha = if (dark) .32f else .16f)
        fun over(c: Color) = Color(
            c.red * c.alpha + page.red * (1 - c.alpha),
            c.green * c.alpha + page.green * (1 - c.alpha),
            c.blue * c.alpha + page.blue * (1 - c.alpha),
        )
        val tint = over(wash)
        return base.copy(
            primary = accent, onPrimary = Color.White, primaryContainer = tint, onPrimaryContainer = ink,
            secondary = accent, onSecondary = Color.White, secondaryContainer = tint, onSecondaryContainer = ink,
            tertiary = accent, onTertiary = Color.White, tertiaryContainer = card, onTertiaryContainer = ink,
            background = page, onBackground = ink, surface = page, onSurface = ink, surfaceTint = accent,
            surfaceVariant = high, onSurfaceVariant = soft, outline = soft, outlineVariant = high,
            surfaceContainerLowest = page, surfaceContainerLow = card, surfaceContainer = card,
            surfaceContainerHigh = card, surfaceContainerHighest = high,
        )
    }

    /** The row colour: glass lets the colours behind show through. */
    @Composable
    fun card(): Color {
        val c = MaterialTheme.colorScheme.surfaceContainer
        return if (this == GLASS) c.copy(alpha = .55f) else c
    }

    fun border(dark: Boolean): BorderStroke? = when (this) {
        GLASS -> BorderStroke(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = if (dark) .3f else .95f), Color.White.copy(alpha = .06f))))
        NOTHING -> BorderStroke(1.dp, if (dark) Color(0xFF3A3A3C) else Color(0xFFCFCFCF))
        else -> null
    }

    /** Soft colour blobs for glass to sit on. */
    fun Modifier.wallpaper(page: Color): Modifier = if (this@UiStyle != GLASS) background(page) else background(page).background(
        Brush.linearGradient(listOf(Color(0x553A7BFF), Color(0x33B04CFF), Color(0x44FF5E8A), Color(0x3340D9C0))),
    )
}

val LocalUiStyle = staticCompositionLocalOf { UiStyle.MATERIAL }

@Composable
fun StyledSwitch(checked: Boolean) {
    val style = LocalUiStyle.current
    if (style == UiStyle.MATERIAL) {
        Switch(checked, null)
        return
    }
    val scheme = MaterialTheme.colorScheme
    val wide = if (style == UiStyle.ONEUI) 44.dp else 52.dp
    val tall = if (style == UiStyle.ONEUI) 24.dp else 31.dp
    val knobW = if (style == UiStyle.GLASS) 30.dp else tall - 6.dp
    val knobH = tall - if (style == UiStyle.GLASS) 4.dp else 6.dp
    val pad = if (style == UiStyle.GLASS) 2.dp else 3.dp
    val on = if (style == UiStyle.GLASS) Color(0xFF34C759) else scheme.primary
    val track by animateColorAsState(if (checked) on else scheme.outline.copy(alpha = .45f), label = "track")
    val x by animateDpAsState(if (checked) wide - knobW - pad else pad, spring(.7f, 500f), label = "knob")
    Box(Modifier.size(wide, tall).background(track, CircleShape), contentAlignment = Alignment.CenterStart) {
        Box(
            Modifier.offset(x = x).size(knobW, knobH).shadow(2.dp, CircleShape).background(Color.White, CircleShape)
                .border(0.5.dp, Color.Black.copy(alpha = .08f), CircleShape),
        )
    }
}
