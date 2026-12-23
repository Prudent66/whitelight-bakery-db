package com.whitelight.bakery.desktop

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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
                        Color.White.copy(alpha = 0.12f),
                        Color.White.copy(alpha = 0.09f),
                    ),
                ),
            )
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
