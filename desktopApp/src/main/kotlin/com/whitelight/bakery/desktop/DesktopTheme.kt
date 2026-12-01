package com.whitelight.bakery.desktop

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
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

private val DesktopColorScheme = lightColorScheme(
    primary = DesktopPrimary,
    onPrimary = DesktopWhite,
    primaryContainer = DesktopHighlight,
    onPrimaryContainer = DesktopPrimaryDark,
    secondary = DesktopAccent,
    onSecondary = DesktopWhite,
    secondaryContainer = DesktopLightBlue,
    onSecondaryContainer = DesktopPrimaryDark,
    tertiary = DesktopPrimaryDark,
    onTertiary = DesktopWhite,
    background = DesktopBackground,
    onBackground = DesktopPrimaryDark,
    surface = DesktopWhite,
    onSurface = DesktopPrimaryDark,
    surfaceVariant = DesktopHighlight,
    onSurfaceVariant = DesktopMuted,
    outline = DesktopBorder,
    outlineVariant = DesktopBorder,
    error = DesktopDanger,
    onError = DesktopWhite,
    errorContainer = DesktopDangerContainer,
    onErrorContainer = DesktopDanger,
    surfaceTint = DesktopPrimary,
)

private val DesktopShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
)

@Composable
fun WhitelightDesktopTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DesktopColorScheme,
        typography = Typography(),
        shapes = DesktopShapes,
        content = content,
    )
}

/** Vintage bold-italic script for the bakery name and welcome copy. */
@Composable
fun DesktopScriptStyle(
    base: TextStyle = MaterialTheme.typography.titleLarge,
    color: Color = DesktopPrimary,
): TextStyle = base.copy(
    fontFamily = FontFamily.Cursive,
    fontWeight = FontWeight.Bold,
    fontStyle = FontStyle.Italic,
    letterSpacing = 0.4.sp,
    color = color,
)
