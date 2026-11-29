package com.whitelight.bakery.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val WhitelightColorScheme = lightColorScheme(
    primary = BrandPrimary,
    onPrimary = White,
    primaryContainer = LightBlue,
    onPrimaryContainer = BrandPrimary,
    secondary = BrandPrimary,
    onSecondary = White,
    secondaryContainer = LightBlue,
    onSecondaryContainer = BrandPrimary,
    background = AppBackground,
    onBackground = BrandPrimary,
    surface = White,
    onSurface = BrandPrimary,
    surfaceVariant = LightBlue,
    onSurfaceVariant = BrandPrimary,
    error = Danger,
    onError = White,
)

/** Single app-wide Material 3 theme. Success and Warning are exposed from Color.kt. */
@Composable
fun WhitelightTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = WhitelightColorScheme,
        typography = Typography(),
        content = content,
    )
}
