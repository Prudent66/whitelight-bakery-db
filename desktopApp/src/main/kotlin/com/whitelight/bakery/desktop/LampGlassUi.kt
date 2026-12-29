package com.whitelight.bakery.desktop

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipRect
import com.whitelight.bakery.desktop.lamp.rememberReducedMotion

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Clean, sharp icon-button container matching the shared `.ib` style:
 * ~11% white translucent fill, a crisp 1dp white ~33% top highlight and a
 * tight bottom-right drop shadow (no diffuse halo). Click handling stays on
 * Material 3 IconButton with an unconditional MutableInteractionSource.
 */
@Composable
internal fun LampGlassIconButton(
    onClick: () -> Unit,
    imageVector: ImageVector,
    contentDescription: String,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    cornerRadius: Dp = 14.dp,
    interactionSource: MutableInteractionSource? = null,
    sheenPhase: State<Float>? = null,
    sheenHighlight: Color = Color.White,
) {
    val fallbackSource = remember { MutableInteractionSource() }
    val source = interactionSource ?: fallbackSource
    val shape = RoundedCornerShape(cornerRadius)
    Box(
        modifier = modifier
            .size(size)
            .drawBehind { drawTightGlassShadow(cornerRadius.toPx()) }
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.14f),
                        Color.White.copy(alpha = 0.07f),
                    ),
                ),
            )
            .lampGlassSheen(sheenPhase, highlight = sheenHighlight, alpha = 0.16f)
            .drawWithContent {
                drawContent()
                val width = this.size.width
                val height = this.size.height
                if (!width.isFinite() || !height.isFinite() || width <= 0f || height <= 0f) return@drawWithContent
                val lineHeight = 1.dp.toPx().coerceAtMost(height * 0.20f).coerceAtLeast(0.5f)
                drawRect(
                    color = Color.White.copy(alpha = 0.33f),
                    topLeft = Offset(0f, 0f),
                    size = Size(width, lineHeight),
                )
            },
    ) {
        IconButton(
            onClick = onClick,
            modifier = Modifier.fillMaxSize(),
            interactionSource = source,
        ) {
            Icon(
                imageVector = imageVector,
                contentDescription = contentDescription,
                tint = tint,
            )
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawTightGlassShadow(corner: Float) {
    val width = size.width
    val height = size.height
    if (!width.isFinite() || !height.isFinite() || width <= 0f || height <= 0f) return
    val lift = 2.dp.toPx().coerceAtMost(minOf(width, height) * 0.18f)
    if (!lift.isFinite() || lift <= 0f) return
    repeat(2) { layer ->
        val spread = (lift * (0.35f + layer * 0.90f)).coerceIn(0f, minOf(width, height) * 0.25f)
        val alpha = 0.28f * (if (layer == 0) 0.62f else 0.34f)
        val shadowWidth = (width + spread * 2f).coerceIn(1f, 8192f)
        val shadowHeight = (height + spread * 2f).coerceIn(1f, 8192f)
        val dx = ((shadowWidth - width) / 2f).coerceAtLeast(0f)
        val dy = ((shadowHeight - height) / 2f).coerceAtLeast(0f)
        val radius = (corner + spread).coerceAtMost(minOf(shadowWidth, shadowHeight) / 2f)
        drawRoundRect(
            color = Color.Black.copy(alpha = alpha),
            topLeft = Offset(lift - dx, lift - dy),
            size = Size(shadowWidth, shadowHeight),
            cornerRadius = CornerRadius(radius, radius),
        )
    }
}

/**
 * Shared slow phase for the periodic glass sheen sweep. Returns a static -1
 * state when reduced motion is requested so callers can skip the sweep
 * entirely. The returned state is read inside draw lambdas, never in
 * composition, so the sweep only invalidates drawing instead of recomposing
 * the header, sidebar, card or button tree on every frame.
 */
@Composable
internal fun rememberLampSheenPhase(label: String): State<Float> {
    val reducedMotion = rememberReducedMotion()
    val still = remember { mutableStateOf(-1f) }
    if (reducedMotion) return still
    val transition = rememberInfiniteTransition(label = label)
    return transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = 3600,
                delayMillis = 1800,
                easing = LinearEasing,
            ),
            repeatMode = RepeatMode.Restart,
        ),
        label = "$label-phase",
    )
}

/**
 * Subtle diagonal glass highlight sweeping across a glass header or nav bar.
 * Drawn behind children, clipped to the layout bounds, and every animated
 * value is finite-checked and clamped so it can never escape the surface.
 * The animated [phase] is read in the draw phase, keeping the sweep off the
 * composition and layout passes.
 */
internal fun Modifier.lampGlassSheen(
    phase: State<Float>?,
    highlight: Color = Color.White,
    alpha: Float = 0.12f,
): Modifier = drawWithCache {
    val width = size.width
    val height = size.height
    val drawable = width.isFinite() && height.isFinite() && width > 0f && height > 0f
    val safeAlpha = if (alpha.isFinite()) alpha.coerceIn(0f, 0.25f) else 0f
    val minBand = 18.dp.toPx().coerceAtMost(width * 0.5f)
    val maxBand = (96.dp.toPx()).coerceAtMost(width * 0.6f)
    val lowerBand = minOf(minBand, maxBand)
    val bandWidth = (width * 0.16f).let {
        if (it.isFinite()) it.coerceIn(lowerBand, maxBand) else lowerBand
    }
    val skew = (height * 0.55f).let {
        if (it.isFinite()) it.coerceIn(0f, 4096f) else 0f
    }
    val travel = width + bandWidth * 2f + skew * 2f
    // Band path and gradient are built once per size/highlight; the animated
    // sweeps only translate that cached band in the draw phase.
    val bandPath = if (drawable && travel.isFinite() && travel > 0f && safeAlpha > 0.002f) {
        Path().apply {
            moveTo(-skew, 0f)
            lineTo(bandWidth - skew, 0f)
            lineTo(bandWidth + skew, height)
            lineTo(skew, height)
            close()
        }
    } else {
        null
    }
    val sheenBrush = if (bandPath != null) {
        Brush.linearGradient(
            colors = listOf(
                Color.Transparent,
                highlight.copy(alpha = safeAlpha),
                Color.Transparent,
            ),
            start = Offset(-bandWidth - skew, 0f),
            end = Offset(bandWidth + skew, height),
        )
    } else {
        null
    }
    onDrawBehind {
        val rawPhase = phase?.value ?: return@onDrawBehind
        if (!rawPhase.isFinite() || rawPhase < 0f) return@onDrawBehind
        if (bandPath == null || sheenBrush == null) return@onDrawBehind
        val safePhase = rawPhase.coerceIn(0f, 1f)
        val center = (-bandWidth - skew + safePhase * travel).coerceIn(
            -bandWidth - skew,
            width + bandWidth + skew,
        )
        clipRect(0f, 0f, width, height) {
            withTransform({ translate(center, 0f) }) {
                drawPath(path = bandPath, brush = sheenBrush)
            }
        }
    }
}
