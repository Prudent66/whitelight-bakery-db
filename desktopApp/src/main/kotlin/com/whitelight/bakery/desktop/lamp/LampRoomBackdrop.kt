package com.whitelight.bakery.desktop.lamp

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * The near-black room behind the login card: a warm/base floor colour plus the
 * lamp's breathing radial wash on the left and slowly drifting dust motes. The
 * wash is painted only while the lamp is on, so the launch state is true
 * blackout until the cord is pulled.
 */
@Composable
fun LampRoomBackdrop(
    accent: Color,
    lit: Boolean,
    modifier: Modifier = Modifier,
) {
    val phase = rememberLampFloatPhase()
    Canvas(modifier) {
        val width = size.width
        val height = size.height
        if (width <= 0f || height <= 0f) return@Canvas
        drawRect(LampRoom.Background)

        val motion = phase.value
        if (lit) {
            val breath = ((sin(motion) + 1f) * 0.5f).coerceIn(0f, 1f)
            val centerY = height * (0.58f + sin(motion) * 0.012f)
            drawRect(
                Brush.radialGradient(
                    colors = listOf(
                        accent.copy(alpha = 0.16f + breath * 0.10f),
                        accent.copy(alpha = 0.05f + breath * 0.035f),
                        Color.Transparent,
                    ),
                    center = Offset(width * 0.26f, centerY),
                    radius = maxOf(width, height) * (0.58f + breath * 0.05f),
                ),
            )
        }

        // Fixed seeds keep the same dust per screen while sin/cos drift it slowly.
        val random = Random(7)
        repeat(34) { index ->
            val baseX = 0.06f + random.nextFloat() * 0.88f
            val baseY = 0.06f + random.nextFloat() * 0.88f
            val drift = 0.012f + random.nextFloat() * 0.030f
            val seed = random.nextFloat() * 6.28318f
            val speed = if (index % 3 == 0) 2f else 1f
            val angle = motion * speed + seed
            val x = (baseX + sin(angle) * drift).coerceIn(0.01f, 0.99f)
            val y = (baseY + cos(angle) * drift * 0.7f).coerceIn(0.01f, 0.99f)
            val alpha = if (lit) {
                0.10f + random.nextFloat() * 0.18f
            } else {
                0.035f + random.nextFloat() * 0.055f
            }
            drawCircle(
                Color.White.copy(alpha = alpha),
                radius = 0.7f + random.nextFloat() * 1.2f,
                center = Offset(x * width, y * height),
            )
        }
    }
}
