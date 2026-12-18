package com.whitelight.bakery.desktop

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

private fun accentTint(accent: Color, alpha: Float): Color {
    // The white shade needs a touch of ink, otherwise borders and containers
    // would vanish against the light dashboard surfaces.
    val tone = if (accent.luminance() > 0.86f) lerp(accent, LagoonInk, 0.24f) else accent
    return tone.copy(alpha = alpha).compositeOver(DesktopWhite)
}

private fun interactiveAccent(accent: Color): Color = when {
    accent.luminance() > 0.55f -> lerp(accent, LagoonInk, 0.56f)
    accent.luminance() > 0.20f -> lerp(accent, LagoonInk, 0.22f)
    else -> accent
}

private fun desktopColorScheme(accent: Color): ColorScheme {
    val interactive = interactiveAccent(accent)
    val onInteractive = if (interactive.luminance() > 0.38f) LagoonInk else DesktopWhite
    return lightColorScheme(
        primary = interactive,
        onPrimary = onInteractive,
        primaryContainer = accentTint(accent, 0.12f),
        onPrimaryContainer = DesktopPrimaryDark,
        secondary = interactive,
        onSecondary = onInteractive,
        secondaryContainer = accentTint(accent, 0.18f),
        onSecondaryContainer = DesktopPrimaryDark,
        tertiary = DesktopPrimaryDark,
        onTertiary = DesktopWhite,
        background = DesktopBackground,
        onBackground = DesktopPrimaryDark,
        surface = DesktopWhite,
        onSurface = DesktopPrimaryDark,
        surfaceVariant = accentTint(accent, 0.06f),
        onSurfaceVariant = DesktopMuted,
        outline = accentTint(accent, 0.34f),
        outlineVariant = accentTint(accent, 0.18f),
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
    MaterialTheme(
        colorScheme = scheme,
        typography = Typography(),
        shapes = DesktopShapes,
        content = content,
    )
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
