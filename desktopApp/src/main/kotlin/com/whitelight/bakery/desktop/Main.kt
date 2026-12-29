package com.whitelight.bakery.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

fun main() = application {
    // Auth fetches, periodic permission refreshes and post-network state
    // updates run on a dedicated background scope so JSON deserialization and
    // list rebuilds never starve the Compose UI thread while the starfield and
    // lamp animations are on screen.
    val scope = remember { CoroutineScope(SupervisorJob() + Dispatchers.Default) }
    DisposableEffect(scope) {
        onDispose { scope.cancel() }
    }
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
        GlassDoorTransitionController(scope, reducedMotion)
    }
    DisposableEffect(lockController) {
        onDispose { lockController.cancel() }
    }
    val focusManager = LocalFocusManager.current
    // AppState flips `isSignedIn` before its data load finishes. Keep the
    // Login room composed while sign-in is pending so the enter transition
    // starts over the login frame, never over a flashed workspace.
    var signInPending by remember(state) { mutableStateOf(false) }
    var enterHandled by remember(state) { mutableStateOf(false) }
    val requestSignOut: () -> Unit = remember(lockController, focusManager, state) {
        {
            focusManager.clearFocus()
            signInPending = false
            enterHandled = false
            lockController.requestSignOut { onComplete -> state.signOut(onComplete) }
        }
    }
    // Arm the enter transition at the auth flip, not after AppState's
    // suspended data load, while keeping the Login room composed underneath.
    LaunchedEffect(state.isSignedIn, signInPending, state.isApproved, state.isRemoved) {
        if (state.isSignedIn && signInPending && state.isApproved && !state.isRemoved && !enterHandled) {
            enterHandled = true
            signInPending = false
            lockController.requestEnter()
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
                !state.isSignedIn || signInPending || (
                    lockController.phase.isEnterPhase && !lockController.showSignedInContent
                    ) -> key(lockController.loginResetKey) {
                    DesktopSignInScreen(
                        state = state,
                        onLampStageChanged = onLampStageChanged,
                        onSignedIn = {
                            if (state.isApproved && !state.isRemoved && !enterHandled) {
                                enterHandled = true
                                lockController.requestEnter()
                            }
                        },
                        onSignInStarted = {
                            signInPending = true
                            enterHandled = false
                        },
                        onSignInFinished = { signInPending = false },
                        hideHeroEmblem = lockController.hideLoginEmblem,
                        onEmblemBoundsChanged = lockController::updateLoginEmblemBounds,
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
                        hideHeaderEmblem = lockController.hideHeaderEmblem,
                        onHeaderEmblemBoundsChanged = lockController::updateHeaderEmblemBounds,
                        revealToken = lockController.revealToken,
                        counterToken = lockController.counterToken,
                    )
                }
            }
        }
        if (lockController.phase != GlassDoorPhase.Idle) {
            GlassDoorLockOverlay(
                accent = lampShade(lampStage).accent,
                title = { lockController.title },
                status = { lockController.status },
                doorClosed = { lockController.doorClosed.value },
                arcProgress = { lockController.arcProgress.value },
                ringAlpha = { lockController.ringAlpha.value },
                titleAlpha = { lockController.titleAlpha.value },
                dustAlpha = { lockController.dustAlpha.value },
                emblemProgress = { lockController.emblemProgress.value },
                emblemToTarget = { lockController.emblemToTarget },
                emblemFrom = { lockController.emblemFrom },
                emblemTo = { lockController.emblemTo },
                reducedMotion = reducedMotion,
                modifier = Modifier.matchParentSize().zIndex(2f),
            )
        }
    }
}
