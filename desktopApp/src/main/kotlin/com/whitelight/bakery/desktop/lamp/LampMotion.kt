package com.whitelight.bakery.desktop.lamp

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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import java.awt.Toolkit
import kotlin.math.PI
import kotlin.math.sin

/**
 * True when reduced motion is requested. Desktop honours an explicit system
 * property / environment override first, then the Windows animation setting.
 */
@Composable
fun rememberReducedMotion(): Boolean = remember {
    val property = System.getProperty("whitelight.reduceMotion")?.toBooleanStrictOrNull()
    val environment = System.getenv("REDUCE_MOTION")?.toBooleanStrictOrNull()
    when {
        property != null -> property
        environment != null -> environment
        else -> runCatching {
            val toolkit = Toolkit.getDefaultToolkit()
            val windowsAnimations = toolkit.getDesktopProperty("win.animation.enabled") as? Boolean
            val awtAnimations = toolkit.getDesktopProperty("awt.animation.enabled") as? Boolean
            windowsAnimations == false || awtAnimations == false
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
