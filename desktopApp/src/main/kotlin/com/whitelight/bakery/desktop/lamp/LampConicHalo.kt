package com.whitelight.bakery.desktop.lamp

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp

/**
 * Rotating conic halo around the White Light Bakery emblem, ported from the
 * `.halo::before` ring in `bakery_login.html`: two accent arcs sweeping around
 * the outer 94%..100% mask edge, with an accent bloom behind the logo. The
 * ring rotates once every 4 seconds; reduced motion freezes it. Hidden while
 * the lamp is off, and every radius / stroke is finite-clamped.
 */
@Composable
fun LampConicHalo(
    accent: Color,
    lit: Boolean,
    reveal: Float = 1f,
    modifier: Modifier = Modifier,
) {
    val reducedMotion = rememberReducedMotion()
    val rotation: Float = if (reducedMotion) {
        0f
    } else {
        val transition = rememberInfiniteTransition(label = "lamp-halo-rotate")
        val angle by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 4000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "lamp-halo-angle",
        )
        if (angle.isFinite()) angle.coerceIn(0f, 360f) else 0f
    }
    Canvas(modifier) {
        if (!lit) return@Canvas
        val width = size.width
        val height = size.height
        if (!width.isFinite() || !height.isFinite() || width <= 0f || height <= 0f) return@Canvas
        val revealAmount = if (reveal.isFinite()) reveal.coerceIn(0f, 1f) else 0f
        if (revealAmount <= 0.002f) return@Canvas

        val minDim = minOf(width, height)
        val center = Offset(width / 2f, height / 2f)
        val outerRadius = (minDim * 0.5f).let { if (it.isFinite()) it.coerceIn(1f, 4096f) else 1f }
        val strength = revealAmount.coerceIn(0f, 1f)

        // Soft accent bloom behind the logo (box-shadow 0 0 34px --c 55%).
        val bloomRadius = (outerRadius * 1.28f).coerceIn(1f, 8192f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    accent.copy(alpha = 0.08f * strength),
                    accent.copy(alpha = 0.22f * strength),
                    accent.copy(alpha = 0.42f * strength),
                    accent.copy(alpha = 0.30f * strength),
                    accent.copy(alpha = 0.10f * strength),
                    Color.Transparent,
                ),
                center = center,
                radius = bloomRadius,
            ),
            radius = bloomRadius,
            center = center,
        )

        // Masked outer ring: 94%..100% of the radius.
        val ringWidth = (outerRadius * 0.06f).coerceIn(2f, 14f)
        val ringRadius = (outerRadius - ringWidth * 0.5f).coerceIn(1f, 4096f)
        val accentBright = lerp(accent, Color.White, 0.14f)
        val ringColors = listOf(
            Color.Transparent,
            accent.copy(alpha = 0.20f * strength),
            accentBright.copy(alpha = 0.94f * strength),
            accent.copy(alpha = 0.34f * strength),
            Color.Transparent,
            Color.Transparent,
            accent.copy(alpha = 0.18f * strength),
            accentBright.copy(alpha = 0.88f * strength),
            accent.copy(alpha = 0.42f * strength),
            accent.copy(alpha = 0.10f * strength),
            Color.Transparent,
            Color.Transparent,
        )
        val glowColors = ringColors.map { it.copy(alpha = it.alpha * 0.20f) }

        withTransform({ rotate(rotation, center) }) {
            // Layered soft glow strokes behind the crisp conic ring.
            drawCircle(
                brush = Brush.sweepGradient(glowColors, center),
                radius = ringRadius,
                center = center,
                style = Stroke(width = (ringWidth * 3.8f).coerceIn(1f, 48f), cap = StrokeCap.Round),
            )
            drawCircle(
                brush = Brush.sweepGradient(glowColors, center),
                radius = ringRadius,
                center = center,
                style = Stroke(width = (ringWidth * 2.0f).coerceIn(1f, 28f), cap = StrokeCap.Round),
            )
            drawCircle(
                brush = Brush.sweepGradient(ringColors, center),
                radius = ringRadius,
                center = center,
                style = Stroke(width = ringWidth, cap = StrokeCap.Round),
            )
        }
    }
}
