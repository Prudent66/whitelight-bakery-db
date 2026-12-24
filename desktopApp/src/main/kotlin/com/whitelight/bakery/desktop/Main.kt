package com.whitelight.bakery.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.zIndex
import com.whitelight.bakery.desktop.lamp.LampUiPreferences
import com.whitelight.bakery.desktop.lamp.lampShade
import com.whitelight.bakery.desktop.lamp.rememberReducedMotion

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
        WhitelightDesktopTheme(palette = lampShade(lampStage)) {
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
    val scope = rememberCoroutineScope()
    val reducedMotion = rememberReducedMotion()
    val lockController = remember(scope, reducedMotion) {
        SignOutLockController(scope, reducedMotion)
    }
    DisposableEffect(lockController) {
        onDispose { lockController.cancel() }
    }
    val focusManager = LocalFocusManager.current
    val requestSignOut: () -> Unit = remember(lockController, focusManager, state) {
        {
            focusManager.clearFocus()
            lockController.requestSignOut { onComplete -> state.signOut(onComplete) }
        }
    }
    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val closed = lockController.doorClosed.value
                        .takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
                    val scale = 1f - 0.10f * closed
                    scaleX = scale
                    scaleY = scale
                    alpha = 1f - 0.60f * closed
                },
        ) {
            when {
                !state.hasConfig -> DesktopConfigMissingScreen()
                !state.isSignedIn -> key(lockController.loginResetKey) {
                    DesktopSignInScreen(
                        state = state,
                        onLampStageChanged = onLampStageChanged,
                    )
                }
                state.isRemoved -> DesktopRemovedFromAppScreen(state, onSignOut = requestSignOut)
                !state.isApproved -> DesktopAwaitingApprovalScreen(state, onSignOut = requestSignOut)
                else -> OwnerAccessGate(
                    role = state.role,
                    onSignOut = requestSignOut,
                ) {
                    DesktopOwnerScreen(
                        state = state,
                        lampStage = lampStage,
                        onLampStageChanged = onLampStageChanged,
                        onSignOut = requestSignOut,
                    )
                }
            }
        }
        if (lockController.phase != SignOutLockPhase.Idle) {
            GlassDoorLockOverlay(
                accent = lampShade(lampStage).accent,
                status = { lockController.status },
                doorClosed = { lockController.doorClosed.value },
                arcProgress = { lockController.arcProgress.value },
                contentAlpha = { lockController.contentAlpha.value },
                reducedMotion = reducedMotion,
                modifier = Modifier.matchParentSize().zIndex(2f),
            )
        }
    }
}
