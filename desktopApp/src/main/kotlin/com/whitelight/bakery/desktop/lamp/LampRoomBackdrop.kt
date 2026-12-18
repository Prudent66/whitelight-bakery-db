package com.whitelight.bakery.desktop.lamp

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import kotlin.random.Random

/**
 * The near-black room behind the login card: a warm/base floor colour plus the
 * lamp's radial wash on the left and a scatter of fixed dust motes. The wash is
 * painted only while the lamp is on, so pulling the cord to "off" darkens the
 * whole room.
 */
@Composable
fun LampRoomBackdrop(
    accent: Color,
    lit: Boolean,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier) {
        val width = size.width
        val height = size.height
        if (width <= 0f || height <= 0f) return@Canvas
        drawRect(LampRoom.Background)
        if (lit) {
            drawRect(
                Brush.radialGradient(
                    colors = listOf(accent.copy(alpha = 0.22f), Color.Transparent),
                    center = Offset(width * 0.26f, height * 0.58f),
                    radius = maxOf(width, height) * 0.62f,
                ),
            )
        }
        // Fixed pseudo-random dust so the room keeps the same grain on every frame.
        val random = Random(7)
        repeat(28) {
            val x = random.nextFloat() * width
            val y = random.nextFloat() * height
            val alpha = 0.10f + random.nextFloat() * 0.20f
            drawCircle(Color.White.copy(alpha = alpha), radius = 1.1f, center = Offset(x, y))
        }
    }
}
