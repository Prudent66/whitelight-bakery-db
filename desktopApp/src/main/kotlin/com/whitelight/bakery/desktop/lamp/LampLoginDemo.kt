package com.whitelight.bakery.desktop.lamp

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay

/**
 * The prototype's scripted cursor / auto-typing demonstration.
 *
 * It is **off in app builds**: [ENABLED_BY_DEFAULT] is a compile-time `false`
 * and every screen additionally ANDs it with `BuildConfig.DEBUG`, so the login
 * form never fills itself in or pulls the cord on its own. A debug preview
 * harness may flip [ENABLED_BY_DEFAULT] locally to replay the demo; release
 * builds stay inert because `BuildConfig.DEBUG` is false there.
 */
object LampLoginDemo {
    /** Keep this `false`; only a local debug preview should change it. */
    const val ENABLED_BY_DEFAULT: Boolean = false

    fun isEnabled(debugBuild: Boolean): Boolean = debugBuild && ENABLED_BY_DEFAULT
}

/** One step of the scripted demo. */
sealed interface LampDemoStep {
    data object PullCord : LampDemoStep
    data class TypeEmail(val text: String) : LampDemoStep
    data class TypePassword(val text: String) : LampDemoStep
    data object ShowSignUp : LampDemoStep
}

/** Sample credentials used only by the scripted demo. */
data class LampDemoScript(
    val email: String = "manager@whitelight.com",
    val password: String = "bakery123",
)

/**
 * Drives [LampDemoStep]s on a timer when (and only when) [enabled] is true.
 * With the default flags it never starts, so nothing changes in a normal build.
 */
@Composable
fun LampScriptedDemo(
    enabled: Boolean,
    script: LampDemoScript = LampDemoScript(),
    onStep: (LampDemoStep) -> Unit,
) {
    if (!enabled) return
    LaunchedEffect(script) {
        while (true) {
            delay(900)
            onStep(LampDemoStep.PullCord)
            delay(900)
            onStep(LampDemoStep.TypeEmail(script.email))
            delay(700)
            onStep(LampDemoStep.TypePassword(script.password))
            delay(900)
            onStep(LampDemoStep.ShowSignUp)
            delay(1200)
        }
    }
}
