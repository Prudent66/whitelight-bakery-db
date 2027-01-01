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
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.whitelight.bakery.ui.lamp.LampShade
import com.whitelight.bakery.ui.lamp.LampShades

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
 * [background]. Used for derived helper surfaces; primary lamp surfaces use
 * the exact `on`, `dark`, `headerText` tokens from the shade table.
 */
fun highContrastContent(background: Color): Color =
    if (contrastRatio(background, LagoonInk) >= contrastRatio(background, InkOnDark)) {
        LagoonInk
    } else {
        InkOnDark
    }

/**
 * Mixes the lamp accent into white: [strength] 0 is pure white, 1 is the full
 * accent tone. Kept for legacy helpers and badges.
 */
fun lampWash(accent: Color, strength: Float): Color {
    val safeStrength = if (strength.isFinite()) strength.coerceIn(0f, 1f) else 0f
    val tone = boostSaturation(accentTone(accent), 0.18f)
    return boostSaturation(lerp(White, tone, safeStrength), 0.06f)
}

/** Strong lamp-reactive fill for legacy calls that only have an accent colour. */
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
 * Lamp-tinted card face: the palette `bg` lifted toward white like the
 * translucent `.card` in `bakery_ui.html`, keeping the shade visible while
 * preserving the exact dark ink token for readable copy.
 */
private fun cardFace(palette: LampShade): Color =
    boostSaturation(lerp(palette.background, White, 0.68f), 0.04f)

/** Recessed segmented-control track tinted by the lamp background + header. */
private fun tabTrack(palette: LampShade): Color =
    boostSaturation(lerp(palette.background, palette.header, 0.18f), 0.06f)

private fun whitelightColorScheme(palette: LampShade): ColorScheme {
    val card = cardFace(palette)
    val track = tabTrack(palette)
    val mutedOnVariant = lerp(palette.dark, palette.background, 0.22f)
    return lightColorScheme(
        primary = palette.accent,
        onPrimary = palette.on,
        primaryContainer = card,
        onPrimaryContainer = palette.dark,
        secondary = palette.dark,
        onSecondary = palette.background,
        secondaryContainer = track,
        onSecondaryContainer = palette.dark,
        tertiary = palette.accent,
        onTertiary = palette.on,
        tertiaryContainer = track,
        onTertiaryContainer = palette.dark,
        background = palette.background,
        onBackground = palette.dark,
        surface = card,
        onSurface = palette.dark,
        surfaceVariant = boostSaturation(lerp(palette.background, White, 0.34f), 0.04f),
        onSurfaceVariant = mutedOnVariant,
        outline = lerp(palette.dark, palette.background, 0.38f),
        outlineVariant = lerp(palette.dark, palette.background, 0.74f),
        inverseSurface = palette.dark,
        inverseOnSurface = palette.background,
        inversePrimary = palette.lamp,
        surfaceDim = palette.background,
        surfaceBright = White,
        surfaceContainerLowest = White,
        surfaceContainerLow = card,
        surfaceContainer = card,
        surfaceContainerHigh = boostSaturation(lerp(palette.background, White, 0.46f), 0.04f),
        surfaceContainerHighest = boostSaturation(lerp(palette.background, White, 0.30f), 0.04f),
        scrim = LagoonInk,
        error = Danger,
        onError = White,
        errorContainer = DangerContainer,
        onErrorContainer = Danger,
        surfaceTint = palette.accent,
    )
}

private val WhitelightShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
)

/**
 * Single app-wide Material 3 theme driven by the active seven-token [palette]
 * from `bakery_ui.html`: accent (`primary`), dark ink (`onBackground`/`onSurface`),
 * bg (`background`), on (`onPrimary`), header + headerText (used by the shell
 * and drawer) and lamp (used by the beam/glow).
 */
@Composable
fun WhitelightTheme(
    palette: LampShade = LampShades.first(),
    content: @Composable () -> Unit,
) {
    val scheme = remember(palette) { whitelightColorScheme(palette) }
    CompositionLocalProvider(LocalLampAccent provides palette.accent) {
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
