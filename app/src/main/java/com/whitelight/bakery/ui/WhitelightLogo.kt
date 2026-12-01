package com.whitelight.bakery.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.whitelight.bakery.theme.BrandPrimary
import com.whitelight.bakery.theme.Golden
import com.whitelight.bakery.theme.GoldenDark
import com.whitelight.bakery.theme.White

/**
 * Symmetrical Whitelight Bakery emblem: a blue field, a golden ring, a centred
 * wheat stalk above a white artisan loaf. Blue scoring slashes are drawn when the
 * monogram is hidden (launcher/top-bar variant); the sign-in badge shows "WB".
 */
@Composable
fun WhitelightLogo(
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    showMonogram: Boolean = true,
) {
    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val s = size.toPx()

            // Blue identity field and golden ring.
            drawRoundRect(
                color = BrandPrimary,
                cornerRadius = CornerRadius(s * 0.22f, s * 0.22f),
            )
            drawCircle(
                color = Golden,
                radius = s * 0.31f,
                style = Stroke(width = s * 0.018f),
            )

            // Wheat: a centred stalk with three mirrored pairs of grains.
            drawRect(
                color = Golden,
                topLeft = Offset(s * 0.485f, s * 0.24f),
                size = Size(s * 0.03f, s * 0.31f),
            )
            val grainWidth = s * 0.11f
            val grainHeight = s * 0.06f
            listOf(0.28f, 0.38f, 0.48f).forEachIndexed { index, cy ->
                val grainColor = if (index == 1) GoldenDark else Golden
                listOf(0.415f, 0.585f).forEach { cx ->
                    drawOval(
                        color = grainColor,
                        topLeft = Offset(s * cx - grainWidth / 2f, s * cy - grainHeight / 2f),
                        size = Size(grainWidth, grainHeight),
                    )
                }
            }

            // Artisan loaf, centred on the same vertical axis.
            val loaf = Path().apply {
                moveTo(s * 0.26f, s * 0.78f)
                cubicTo(s * 0.26f, s * 0.62f, s * 0.36f, s * 0.50f, s * 0.50f, s * 0.50f)
                cubicTo(s * 0.64f, s * 0.50f, s * 0.74f, s * 0.62f, s * 0.74f, s * 0.78f)
                close()
            }
            drawPath(path = loaf, color = White)
            drawLine(
                color = Golden,
                start = Offset(s * 0.32f, s * 0.80f),
                end = Offset(s * 0.68f, s * 0.80f),
                strokeWidth = s * 0.018f,
            )

            // Scoring slashes replace the monogram on the compact launcher variant.
            if (!showMonogram) {
                val scores = listOf(
                    Offset(s * 0.38f, s * 0.71f) to Offset(s * 0.44f, s * 0.61f),
                    Offset(s * 0.50f, s * 0.72f) to Offset(s * 0.50f, s * 0.61f),
                    Offset(s * 0.62f, s * 0.71f) to Offset(s * 0.56f, s * 0.61f),
                )
                scores.forEach { (start, end) ->
                    drawLine(
                        color = GoldenDark,
                        start = start,
                        end = end,
                        strokeWidth = s * 0.018f,
                    )
                }
            }
        }
        if (showMonogram) {
            Text(
                text = "WB",
                color = BrandPrimary,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = (size.value * 0.20f).sp,
                    fontWeight = FontWeight.Bold,
                ),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = size * 0.13f),
            )
        }
    }
}
