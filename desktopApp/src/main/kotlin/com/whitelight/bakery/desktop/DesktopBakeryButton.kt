package com.whitelight.bakery.desktop

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/**
 * Desktop twin of the Android `BakeryButton`: the same lamp-themeable
 * neumorphic action button used across the sign-in screen and every dashboard
 * action row. Dual soft light/dark shadows, a spring press scale (~0.94) with
 * inner recessed press shadows and inset rim, crisp highlight/underline
 * hairlines, a periodic sheen sweep on primary CTAs, a crisp focus ring and a
 * flat disabled state, while keeping the Material 3 `Button` parameter
 * vocabulary so call sites stay unchanged.
 *
 * Mirrors the Android crash hardening: an unconditional non-null interaction
 * source, Material 3 click handling, and finite/clamped press and shadow values
 * drawn with plain rounded rectangles.
 */
@Composable
fun DesktopBakeryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonDefaults.shape,
    colors: ButtonColors = ButtonDefaults.buttonColors(),
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    interactionSource: MutableInteractionSource? = null,
    lightShadow: Color = Color.White.copy(alpha = 0.92f),
    darkShadow: Color = Color.Black.copy(alpha = 0.30f),
    focusRingColor: Color = MaterialTheme.colorScheme.primary,
    rimColor: Color? = null,
    sheen: Boolean? = null,
    sheenPhase: State<Float>? = null,
    sheenAlpha: Float = 0.27f,
    sheenHighlight: Color = Color.White,
    containerBrush: Brush? = null,
    tightShadow: Boolean = false,
    glassHairline: Color? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val fallbackSource = remember { MutableInteractionSource() }
    val source = interactionSource ?: fallbackSource
    val pressed by source.collectIsPressedAsState()
    val focused by source.collectIsFocusedAsState()
    val layoutDirection = LocalLayoutDirection.current
    val rawPress by animateFloatAsState(
        targetValue = if (pressed && enabled) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.66f, stiffness = Spring.StiffnessMediumLow),
        label = "desktop-bakery-button-press",
    )
    val press = if (rawPress.isFinite()) rawPress.coerceIn(0f, 1f) else 0f
    val container = if (enabled) colors.containerColor else colors.disabledContainerColor
    val shadowWeight = if (enabled) 1f else 0f
    val borderWidth = if (focused && enabled) 2.dp else 1.dp
    val borderColor = when {
        !enabled -> container.copy(alpha = 0.9f)
        focused -> focusRingColor
        rimColor != null -> rimColor
        else -> desktopHighContrastContent(container).copy(alpha = 0.16f)
    }
    // Shared parent sheen can be supplied to keep every drawer/sidebar row
    // in phase; otherwise primary accents get their own short sweep. The
    // animated phase stays a State and is read in the draw phase so the sweep
    // never recomposes the button (or its parent list) on every frame.
    val ownSheenEnabled = sheenPhase == null && enabled &&
        (sheen ?: (container == MaterialTheme.colorScheme.primary))
    val ownSheen: State<Float> = if (ownSheenEnabled) {
        val transition = rememberInfiniteTransition(label = "desktop-bakery-button-sheen")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = 2600,
                    delayMillis = 1200,
                    easing = LinearEasing,
                ),
                repeatMode = RepeatMode.Restart,
            ),
            label = "desktop-bakery-button-sheen-phase",
        )
    } else {
        remember { mutableStateOf(-1f) }
    }
    val resolvedSheenPhase: State<Float>? = when {
        !enabled -> null
        sheenPhase != null -> sheenPhase
        ownSheenEnabled -> ownSheen
        else -> null
    }

    Button(
        onClick = onClick,
        modifier = modifier
            .defaultMinSize(minWidth = 64.dp, minHeight = 44.dp)
            .graphicsLayer {
                val pressedScale = (1f - 0.06f * press).coerceIn(0.90f, 1f)
                scaleX = pressedScale
                scaleY = pressedScale
                val offset = 2.dp.toPx()
                translationY = if (offset.isFinite()) {
                    (offset * press).coerceIn(-offset, offset)
                } else {
                    0f
                }
            }
            .drawBehind {
                drawDesktopButtonShadows(
                    light = lightShadow,
                    dark = darkShadow,
                    press = press,
                    weight = shadowWeight,
                    tight = tightShadow,
                )
            }
            .drawWithCache {
                val outline = desktopButtonFaceOutline(shape, layoutDirection, size)
                val facePath = outline?.path
                val brush = containerBrush
                onDrawWithContent {
                    if (brush != null && facePath != null) {
                        clipPath(facePath) {
                            drawRect(brush = brush)
                        }
                    }
                    drawContent()
                    val rawSheen = resolvedSheenPhase?.value ?: -1f
                    drawDesktopButtonFaceFx(
                        outline = outline,
                        container = container,
                        press = press,
                        sheenPhase = if (rawSheen.isFinite()) rawSheen else -1f,
                        sheenAlpha = sheenAlpha,
                        sheenHighlight = sheenHighlight,
                        glassHairline = glassHairline,
                    )
                }
            },
        enabled = enabled,
        shape = shape,
        colors = colors,
        elevation = null,
        border = BorderStroke(borderWidth, borderColor),
        contentPadding = contentPadding,
        interactionSource = source,
        content = content,
    )
}

private fun DrawScope.drawDesktopButtonShadows(
    light: Color,
    dark: Color,
    press: Float,
    weight: Float,
    tight: Boolean,
) {
    val width = size.width
    val height = size.height
    if (!width.isFinite() || !height.isFinite() || width <= 0f || height <= 0f) return
    val safePress = if (press.isFinite()) press.coerceIn(0f, 1f) else 0f
    val safeWeight = if (weight.isFinite()) weight.coerceIn(0f, 1f) else 0f
    if (safeWeight <= 0f) return
    val baseLift = 6.dp.toPx()
    if (!baseLift.isFinite() || baseLift <= 0f) return
    val maxLift = (minOf(width, height) * 0.30f).coerceAtLeast(0f)
    if (maxLift <= 0f) return
    // Pressing collapses the extrusion so the face appears to sink into the surface.
    val lift = (baseLift * (1f - 0.76f * safePress)).let {
        if (it.isFinite()) it.coerceIn(0f, maxLift) else 0f
    }
    val darkAlphaBase = if (dark.isSpecified) dark.alpha else 0f
    val lightAlphaBase = if (light.isSpecified) light.alpha else 0f
    val maxLayerSize = 8192f

    if (tight) {
        // Tight bottom-right glass shadow: only dark layers, no white halo.
        if (darkAlphaBase <= 0.002f) return
        val tightLift = (2.2.dp.toPx() * (1f - 0.62f * safePress)).let {
            if (it.isFinite()) it.coerceIn(0f, maxLift) else 0f
        }
        if (tightLift <= 0f) return
        repeat(2) { layer ->
            val spread = (tightLift * (0.34f + layer * 0.82f)).let {
                if (it.isFinite()) it.coerceIn(0f, maxLift) else 0f
            }
            val falloff = if (layer == 0) 0.58f else 0.30f
            val darkAlpha = (darkAlphaBase * safeWeight * falloff * (1f - 0.40f * safePress)).let {
                if (it.isFinite()) it.coerceIn(0f, 1f) else 0f
            }
            if (darkAlpha <= 0.002f) return@repeat
            val shadowWidth = (width + spread * 2f).let {
                if (it.isFinite()) it.coerceIn(1f, maxLayerSize) else width
            }
            val shadowHeight = (height + spread * 2f).let {
                if (it.isFinite()) it.coerceIn(1f, maxLayerSize) else height
            }
            val dx = ((shadowWidth - width) / 2f).let {
                if (it.isFinite()) it.coerceAtLeast(0f) else 0f
            }
            val dy = ((shadowHeight - height) / 2f).let {
                if (it.isFinite()) it.coerceAtLeast(0f) else 0f
            }
            val corner = (minOf(shadowWidth, shadowHeight) / 2f).coerceAtLeast(0f)
            drawRoundRect(
                color = dark.copy(alpha = darkAlpha),
                topLeft = Offset(tightLift - dx, tightLift - dy),
                size = Size(shadowWidth, shadowHeight),
                cornerRadius = CornerRadius(corner, corner),
            )
        }
        return
    }
    repeat(4) { layer ->
        val spread = (lift * (0.34f + layer * 0.55f)).let {
            if (it.isFinite()) it.coerceIn(0f, maxLift) else 0f
        }
        val falloff = 0.44f / (layer + 1.35f)
        val darkAlpha = (darkAlphaBase * safeWeight * falloff * (1f - 0.54f * safePress)).let {
            if (it.isFinite()) it.coerceIn(0f, 1f) else 0f
        }
        val lightAlpha = (lightAlphaBase * safeWeight * falloff * (1f - 0.44f * safePress)).let {
            if (it.isFinite()) it.coerceIn(0f, 1f) else 0f
        }
        val shadowWidth = (width + spread * 2f).let {
            if (it.isFinite()) it.coerceIn(1f, maxLayerSize) else width
        }
        val shadowHeight = (height + spread * 2f).let {
            if (it.isFinite()) it.coerceIn(1f, maxLayerSize) else height
        }
        val dx = ((shadowWidth - width) / 2f).let { if (it.isFinite()) it.coerceAtLeast(0f) else 0f }
        val dy = ((shadowHeight - height) / 2f).let { if (it.isFinite()) it.coerceAtLeast(0f) else 0f }
        val corner = (minOf(shadowWidth, shadowHeight) / 2f).coerceAtLeast(0f)
        if (darkAlpha > 0.002f) {
            drawRoundRect(
                color = dark.copy(alpha = darkAlpha),
                topLeft = Offset(lift - dx, lift - dy),
                size = Size(shadowWidth, shadowHeight),
                cornerRadius = CornerRadius(corner, corner),
            )
        }
        if (lightAlpha > 0.002f) {
            drawRoundRect(
                color = light.copy(alpha = lightAlpha),
                topLeft = Offset(-lift - dx, -lift - dy),
                size = Size(shadowWidth, shadowHeight),
                cornerRadius = CornerRadius(corner, corner),
            )
        }
    }
}

private data class DesktopButtonFaceOutline(
    val path: Path,
    val cornerRadius: Float?,
)

private fun Density.desktopButtonFaceOutline(
    shape: Shape,
    layoutDirection: LayoutDirection,
    size: Size,
): DesktopButtonFaceOutline? = try {
    when (val outline = shape.createOutline(size, layoutDirection, this)) {
        is Outline.Rounded -> {
            val round = outline.roundRect
            val radius = maxOf(
                round.topLeftCornerRadius.x,
                round.topRightCornerRadius.x,
                round.bottomLeftCornerRadius.x,
                round.bottomRightCornerRadius.x,
            ).takeIf { it.isFinite() }?.coerceAtLeast(0f) ?: 0f
            DesktopButtonFaceOutline(
                path = Path().apply { addRoundRect(round) },
                cornerRadius = radius,
            )
        }
        is Outline.Rectangle -> DesktopButtonFaceOutline(
            path = Path().apply { addRect(outline.rect) },
            cornerRadius = 0f,
        )
        is Outline.Generic -> DesktopButtonFaceOutline(path = outline.path, cornerRadius = null)
        else -> null
    }
} catch (_: Throwable) {
    null
}

private fun DrawScope.drawDesktopButtonFaceFx(
    outline: DesktopButtonFaceOutline?,
    container: Color,
    press: Float,
    sheenPhase: Float,
    sheenAlpha: Float = 0.27f,
    sheenHighlight: Color = Color.White,
    glassHairline: Color? = null,
) {
    val width = size.width
    val height = size.height
    if (!width.isFinite() || !height.isFinite() || width <= 0f || height <= 0f) return
    val safePress = if (press.isFinite()) press.coerceIn(0f, 1f) else 0f
    if (outline == null) return
    val faceLum = if (container.isSpecified) {
        container.luminance().takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
    } else {
        0f
    }
    val lightTopAlpha = if (faceLum > 0.72f) 0.92f else 0.46f
    val darkBottomAlpha = if (faceLum > 0.72f) 0.16f else 0.28f
    val maxInset = width * 0.28f

    clipPath(outline.path) {
        if (sheenPhase.isFinite() && sheenPhase >= 0f) {
            val phase = sheenPhase.coerceIn(0f, 1f)
            val minBand = 14.dp.toPx()
            val maxBand = 44.dp.toPx()
            val bandWidth = (width * 0.22f).let {
                if (it.isFinite()) it.coerceIn(minBand, maxBand) else minBand
            }
            val skew = (height * 0.36f).takeIf { it.isFinite() } ?: 0f
            val travel = (width + bandWidth * 2f + skew * 2f).coerceAtLeast(1f)
            val center = (-bandWidth - skew + phase * travel).coerceIn(
                -bandWidth * 2f - skew,
                width + bandWidth + skew,
            )
            val safeSheenAmount = if (sheenAlpha.isFinite()) sheenAlpha.coerceIn(0f, 0.6f) else 0.27f
            val sheenBandAlpha = (safeSheenAmount * (1f - 0.30f * safePress)).coerceIn(0f, 1f)
            val band = Path().apply {
                moveTo(center - skew, 0f)
                lineTo(center + bandWidth - skew, 0f)
                lineTo(center + bandWidth + skew, height)
                lineTo(center + skew, height)
                close()
            }
            drawPath(
                path = band,
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.Transparent,
                        sheenHighlight.copy(alpha = sheenBandAlpha),
                        Color.Transparent,
                    ),
                    start = Offset(center - bandWidth - skew, 0f),
                    end = Offset(center + bandWidth + skew, height),
                ),
            )
        }

        if (safePress > 0.002f) {
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.Black.copy(alpha = 0.26f * safePress),
                        Color.Black.copy(alpha = 0.07f * safePress),
                        Color.Transparent,
                    ),
                    start = Offset.Zero,
                    end = Offset(width * 0.72f, height * 0.94f),
                ),
                topLeft = Offset.Zero,
                size = Size(width, height),
            )
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color.White.copy(alpha = 0.10f * safePress),
                        Color.White.copy(alpha = 0.36f * safePress),
                    ),
                    start = Offset(width * 0.30f, height * 0.08f),
                    end = Offset(width, height),
                ),
                topLeft = Offset.Zero,
                size = Size(width, height),
            )
        }

        if (glassHairline != null && glassHairline.isSpecified && glassHairline.alpha > 0.002f) {
            // Crisp 1dp inner top highlight for glass surfaces; no soft double rim.
            val lineHeight = 1.dp.toPx().coerceAtMost(height * 0.14f).coerceAtLeast(0.5f)
            val lineTop = 1.dp.toPx().coerceAtMost((height - lineHeight).coerceAtLeast(0f))
            drawRect(
                color = glassHairline.copy(alpha = glassHairline.alpha * (1f - 0.18f * safePress)),
                topLeft = Offset(0f, lineTop),
                size = Size(width, lineHeight),
            )
        } else {
            val insetX = (width * 0.10f).takeIf { it.isFinite() }?.coerceIn(0f, maxInset) ?: 0f
            val lineHeight = 1.dp.toPx().coerceAtMost(height * 0.14f).coerceAtLeast(0.5f)
            val lineTop = 1.dp.toPx().coerceAtMost((height - lineHeight).coerceAtLeast(0f))
            val lineWidth = (width - insetX * 2f).coerceAtLeast(0f)
            if (lineWidth > 1f) {
                val topAlpha = (lightTopAlpha * (1f - 0.20f * safePress)).coerceIn(0f, 1f)
                drawRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.White.copy(alpha = topAlpha),
                            Color.Transparent,
                        ),
                        startX = insetX,
                        endX = insetX + lineWidth,
                    ),
                    topLeft = Offset(insetX, lineTop),
                    size = Size(lineWidth, lineHeight),
                )
                val bottomTop = (height - lineHeight - 1.dp.toPx()).coerceAtLeast(lineTop)
                val bottomAlpha = (darkBottomAlpha * (1f - 0.15f * safePress)).coerceIn(0f, 1f)
                drawRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.Black.copy(alpha = bottomAlpha),
                            Color.Transparent,
                        ),
                        startX = insetX,
                        endX = insetX + lineWidth,
                    ),
                    topLeft = Offset(insetX, bottomTop),
                    size = Size(lineWidth, lineHeight),
                )
            }

        }

        val cornerRadius = outline.cornerRadius
        if (safePress > 0.01f && cornerRadius != null) {
            val inset = 1.5.dp.toPx().coerceAtMost(minOf(width, height) * 0.18f)
            val rimWidth = (2.4.dp.toPx() * safePress).coerceIn(0f, 4.dp.toPx())
            val rimW = (width - inset * 2f).coerceAtLeast(0f)
            val rimH = (height - inset * 2f).coerceAtLeast(0f)
            if (rimW > 0f && rimH > 0f && rimWidth > 0f) {
                val radius = (cornerRadius - inset).coerceIn(
                    0f,
                    minOf(rimW, rimH) / 2f,
                )
                drawRoundRect(
                    color = Color.Black.copy(alpha = 0.24f * safePress),
                    topLeft = Offset(inset, inset),
                    size = Size(rimW, rimH),
                    cornerRadius = CornerRadius(radius, radius),
                    style = Stroke(width = rimWidth),
                )
            }
        }
    }
}
