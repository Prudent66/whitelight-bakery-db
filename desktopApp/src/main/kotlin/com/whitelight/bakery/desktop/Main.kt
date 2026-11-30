package com.whitelight.bakery.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.exitApplication

fun main() = application {
    Window(
        onCloseRequest = ::exitApplication,
        title = "Whitelight Bakery - Owner Dashboard",
    ) {
        WhitelightDesktopTheme {
            val scope = rememberCoroutineScope()
            val state = remember(scope) { DesktopAppState(scope) }
            DesktopRoot(state)
        }
    }
}

@Composable
private fun DesktopRoot(state: DesktopAppState) {
    when {
        !state.hasConfig -> DesktopConfigMissingScreen()
        !state.isSignedIn -> DesktopSignInScreen(state)
        state.isRemoved -> DesktopRemovedFromAppScreen(state)
        !state.isApproved -> DesktopAwaitingApprovalScreen(state)
        else -> OwnerAccessGate(
            role = state.role,
            onSignOut = { state.signOut {} },
        ) {
            DesktopOwnerScreen(state)
        }
    }
}
