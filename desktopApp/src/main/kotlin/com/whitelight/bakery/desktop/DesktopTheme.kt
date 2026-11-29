package com.whitelight.bakery.desktop

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Same blue/white palette as the Android app theme.
val DesktopPrimary = Color(0xFF1E3A8A)   // #1E3A8A
val DesktopWhite = Color(0xFFFFFFFF)     // #FFFFFF
val DesktopLightBlue = Color(0xFFDBEAFE) // #DBEAFE
val DesktopBackground = Color(0xFFF8FAFC) // #F8FAFC
val DesktopSuccess = Color(0xFF16A34A)   // #16A34A
val DesktopWarning = Color(0xFFF59E0B)   // #F59E0B
val DesktopDanger = Color(0xFFDC2626)    // #DC2626

private val DesktopColorScheme = lightColorScheme(
    primary = DesktopPrimary,
    onPrimary = DesktopWhite,
    primaryContainer = DesktopLightBlue,
    onPrimaryContainer = DesktopPrimary,
    background = DesktopBackground,
    onBackground = DesktopPrimary,
    surface = DesktopWhite,
    onSurface = DesktopPrimary,
    surfaceVariant = DesktopLightBlue,
    onSurfaceVariant = DesktopPrimary,
    error = DesktopDanger,
    onError = DesktopWhite,
)

@Composable
fun WhitelightDesktopTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DesktopColorScheme,
        typography = Typography(),
        content = content,
    )
}
