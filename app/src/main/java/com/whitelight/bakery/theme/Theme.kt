package com.whitelight.bakery.theme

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

private val WhitelightColorScheme = lightColorScheme(
    primary = BrandPrimary,
    onPrimary = White,
    primaryContainer = Highlight,
    onPrimaryContainer = BrandPrimaryDark,
    secondary = BrandAccent,
    onSecondary = White,
    secondaryContainer = LightBlue,
    onSecondaryContainer = BrandPrimaryDark,
    tertiary = BrandPrimaryDark,
    onTertiary = White,
    background = AppBackground,
    onBackground = BrandPrimaryDark,
    surface = White,
    onSurface = BrandPrimaryDark,
    surfaceVariant = Highlight,
    onSurfaceVariant = MutedText,
    outline = Border,
    outlineVariant = Border,
    error = Danger,
    onError = White,
    errorContainer = DangerContainer,
    onErrorContainer = Danger,
    surfaceTint = BrandPrimary,
)

private val WhitelightShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
)

/** Single app-wide Material 3 theme with the Whitelight blue-and-white identity. */
@Composable
fun WhitelightTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = WhitelightColorScheme,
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
