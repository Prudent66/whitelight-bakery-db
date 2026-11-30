package com.whitelight.bakery.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Desktop copy of the Whitelight Bakery emblem (navy, white loaf, wheat-gold stalk). */
@Composable
fun WhitelightLogo(
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    showMonogram: Boolean = true,
) {
    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val s = size.toPx()
            drawRoundRect(
                color = DesktopPrimary,
                cornerRadius = CornerRadius(s * 0.22f, s * 0.22f),
            )
            drawCircle(
                color = DesktopAccent,
                radius = s * 0.40f,
                style = Stroke(width = s * 0.025f),
            )
            val loaf = Path().apply {
                moveTo(s * 0.20f, s * 0.78f)
                cubicTo(s * 0.20f, s * 0.50f, s * 0.34f, s * 0.40f, s * 0.50f, s * 0.40f)
                cubicTo(s * 0.66f, s * 0.40f, s * 0.80f, s * 0.50f, s * 0.80f, s * 0.78f)
                close()
            }
            drawPath(path = loaf, color = DesktopWhite)
            drawLine(
                color = DesktopWheatGold,
                start = Offset(s * 0.50f, s * 0.74f),
                end = Offset(s * 0.50f, s * 0.20f),
                strokeWidth = s * 0.035f,
            )
            listOf(0.28f, 0.40f, 0.52f).forEach { cy ->
                drawCircle(DesktopWheatGold, radius = s * 0.055f, center = Offset(s * 0.39f, s * cy))
                drawCircle(DesktopWheatGold, radius = s * 0.055f, center = Offset(s * 0.61f, s * cy))
            }
        }
        if (showMonogram) {
            Text(
                text = "WB",
                color = DesktopPrimary,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = (size.value * 0.24f).sp,
                    fontWeight = FontWeight.Bold,
                ),
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}
