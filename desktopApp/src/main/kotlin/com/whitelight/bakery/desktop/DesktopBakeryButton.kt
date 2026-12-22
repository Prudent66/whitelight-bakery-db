package com.whitelight.bakery.desktop

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.unit.dp

/**
 * Desktop twin of the Android `BakeryButton`: the same lamp-themeable
 * neumorphic action button used across the sign-in screen and every dashboard
 * action row. Dual soft light/dark shadows, a spring press scale + shadow sink,
 * crisp focus ring and a flat disabled state, while keeping the Material 3
 * `Button` parameter vocabulary so call sites stay unchanged.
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
    content: @Composable RowScope.() -> Unit,
) {
    val fallbackSource = remember { MutableInteractionSource() }
    val source = interactionSource ?: fallbackSource
    val pressed by source.collectIsPressedAsState()
    val focused by source.collectIsFocusedAsState()
    val rawPress by animateFloatAsState(
        targetValue = if (pressed && enabled) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessMediumLow),
        label = "desktop-bakery-button-press",
    )
    val press = if (rawPress.isFinite()) rawPress.coerceIn(0f, 1f) else 0f
    val container = if (enabled) colors.containerColor else colors.disabledContainerColor
    val shadowWeight = if (enabled) 1f else 0f
    val borderWidth = if (focused && enabled) 2.dp else 1.dp
    val borderColor = when {
        !enabled -> container.copy(alpha = 0.9f)
        focused -> focusRingColor
        else -> desktopHighContrastContent(container).copy(alpha = 0.16f)
    }

    Button(
        onClick = onClick,
        modifier = modifier
            .defaultMinSize(minWidth = 64.dp, minHeight = 44.dp)
            .graphicsLayer {
                val pressedScale = (1f - 0.045f * press).coerceIn(0.9f, 1f)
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
                )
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
) {
    val width = size.width
    val height = size.height
    if (!width.isFinite() || !height.isFinite() || width <= 0f || height <= 0f) return
    val safePress = if (press.isFinite()) press.coerceIn(0f, 1f) else 0f
    val safeWeight = if (weight.isFinite()) weight.coerceIn(0f, 1f) else 0f
    if (safeWeight <= 0f) return
    val baseLift = 5.dp.toPx()
    if (!baseLift.isFinite() || baseLift <= 0f) return
    val maxLift = (minOf(width, height) * 0.28f).coerceAtLeast(0f)
    if (maxLift <= 0f) return
    // Pressing collapses the extrusion so the face appears to sink into the surface.
    val lift = (baseLift * (1f - 0.72f * safePress)).let {
        if (it.isFinite()) it.coerceIn(0f, maxLift) else 0f
    }
    val darkAlphaBase = if (dark.isSpecified) dark.alpha else 0f
    val lightAlphaBase = if (light.isSpecified) light.alpha else 0f
    val maxLayerSize = 8192f
    repeat(4) { layer ->
        val spread = (lift * (0.34f + layer * 0.55f)).let {
            if (it.isFinite()) it.coerceIn(0f, maxLift) else 0f
        }
        val falloff = 0.44f / (layer + 1.35f)
        val darkAlpha = (darkAlphaBase * safeWeight * falloff * (1f - 0.50f * safePress)).let {
            if (it.isFinite()) it.coerceIn(0f, 1f) else 0f
        }
        val lightAlpha = (lightAlphaBase * safeWeight * falloff * (1f - 0.40f * safePress)).let {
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
