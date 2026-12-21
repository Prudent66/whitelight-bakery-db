package com.whitelight.bakery.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import com.whitelight.bakery.desktop.lamp.LampUiPreferences
import com.whitelight.bakery.desktop.lamp.lampAccent

fun main() = application {
    val scope = rememberCoroutineScope()
    val state = remember(scope) { DesktopAppState(scope) }
    val title = if (state.hasConfig && state.isSignedIn && !state.isRemoved && state.isApproved) {
        "White Light Bakery - Owner Dashboard"
    } else {
        "White Light Bakery"
    }

    Window(
        onCloseRequest = ::exitApplication,
        title = title,
        icon = painterResource("icon.png"),
    ) {
        var lampStage by remember { mutableStateOf(LampUiPreferences.readStage()) }
        val updateLampStage: (Int) -> Unit = { stage ->
            lampStage = stage
            LampUiPreferences.writeStage(stage)
        }
        WhitelightDesktopTheme(accent = lampAccent(lampStage)) {
            DesktopRoot(
                state = state,
                lampStage = lampStage,
                onLampStageChanged = updateLampStage,
            )
        }
    }
}

@Composable
private fun DesktopRoot(
    state: DesktopAppState,
    lampStage: Int,
    onLampStageChanged: (Int) -> Unit,
) {
    when {
        !state.hasConfig -> DesktopConfigMissingScreen()
        !state.isSignedIn -> DesktopSignInScreen(
            state = state,
            onLampStageChanged = onLampStageChanged,
        )
        state.isRemoved -> DesktopRemovedFromAppScreen(state)
        !state.isApproved -> DesktopAwaitingApprovalScreen(state)
        else -> OwnerAccessGate(
            role = state.role,
            onSignOut = { state.signOut {} },
        ) {
            DesktopOwnerScreen(
                state = state,
                lampStage = lampStage,
                onLampStageChanged = onLampStageChanged,
            )
        }
    }
}
