package com.whitelight.bakery.desktop.lamp

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos

/**
 * A single lightweight frame clock for slow decorative motion such as the
 * starfield and door dust. The Compose animation engine creates a separate
 * transition/channel for every infinite animation; this helper uses one
 * frame-clock coroutine and only publishes a new phase when the requested
 * frame interval has elapsed, so draw-only consumers stay off the recomposition
 * path and run at a bounded cadence even on high-refresh displays.
 */
@Composable
internal fun rememberDesktopPhase(
    durationMillis: Int,
    reducedMotion: Boolean,
    maxFps: Int = 30,
): State<Float> {
    val phase = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(durationMillis, reducedMotion, maxFps) {
        phase.floatValue = 0f
        if (reducedMotion) return@LaunchedEffect
        val durationNanos = durationMillis.coerceAtLeast(1).toLong() * 1_000_000L
        val minFrameNanos = 1_000_000_000L / maxFps.coerceIn(1, 120)
        var startNanos = Long.MIN_VALUE
        var lastUpdateNanos = Long.MIN_VALUE
        while (true) {
            withFrameNanos { frameNanos ->
                if (startNanos == Long.MIN_VALUE) startNanos = frameNanos
                if (lastUpdateNanos == Long.MIN_VALUE || frameNanos - lastUpdateNanos >= minFrameNanos) {
                    lastUpdateNanos = frameNanos
                    val elapsed = ((frameNanos - startNanos) % durationNanos).coerceAtLeast(0L)
                    phase.floatValue = elapsed.toFloat() / durationNanos.toFloat()
                }
            }
        }
    }
    return phase
}
