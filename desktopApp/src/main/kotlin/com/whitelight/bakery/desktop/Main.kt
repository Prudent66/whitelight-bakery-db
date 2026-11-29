package com.whitelight.bakery.desktop

import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.exitApplication

fun main() = application {
    Window(
        onCloseRequest = ::exitApplication,
        title = "Whitelight Bakery - Owner Dashboard",
    ) {
        WhitelightDesktopTheme {
            val role = DesktopRoleProvider.currentRole()
            OwnerAccessGate(role = role) {
                OwnerDashboardScreen()
            }
        }
    }
}
