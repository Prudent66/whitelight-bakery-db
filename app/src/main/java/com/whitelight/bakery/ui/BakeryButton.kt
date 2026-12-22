package com.whitelight.bakery.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.whitelight.bakery.theme.highContrastContent

/**
 * Shared lamp-themeable neumorphic action button used across the sign-in screen
 * and every in-app form / action row.
 *
 * It keeps the Material 3 [androidx.compose.material3.Button] parameter
 * vocabulary so screens can swap to it without touching their call sites, and
 * adds the responsive Whitelight press feel:
 *  - dual soft shadows: a light highlight cast to the top-left and a dark
 *    shadow cast to the bottom-right, layered to fake a soft blur;
 *  - a spring press response that scales the pill down ~3.5% and lets the
 *    shadows sink toward the surface (elevation shift);
 *  - a crisp 2dp focus ring for keyboard / accessibility focus;
 *  - a flat, shadow-free, muted disabled state that still reads as a button.
 */
@Composable
fun BakeryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonDefaults.shape,
    colors: ButtonColors = ButtonDefaults.buttonColors(),
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    interactionSource: MutableInteractionSource? = null,
    lightShadow: Color = Color.White.copy(alpha = 0.92f),
    darkShadow: Color = Color.Black.copy(alpha = 0.26f),
    focusRingColor: Color = MaterialTheme.colorScheme.primary,
    content: @Composable RowScope.() -> Unit,
) {
    val source = interactionSource ?: remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val focused by source.collectIsFocusedAsState()
    val press by animateFloatAsState(
        targetValue = if (pressed && enabled) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow),
        label = "bakery-button-press",
    )
    val container = if (enabled) colors.containerColor else colors.disabledContainerColor
    val contentColor = if (enabled) colors.contentColor else colors.disabledContentColor
    val shadowWeight = if (enabled) 1f else 0f
    val borderWidth = if (focused && enabled) 2.dp else 1.dp
    val borderColor = when {
        !enabled -> container.copy(alpha = 0.9f)
        focused -> focusRingColor
        else -> highContrastContent(container).copy(alpha = 0.10f)
    }

    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 64.dp, minHeight = 44.dp)
            .graphicsLayer {
                val pressedScale = 1f - 0.035f * press
                scaleX = pressedScale
                scaleY = pressedScale
                translationY = 1.2.dp.toPx() * press
            }
            .drawBehind {
                drawBakeryButtonShadows(
                    shape = shape,
                    light = lightShadow.copy(alpha = lightShadow.alpha * shadowWeight),
                    dark = darkShadow.copy(alpha = darkShadow.alpha * shadowWeight),
                    press = press,
                )
            }
            .clip(shape)
            .background(container, shape)
            .border(borderWidth, borderColor, shape)
            .clickable(
                interactionSource = source,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(contentPadding),
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides contentColor) {
            Row(
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
                content = content,
            )
        }
    }
}

/**
 * Paints the neumorphic dual shadow behind the button. Each side is built from
 * several faint, progressively inflated rounded outlines, which reads as a soft
 * blur without needing a platform blur effect. [press] (0 raised -> 1 pressed)
 * shortens the offset so the shadows move toward the face of the button.
 */
private fun DrawScope.drawBakeryButtonShadows(
    shape: Shape,
    light: Color,
    dark: Color,
    press: Float,
) {
    if (size.width <= 0f || size.height <= 0f) return
    val outline = shape.createOutline(size, layoutDirection, this)
    val path = Path().apply { addOutline(outline) }
    val lift = 4.dp.toPx() * (1f - 0.55f * press)
    repeat(5) { layer ->
        val spread = lift * (0.30f + layer * 0.55f)
        val scaleX = 1f + (spread * 2f) / size.width
        val scaleY = 1f + (spread * 2f) / size.height
        val falloff = 0.34f / (layer + 1.35f)
        val darkAlpha = (dark.alpha * falloff * (1f - 0.35f * press)).coerceIn(0f, 1f)
        val lightAlpha = (light.alpha * falloff * (1f - 0.25f * press)).coerceIn(0f, 1f)
        if (darkAlpha > 0.002f) {
            translate(lift, lift) {
                scale(scaleX, scaleY) {
                    drawPath(path, dark.copy(alpha = darkAlpha))
                }
            }
        }
        if (lightAlpha > 0.002f) {
            translate(-lift, -lift) {
                scale(scaleX, scaleY) {
                    drawPath(path, light.copy(alpha = lightAlpha))
                }
            }
        }
    }
}
