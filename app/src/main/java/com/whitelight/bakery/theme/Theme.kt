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
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val LagoonInk = Color(0xFF0A0D12)
private val InkOnDark = Color(0xFFF8FAFC)
private val WhiteTone = Color(0xFF64748B)
private val WhiteReadable = Color(0xFF475569)

/** Raw active lamp accent, kept vivid for in-app emblems and accent tinting. */
val LocalLampAccent = staticCompositionLocalOf { BrandAccent }

/**
 * Normalises the near-white lamp shade to a cool slate tone so its containers,
 * borders and badges stay visible instead of washing out against white cards.
 */
private fun safeLuminance(color: Color): Float =
    if (color.isSpecified) color.luminance().takeIf { it.isFinite() } ?: 0f else 0f

private fun accentTone(accent: Color): Color =
    if (safeLuminance(accent) > 0.86f) lerp(accent, WhiteTone, 0.55f) else accent

/**
 * Pushes each channel away from the colour's luminance so lamp pigments keep
 * their chroma instead of turning into muddy or pastel washes. Clamped to
 * [0f, 1f] and finite-guarded so an invalid colour can never leak into a
 * Material colour scheme.
 */
private fun boostSaturation(color: Color, amount: Float): Color {
    if (!color.isSpecified) return color
    val safeAmount = if (amount.isFinite()) amount.coerceIn(0f, 1f) else 0f
    if (safeAmount <= 0f) return color
    val l = safeLuminance(color)
    val r = (color.red + (color.red - l) * safeAmount).coerceIn(0f, 1f)
    val g = (color.green + (color.green - l) * safeAmount).coerceIn(0f, 1f)
    val b = (color.blue + (color.blue - l) * safeAmount).coerceIn(0f, 1f)
    return Color(r, g, b, color.alpha)
}

private fun contrastRatio(a: Color, b: Color): Float {
    val la = safeLuminance(a)
    val lb = safeLuminance(b)
    val hi = maxOf(la, lb)
    val lo = minOf(la, lb)
    val ratio = (hi + 0.05f) / (lo + 0.05f)
    return if (ratio.isFinite()) ratio else 1f
}

/**
 * Picks near-black or near-white ink, whichever has the stronger contrast on
 * [background]. Keeps drawer, header and badge text legible in every lamp mode,
 * including the white and the vivid amber / cyan / green shades.
 */
fun highContrastContent(background: Color): Color =
    if (contrastRatio(background, LagoonInk) >= contrastRatio(background, InkOnDark)) {
        LagoonInk
    } else {
        InkOnDark
    }

/**
 * Mixes the lamp accent into white: [strength] 0 is pure white, 1 is the full
 * accent tone. Used for containers, badges and bars so tints stay deliberately
 * saturated instead of pale washes.
 */
fun lampWash(accent: Color, strength: Float): Color {
    val safeStrength = if (strength.isFinite()) strength.coerceIn(0f, 1f) else 0f
    val tone = boostSaturation(accentTone(accent), 0.18f)
    return boostSaturation(lerp(White, tone, safeStrength), 0.06f)
}

/**
 * Strong lamp-reactive fill for navigation drawers, sidebars, top bars and
 * cards. Dark shades (blue, pink, off brass) become deep saturated panels
 * paired with light ink; bright shades (white, amber, cyan, green) stay vivid
 * with dark ink. Pair with [highContrastContent] for text and icons.
 */
fun lampAccentSurface(accent: Color): Color {
    val lum = safeLuminance(accent)
    val tone = boostSaturation(accentTone(accent), 0.24f)
    return when {
        lum > 0.80f -> boostSaturation(lerp(White, tone, 0.50f), 0.10f)
        lum > 0.42f -> boostSaturation(lerp(White, tone, 0.86f), 0.06f)
        else -> boostSaturation(lerp(accent, LagoonInk, 0.38f), 0.18f)
    }
}

/**
 * Vivid active lamp accent for filled buttons, borders, dots and selected
 * states. Keeps the raw lamp hue at full chroma instead of nudging bright
 * shades toward muddy brown, and relies on [highContrastContent] for ink.
 */
private fun vividAccent(accent: Color): Color = when {
    safeLuminance(accent) > 0.86f -> lerp(accent, WhiteTone, 0.58f)
    else -> boostSaturation(accent, 0.22f)
}

/**
 * Deeper saturated tone for accent-coloured text/icons on light surfaces, so
 * amber, cyan, green and white stay legible without losing their hue. Mixes
 * just enough ink to reach a 4.5:1 contrast ratio against white.
 */
private fun readableAccent(accent: Color): Color {
    if (safeLuminance(accent) > 0.86f) return boostSaturation(WhiteReadable, 0.12f)
    var color = boostSaturation(accent, 0.18f)
    var steps = 0
    while (contrastRatio(color, White) < 4.5f && steps < 24) {
        color = lerp(color, LagoonInk, 0.10f)
        steps++
    }
    return color
}

private fun whitelightColorScheme(accent: Color): ColorScheme {
    val tone = accentTone(accent)
    val vivid = vividAccent(accent)
    val readable = readableAccent(accent)
    // Rich, chroma-boosted lamp containers (instead of pale washes) while the
    // derived on* inks keep every label comfortably readable.
    val primaryContainer = boostSaturation(lampWash(accent, 0.60f), 0.06f)
    val secondaryContainer = boostSaturation(lampWash(accent, 0.80f), 0.04f)
    val surfaceVariant = boostSaturation(lampWash(accent, 0.36f), 0.06f)
    val mutedOnVariant = lerp(highContrastContent(surfaceVariant), surfaceVariant, 0.20f)
    return lightColorScheme(
        primary = vivid,
        onPrimary = highContrastContent(vivid),
        primaryContainer = primaryContainer,
        onPrimaryContainer = highContrastContent(primaryContainer),
        secondary = readable,
        onSecondary = highContrastContent(readable),
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = highContrastContent(secondaryContainer),
        tertiary = readable,
        onTertiary = highContrastContent(readable),
        background = AppBackground,
        onBackground = BrandPrimaryDark,
        surface = White,
        onSurface = BrandPrimaryDark,
        surfaceVariant = surfaceVariant,
        onSurfaceVariant = mutedOnVariant,
        outline = boostSaturation(lerp(tone, LagoonInk, 0.18f), 0.20f),
        outlineVariant = boostSaturation(lerp(tone, White, 0.48f), 0.16f),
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
