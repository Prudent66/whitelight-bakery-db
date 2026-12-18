package com.whitelight.bakery.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val LagoonInk = Color(0xFF0A0D12)
private val WhiteTone = Color(0xFF64748B)
private val WhiteReadable = Color(0xFF475569)

/** Raw active lamp accent, kept vivid for in-app emblems and accent tinting. */
val LocalLampAccent = staticCompositionLocalOf { BrandAccent }

/** Blend a lamp accent over white so containers/borders stay soft and readable. */
private fun accentTint(accent: Color, alpha: Float): Color {
    // The white shade needs a cool slate cast, otherwise borders and containers
    // would vanish against the light dashboard surfaces.
    val tone = if (accent.luminance() > 0.86f) {
        lerp(accent, WhiteTone, 0.42f)
    } else {
        accent
    }
    return tone.copy(alpha = alpha).compositeOver(White)
}

/**
 * Vivid active lamp accent for filled buttons, borders, dots and selected
 * states. Bright shades keep their saturation and pair with dark ink instead of
 * being muddied by heavy ink mixing.
 */
private fun vividAccent(accent: Color): Color = when {
    accent.luminance() > 0.86f -> lerp(accent, WhiteTone, 0.38f)
    accent.luminance() > 0.55f -> lerp(accent, LagoonInk, 0.42f)
    accent.luminance() > 0.20f -> lerp(accent, LagoonInk, 0.12f)
    else -> lerp(accent, LagoonInk, 0.10f)
}

/**
 * Deeper saturated tone for accent-coloured text/icons on white surfaces, so
 * amber, cyan, green and white stay legible without losing their hue.
 */
private fun readableAccent(accent: Color): Color = when {
    accent.luminance() > 0.86f -> WhiteReadable
    accent.luminance() > 0.55f -> lerp(accent, LagoonInk, 0.70f)
    accent.luminance() > 0.20f -> lerp(accent, LagoonInk, 0.60f)
    else -> lerp(accent, LagoonInk, 0.45f)
}

private fun isLightAccent(color: Color): Boolean = color.luminance() > 0.22f

private fun whitelightColorScheme(accent: Color): ColorScheme {
    val vivid = vividAccent(accent)
    val readable = readableAccent(accent)
    return lightColorScheme(
        primary = vivid,
        onPrimary = if (isLightAccent(vivid)) LagoonInk else White,
        primaryContainer = accentTint(accent, 0.24f),
        onPrimaryContainer = BrandPrimaryDark,
        secondary = readable,
        onSecondary = White,
        secondaryContainer = accentTint(accent, 0.34f),
        onSecondaryContainer = BrandPrimaryDark,
        tertiary = readable,
        onTertiary = White,
        background = AppBackground,
        onBackground = BrandPrimaryDark,
        surface = White,
        onSurface = BrandPrimaryDark,
        surfaceVariant = accentTint(accent, 0.12f),
        onSurfaceVariant = MutedText,
        outline = accentTint(accent, 0.58f),
        outlineVariant = accentTint(accent, 0.34f),
        error = Danger,
        onError = White,
        errorContainer = DangerContainer,
        onErrorContainer = Danger,
        surfaceTint = accent,
    )
}

private val WhitelightShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
)

/**
 * Single app-wide Material 3 theme with the Whitelight blue-and-white identity.
 * [accent] is the active in-app lamp shade from local UI preferences and drives
 * interactive controls, containers, borders and surface tint.
 */
@Composable
fun WhitelightTheme(
    accent: Color = BrandAccent,
    content: @Composable () -> Unit,
) {
    val scheme = remember(accent) { whitelightColorScheme(accent) }
    CompositionLocalProvider(LocalLampAccent provides accent) {
        MaterialTheme(
            colorScheme = scheme,
            typography = Typography(),
            shapes = WhitelightShapes,
            content = content,
        )
    }
}

/** Upright bold heading style for the bakery name, welcome copy and module titles. */
@Composable
fun BakeryHeadingStyle(
    base: TextStyle = MaterialTheme.typography.titleLarge,
    color: Color = BrandPrimary,
): TextStyle = base.copy(
    fontFamily = FontFamily.SansSerif,
    fontStyle = FontStyle.Normal,
    fontWeight = FontWeight.Bold,
    letterSpacing = 0.4.sp,
    color = color,
)
