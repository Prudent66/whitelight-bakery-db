package com.whitelight.bakery.desktop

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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Same blue/white identity as the Android app, tuned for a wide desktop canvas.
val DesktopPrimary = Color(0xFF1E3A8A)
val DesktopPrimaryDark = Color(0xFF172E6E)
val DesktopAccent = Color(0xFF2563EB)
val DesktopGolden = Color(0xFFEAB308)
val DesktopGoldenDark = Color(0xFFF59E0B)
val DesktopWheatGold = DesktopGolden
val DesktopWhite = Color(0xFFFFFFFF)
val DesktopLightBlue = Color(0xFFDBEAFE)
val DesktopHighlight = Color(0xFFEFF6FF)
val DesktopBorder = Color(0xFFE2E8F0)
val DesktopBackground = Color(0xFFF8FAFC)
val DesktopMuted = Color(0xFF64748B)
val DesktopSuccess = Color(0xFF16A34A)
val DesktopSuccessContainer = Color(0xFFDCFCE7)
val DesktopWarning = Color(0xFFF59E0B)
val DesktopWarningContainer = Color(0xFFFEF3C7)
val DesktopDanger = Color(0xFFDC2626)
val DesktopDangerContainer = Color(0xFFFEE2E2)

private val LagoonInk = Color(0xFF0A0D12)
private val InkOnDark = Color(0xFFF8FAFC)
private val WhiteTone = Color(0xFF64748B)
private val WhiteReadable = Color(0xFF475569)

/** Raw active lamp accent, kept vivid for in-app emblems and accent tinting. */
val LocalLampAccent = staticCompositionLocalOf { DesktopAccent }

/**
 * Normalises the near-white lamp shade to a cool slate tone so its containers,
 * borders and badges stay visible instead of washing out against white cards.
 */
private fun safeLuminance(color: Color): Float =
    if (color.isSpecified) color.luminance().takeIf { it.isFinite() } ?: 0f else 0f

private fun accentTone(accent: Color): Color =
    if (safeLuminance(accent) > 0.86f) lerp(accent, WhiteTone, 0.55f) else accent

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
 * [background]. Keeps sidebar, header and badge text legible in every lamp mode,
 * including the white and the vivid amber / cyan / green shades.
 */
fun desktopHighContrastContent(background: Color): Color =
    if (contrastRatio(background, LagoonInk) >= contrastRatio(background, InkOnDark)) {
        LagoonInk
    } else {
        InkOnDark
    }

/** Mixes the lamp accent into white: 0 is pure white, 1 is the full accent tone. */
fun desktopLampWash(accent: Color, strength: Float): Color {
    val safeStrength = if (strength.isFinite()) strength.coerceIn(0f, 1f) else 0f
    return lerp(DesktopWhite, accentTone(accent), safeStrength)
}

/**
 * Strong lamp-reactive fill for the desktop sidebar and header bars. Dark
 * shades become deep saturated panels with light ink; bright shades stay vivid
 * with dark ink. Pair with [desktopHighContrastContent] for text and icons.
 */
fun desktopLampAccentSurface(accent: Color): Color {
    val lum = safeLuminance(accent)
    return when {
        lum > 0.80f -> desktopLampWash(accent, 0.26f)
        lum > 0.42f -> lerp(DesktopWhite, accentTone(accent), 0.88f)
        else -> lerp(accent, LagoonInk, 0.52f)
    }
}

private fun vividAccent(accent: Color): Color = when {
    safeLuminance(accent) > 0.86f -> lerp(accent, WhiteTone, 0.42f)
    safeLuminance(accent) > 0.55f -> lerp(accent, LagoonInk, 0.34f)
    safeLuminance(accent) > 0.20f -> lerp(accent, LagoonInk, 0.08f)
    else -> lerp(accent, LagoonInk, 0.06f)
}

private fun readableAccent(accent: Color): Color = when {
    safeLuminance(accent) > 0.86f -> WhiteReadable
    safeLuminance(accent) > 0.55f -> lerp(accent, LagoonInk, 0.62f)
    safeLuminance(accent) > 0.20f -> lerp(accent, LagoonInk, 0.52f)
    else -> lerp(accent, LagoonInk, 0.38f)
}

private fun desktopColorScheme(accent: Color): ColorScheme {
    val tone = accentTone(accent)
    val vivid = vividAccent(accent)
    val readable = readableAccent(accent)
    // Containers and borders carry far more of the lamp pigment than the old
    // pale alpha washes while staying light enough for dark ink.
    val primaryContainer = desktopLampWash(accent, 0.42f)
    val secondaryContainer = desktopLampWash(accent, 0.62f)
    val surfaceVariant = desktopLampWash(accent, 0.20f)
    val mutedOnVariant = lerp(desktopHighContrastContent(surfaceVariant), surfaceVariant, 0.20f)
    return lightColorScheme(
        primary = vivid,
        onPrimary = desktopHighContrastContent(vivid),
        primaryContainer = primaryContainer,
        onPrimaryContainer = desktopHighContrastContent(primaryContainer),
        secondary = readable,
        onSecondary = desktopHighContrastContent(readable),
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = desktopHighContrastContent(secondaryContainer),
        tertiary = readable,
        onTertiary = desktopHighContrastContent(readable),
        background = DesktopBackground,
        onBackground = DesktopPrimaryDark,
        surface = DesktopWhite,
        onSurface = DesktopPrimaryDark,
        surfaceVariant = surfaceVariant,
        onSurfaceVariant = mutedOnVariant,
        outline = lerp(tone, LagoonInk, 0.16f),
        outlineVariant = lerp(tone, DesktopWhite, 0.32f),
        error = DesktopDanger,
        onError = DesktopWhite,
        errorContainer = DesktopDangerContainer,
        onErrorContainer = DesktopDanger,
        surfaceTint = accent,
    )
}

private val DesktopShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
)

@Composable
fun WhitelightDesktopTheme(
    accent: Color = DesktopAccent,
    content: @Composable () -> Unit,
) {
    val scheme = remember(accent) { desktopColorScheme(accent) }
    CompositionLocalProvider(LocalLampAccent provides accent) {
        MaterialTheme(
            colorScheme = scheme,
            typography = Typography(),
            shapes = DesktopShapes,
            content = content,
        )
    }
}

/** Upright bold script for the bakery name, welcome copy and dashboard titles. */
@Composable
fun DesktopScriptStyle(
    base: TextStyle = MaterialTheme.typography.titleLarge,
    color: Color = DesktopPrimary,
): TextStyle = base.copy(
    fontFamily = FontFamily.Cursive,
    fontWeight = FontWeight.Bold,
    letterSpacing = 0.4.sp,
    color = color,
)
