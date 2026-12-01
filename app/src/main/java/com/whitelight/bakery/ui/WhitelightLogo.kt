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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.whitelight.bakery.theme.BrandPrimary
import com.whitelight.bakery.theme.BreadCrust
import com.whitelight.bakery.theme.BreadWarm
import com.whitelight.bakery.theme.Golden
import com.whitelight.bakery.theme.GoldenDark
import com.whitelight.bakery.theme.SkyBlue
import com.whitelight.bakery.theme.Sunlight
import kotlin.math.cos
import kotlin.math.sin

/**
 * Whitelight Bakery emblem: a warm rectangular loaf with a golden crust sits below
 * a centred golden wheat stalk, on a soft sky-blue field with sunlight from above.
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

            // Softer daytime sky backdrop.
            drawRoundRect(
                color = SkyBlue,
                cornerRadius = CornerRadius(s * 0.22f, s * 0.22f),
            )

            // Sun glow and rays radiating from the top centre.
            val sun = Offset(s * 0.5f, s * 0.26f)
            drawCircle(color = Sunlight.copy(alpha = 0.24f), radius = s * 0.36f, center = sun)
            drawCircle(color = Sunlight.copy(alpha = 0.20f), radius = s * 0.22f, center = sun)
            for (i in 0 until 12) {
                val angle = (i * 30f) * (Math.PI.toFloat() / 180f)
                val dx = cos(angle)
                val dy = sin(angle)
                drawLine(
                    color = Sunlight.copy(alpha = 0.55f),
                    start = Offset(sun.x + dx * s * 0.11f, sun.y + dy * s * 0.11f),
                    end = Offset(sun.x + dx * s * 0.42f, sun.y + dy * s * 0.42f),
                    strokeWidth = s * 0.016f,
                    cap = StrokeCap.Round,
                )
            }

            // Centred wheat stalk aligned with the loaf below.
            drawRect(
                color = Golden,
                topLeft = Offset(s * 0.485f, s * 0.32f),
                size = Size(s * 0.03f, s * 0.26f),
            )
            val grainWidth = s * 0.105f
            val grainHeight = s * 0.055f
            listOf(0.34f, 0.43f, 0.52f).forEachIndexed { index, cy ->
                val grainColor = if (index == 1) GoldenDark else Golden
                listOf(0.42f, 0.58f).forEach { cx ->
                    drawOval(
                        color = grainColor,
                        topLeft = Offset(s * cx - grainWidth / 2f, s * cy - grainHeight / 2f),
                        size = Size(grainWidth, grainHeight),
                    )
                }
            }

            // Rectangular baked loaf with a golden crust.
            val loafTopLeft = Offset(s * 0.20f, s * 0.62f)
            val loafSize = Size(s * 0.60f, s * 0.24f)
            drawRoundRect(
                color = BreadCrust,
                topLeft = loafTopLeft,
                size = loafSize,
                cornerRadius = CornerRadius(s * 0.10f, s * 0.10f),
            )
            drawRoundRect(
                color = BreadWarm,
                topLeft = Offset(loafTopLeft.x + s * 0.035f, loafTopLeft.y + s * 0.035f),
                size = Size(loafSize.width - s * 0.07f, loafSize.height - s * 0.07f),
                cornerRadius = CornerRadius(s * 0.07f, s * 0.07f),
            )
            drawRoundRect(
                color = Golden,
                topLeft = loafTopLeft,
                size = loafSize,
                cornerRadius = CornerRadius(s * 0.10f, s * 0.10f),
                style = Stroke(width = s * 0.022f),
            )

            val scores = listOf(
                Offset(s * 0.35f, s * 0.78f) to Offset(s * 0.42f, s * 0.67f),
                Offset(s * 0.50f, s * 0.79f) to Offset(s * 0.50f, s * 0.67f),
                Offset(s * 0.65f, s * 0.78f) to Offset(s * 0.58f, s * 0.67f),
            )
            scores.forEach { (start, end) ->
                drawLine(
                    color = GoldenDark,
                    start = start,
                    end = end,
                    strokeWidth = s * 0.016f,
                    cap = StrokeCap.Round,
                )
            }
        }
        if (showMonogram) {
            Text(
                text = "WB",
                color = BrandPrimary,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = (size.value * 0.18f).sp,
                    fontWeight = FontWeight.Bold,
                ),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = size * 0.11f),
            )
        }
    }
}
