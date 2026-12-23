package com.whitelight.bakery.desktop.lamp

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.dp
import kotlin.math.PI

/**
 * Rotating conic halo around the White Light Bakery emblem on the login
 * dashboard. The sweep is driven by the shared lamp phase; reduced motion
 * freezes the halo at its base angle. Every radius/stroke is finite-clamped.
 */
@Composable
fun LampConicHalo(
    accent: Color,
    lit: Boolean,
    reveal: Float = 1f,
    modifier: Modifier = Modifier,
) {
    val phase = rememberLampFloatPhase()
    val reducedMotion = rememberReducedMotion()
    Canvas(modifier) {
        val width = size.width
        val height = size.height
        if (!width.isFinite() || !height.isFinite() || width <= 0f || height <= 0f) return@Canvas
        val minDim = minOf(width, height)
        val center = Offset(width / 2f, height / 2f)
        val radius = (minDim * 0.5f).let { if (it.isFinite()) it.coerceIn(1f, 4096f) else 1f }
        val motion = phase.value.takeIf { it.isFinite() } ?: 0f
        val revealAmount = if (reveal.isFinite()) reveal.coerceIn(0f, 1f) else 0f
        val strength = (if (lit) 0.34f + 0.66f * revealAmount else 0.34f).coerceIn(0f, 1f)
        if (strength <= 0.002f) return@Canvas

        // Soft accent bloom behind the logo.
        val glowRadius = (radius * 1.08f).coerceIn(1f, 4096f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    accent.copy(alpha = 0.14f * strength),
                    accent.copy(alpha = 0.05f * strength),
                    Color.Transparent,
                ),
                center = center,
                radius = glowRadius,
            ),
            radius = glowRadius,
            center = center,
        )

        val rotation = if (reducedMotion) {
            0f
        } else {
            val raw = (motion * 180f / PI.toFloat()) % 360f
            if (raw.isFinite()) raw else 0f
        }
        val ringRadius = (radius * 0.84f).coerceIn(1f, 4096f)
        val strokeWidth = (2.2.dp.toPx() + 1.0.dp.toPx() * strength)
            .let { if (it.isFinite()) it.coerceIn(0.8f, 12f) else 2f }
        val haloColors = listOf(
            Color.Transparent,
            accent.copy(alpha = 0.16f * strength),
            accent.copy(alpha = 0.84f * strength),
            Color.White.copy(alpha = 0.55f * strength),
            accent.copy(alpha = 0.30f * strength),
            Color.Transparent,
        )
        withTransform({ rotate(rotation, center) }) {
            drawCircle(
                brush = Brush.sweepGradient(haloColors, center),
                radius = ringRadius,
                center = center,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
            )
        }
        withTransform({ rotate((rotation * 0.55f + 140f) % 360f, center) }) {
            drawCircle(
                brush = Brush.sweepGradient(
                    listOf(
                        Color.Transparent,
                        Color.White.copy(alpha = 0.30f * strength),
                        accent.copy(alpha = 0.42f * strength),
                        Color.Transparent,
                    ),
                    center,
                ),
                radius = (ringRadius * 0.92f).coerceIn(1f, 4096f),
                center = center,
                style = Stroke(
                    width = (strokeWidth * 0.55f).coerceIn(0.5f, 6f),
                    cap = StrokeCap.Round,
                ),
            )
        }
    }
}
