package com.whitelight.bakery.desktop.lamp

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private data class NightStar(
    val x: Float,
    val y: Float,
    val radiusDp: Float,
    val drift: Float,
    val seed: Float,
    val driftSpeed: Float,
    val twinkleSpeed: Float,
    val brightness: Float,
)

// Fixed seeds keep the same constellation across recompositions; the canvas
// only drifts/twinkles it, so blackout always feels like the same night sky.
private val NightStars: List<NightStar> = run {
    val random = Random(23)
    List(58) { index ->
        NightStar(
            x = 0.03f + random.nextFloat() * 0.94f,
            y = 0.03f + random.nextFloat() * 0.94f,
            radiusDp = 1.2f + random.nextFloat() * 2.4f,
            drift = 0.004f + random.nextFloat() * 0.014f,
            seed = random.nextFloat() * 6.28318f,
            driftSpeed = if (index % 4 == 0) 2f else 1f,
            twinkleSpeed = 2f + random.nextFloat() * 5f,
            brightness = 0.72f + random.nextFloat() * 0.36f,
        )
    }
}

/**
 * The near-black room behind the login card: a warm/base floor colour, the
 * lamp's breathing radial wash on the left, and a field of softly glowing
 * twinkling stars. [reveal] runs 0 (blackout) -> 1 (lamp fully up); the wash
 * and card rise with it while the stars dim smoothly as light fills the room.
 */
@Composable
fun LampRoomBackdrop(
    accent: Color,
    lit: Boolean,
    reveal: Float = if (lit) 1f else 0f,
    modifier: Modifier = Modifier,
) {
    val phase = rememberLampFloatPhase()
    Canvas(modifier) {
        val width = size.width
        val height = size.height
        if (!width.isFinite() || !height.isFinite() || width <= 0f || height <= 0f) return@Canvas
        drawRect(LampRoom.Background)

        val motion = phase.value.takeIf { it.isFinite() } ?: 0f
        val revealAmount = if (reveal.isFinite()) reveal.coerceIn(0f, 1f) else 0f

        if (lit && revealAmount > 0.001f) {
            val breath = ((sin(motion) + 1f) * 0.5f).coerceIn(0f, 1f)
            val centerY = height * (0.58f + sin(motion) * 0.012f)
            drawRect(
                Brush.radialGradient(
                    colors = listOf(
                        accent.copy(alpha = (0.16f + breath * 0.10f) * revealAmount),
                        accent.copy(alpha = (0.05f + breath * 0.035f) * revealAmount),
                        Color.Transparent,
                    ),
                    center = Offset(width * 0.26f, centerY),
                    radius = maxOf(width, height) * (0.58f + breath * 0.05f),
                ),
            )
        }

        // Stars shine in blackout and fade down to a faint dust-like shimmer
        // once the lamp wash comes up.
        val starVisibility = (1f - revealAmount * 0.94f).coerceIn(0f, 1f)
        val unit = 1.dp.toPx()
        NightStars.forEach { star ->
            val angle = motion * star.driftSpeed + star.seed
            val x = (star.x + sin(angle) * star.drift).coerceIn(0.01f, 0.99f)
            val y = (star.y + cos(angle) * star.drift * 0.7f).coerceIn(0.01f, 0.99f)
            val twinkle = ((sin(motion * star.twinkleSpeed + star.seed * 1.7f) + 1f) * 0.5f)
                .coerceIn(0f, 1f)
            val coreAlpha = ((0.38f + 0.62f * twinkle) * star.brightness * starVisibility)
                .coerceIn(0f, 0.96f)
            if (coreAlpha <= 0.004f) return@forEach

            val center = Offset(x * width, y * height)
            val radius = star.radiusDp * unit
            val haloRadius = radius * 4.4f
            val haloColor = Color(0xFFE8F2FF)
            // Layered translucent halos give each larger star a soft glow.
            drawCircle(
                haloColor.copy(alpha = coreAlpha * 0.12f),
                radius = haloRadius,
                center = center,
            )
            drawCircle(
                haloColor.copy(alpha = coreAlpha * 0.22f),
                radius = haloRadius * 0.62f,
                center = center,
            )
            drawCircle(
                Color(0xFFF5F9FF).copy(alpha = coreAlpha),
                radius = radius,
                center = center,
            )
            drawCircle(
                Color.White.copy(alpha = (coreAlpha * 0.9f).coerceIn(0f, 1f)),
                radius = radius * 0.45f,
                center = center,
            )
        }

        // A few warm-room dust motes drift while the lamp is lit.
        if (revealAmount > 0.02f) {
            val dustRandom = Random(7)
            repeat(20) { index ->
                val baseX = 0.06f + dustRandom.nextFloat() * 0.88f
                val baseY = 0.06f + dustRandom.nextFloat() * 0.88f
                val drift = 0.012f + dustRandom.nextFloat() * 0.030f
                val seed = dustRandom.nextFloat() * 6.28318f
                val speed = if (index % 3 == 0) 2f else 1f
                val alpha = (0.06f + dustRandom.nextFloat() * 0.10f) * revealAmount
                val angle = motion * speed + seed
                val x = (baseX + sin(angle) * drift).coerceIn(0.01f, 0.99f)
                val y = (baseY + cos(angle) * drift * 0.7f).coerceIn(0.01f, 0.99f)
                drawCircle(
                    Color.White.copy(alpha = alpha),
                    radius = (0.7f + dustRandom.nextFloat() * 1.1f) * unit,
                    center = Offset(x * width, y * height),
                )
            }
        }
    }
}
