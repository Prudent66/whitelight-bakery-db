package com.whitelight.bakery.ui.lamp

import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import kotlin.math.PI
import kotlin.math.sin

/**
 * True when the device has animations disabled (Accessibility / Developer
 * options). Android exposes this through the global animator scale settings.
 */
@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            val resolver = context.contentResolver
            val animatorScale = Settings.Global.getFloat(
                resolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            )
            val transitionScale = Settings.Global.getFloat(
                resolver,
                Settings.Global.TRANSITION_ANIMATION_SCALE,
                1f,
            )
            animatorScale == 0f || transitionScale == 0f
        }.getOrDefault(false)
    }
}

/**
 * Shared slow phase for the lamp's floating motion. Returns a static state when
 * reduced motion is requested so all floats smoothly stay at zero.
 */
@Composable
fun rememberLampFloatPhase(): State<Float> {
    val reducedMotion = rememberReducedMotion()
    val still = remember { mutableStateOf(0f) }
    if (reducedMotion) return still
    val transition = rememberInfiniteTransition(label = "lamp-float")
    return transition.animateFloat(
        initialValue = 0f,
        targetValue = (PI * 2.0).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 9000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "lamp-float-phase",
    )
}

/**
 * Gentle vertical float. [paused] eases the item to rest at zero so focus,
 * typing, button presses and error shakes never fight a moving target.
 */
@Composable
fun Modifier.lampFloat(
    phase: State<Float>,
    offset: Float,
    amplitude: Dp,
    paused: Boolean,
): Modifier {
    val reducedMotion = rememberReducedMotion()
    val density = LocalDensity.current
    val target = if (reducedMotion || paused) 0f else with(density) { amplitude.toPx() }
    val amplitudePx by animateFloatAsState(
        targetValue = target,
        animationSpec = tween(durationMillis = 240),
        label = "lamp-float-amplitude",
    )
    return this.graphicsLayer {
        translationY = if (amplitudePx == 0f) {
            0f
        } else {
            sin(phase.value + offset) * amplitudePx
        }
    }
}

/**
 * Soft breathing scale/opacity used by the login tagline. It eases to rest at
 * scale 1 and full opacity when [paused] (focus, typing, press, error) or when
 * reduced motion is requested.
 */
@Composable
fun Modifier.lampBreathe(
    phase: State<Float>,
    offset: Float,
    paused: Boolean,
    amount: Float = 0.04f,
): Modifier {
    val reducedMotion = rememberReducedMotion()
    val weight by animateFloatAsState(
        targetValue = if (reducedMotion || paused) 0f else 1f,
        animationSpec = tween(durationMillis = 240),
        label = "lamp-breathe-weight",
    )
    return this.graphicsLayer {
        val wave = ((sin(phase.value + offset) + 1f) * 0.5f).coerceIn(0f, 1f)
        val scale = 1f + amount * weight * wave
        scaleX = scale
        scaleY = scale
        alpha = 1f - 0.12f * weight * wave
    }
}
