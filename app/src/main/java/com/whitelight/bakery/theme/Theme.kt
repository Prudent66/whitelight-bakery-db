package com.whitelight.bakery.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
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

/** Blend a lamp accent over white so containers/borders stay soft and readable. */
private fun accentTint(accent: Color, alpha: Float): Color {
    // The white shade needs a touch of ink, otherwise borders and containers
    // would vanish against the light dashboard surfaces.
    val tone = if (accent.luminance() > 0.86f) lerp(accent, LagoonInk, 0.24f) else accent
    return tone.copy(alpha = alpha).compositeOver(White)
}

/**
 * Light-background tone of the active lamp accent. Bright shades (white, amber,
 * cyan, green) are darkened just enough to remain legible on cards.
 */
private fun interactiveAccent(accent: Color): Color = when {
    accent.luminance() > 0.55f -> lerp(accent, LagoonInk, 0.56f)
    accent.luminance() > 0.20f -> lerp(accent, LagoonInk, 0.22f)
    else -> accent
}

private fun whitelightColorScheme(accent: Color): ColorScheme {
    val interactive = interactiveAccent(accent)
    val onInteractive = if (interactive.luminance() > 0.38f) LagoonInk else White
    return lightColorScheme(
        primary = interactive,
        onPrimary = onInteractive,
        primaryContainer = accentTint(accent, 0.12f),
        onPrimaryContainer = BrandPrimaryDark,
        secondary = interactive,
        onSecondary = onInteractive,
        secondaryContainer = accentTint(accent, 0.18f),
        onSecondaryContainer = BrandPrimaryDark,
        tertiary = BrandPrimaryDark,
        onTertiary = White,
        background = AppBackground,
        onBackground = BrandPrimaryDark,
        surface = White,
        onSurface = BrandPrimaryDark,
        surfaceVariant = accentTint(accent, 0.06f),
        onSurfaceVariant = MutedText,
        outline = accentTint(accent, 0.34f),
        outlineVariant = accentTint(accent, 0.18f),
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
    MaterialTheme(
        colorScheme = scheme,
        typography = Typography(),
        shapes = WhitelightShapes,
        content = content,
    )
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
