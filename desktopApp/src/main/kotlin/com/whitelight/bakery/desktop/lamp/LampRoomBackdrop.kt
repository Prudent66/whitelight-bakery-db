package com.whitelight.bakery.desktop.lamp

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import kotlin.math.PI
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

private data class ShootingStar(
    val x: Float,
    val y: Float,
    val dx: Float,
    val dy: Float,
    val seed: Float,
    val speed: Float,
    val length: Float,
    val thicknessDp: Float,
)

// Fixed seeds keep the same constellation across recompositions; the canvas
// only drifts/twinkles it, so blackout always feels like the same night sky.
private val NightStars: List<NightStar> = run {
    val random = Random(23)
    List(64) { index ->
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

private val ShootingStars: List<ShootingStar> = listOf(
    ShootingStar(0.06f, 0.16f, 0.26f, 0.14f, 0.04f, 0.55f, 0.30f, 1.7f),
    ShootingStar(0.52f, 0.07f, 0.20f, 0.19f, 0.39f, 0.78f, 0.26f, 1.4f),
    ShootingStar(0.72f, 0.30f, -0.18f, 0.20f, 0.66f, 0.46f, 0.24f, 1.3f),
    ShootingStar(0.18f, 0.44f, 0.22f, -0.12f, 0.84f, 0.64f, 0.22f, 1.2f),
)

/**
 * The dark room behind the login dashboard: `#05070a` base with a radial wash
 * tinted by the active lamp accent `--c`, twinkling stars, periodic shooting
 * stars, the breathing lamp glow, and warm dust motes once lit. [reveal] runs
 * 0 (blackout) -> 1 (lamp fully up) while the stars dim softly as light fills
 * the room. Reduced-motion keeps the sky static and skips shooting stars.
 */
@Composable
fun LampRoomBackdrop(
    accent: Color,
    lit: Boolean,
    reveal: Float = if (lit) 1f else 0f,
    modifier: Modifier = Modifier,
) {
    val phase = rememberLampFloatPhase()
    val reducedMotion = rememberReducedMotion()
    Canvas(modifier) {
        val width = size.width
        val height = size.height
        if (!width.isFinite() || !height.isFinite() || width <= 0f || height <= 0f) return@Canvas
        drawRect(LampRoom.Background)

        val motion = phase.value.takeIf { it.isFinite() } ?: 0f
        val breath = ((sin(motion) + 1f) * 0.5f).coerceIn(0f, 1f)
        val revealAmount = if (reveal.isFinite()) reveal.coerceIn(0f, 1f) else 0f

        // Full-viewport radial lamp tint over the #05070a room.
        val tintStrength = (if (lit) revealAmount else 0.34f).coerceIn(0f, 1f)
        if (tintStrength > 0.001f) {
            val radius = maxOf(width, height) * (0.82f + breath * 0.05f)
            drawRect(
                Brush.radialGradient(
                    colors = listOf(
                        accent.copy(alpha = (0.22f + breath * 0.07f) * tintStrength),
                        accent.copy(alpha = (0.10f + breath * 0.035f) * tintStrength),
                        accent.copy(alpha = 0.025f * tintStrength),
                        Color.Transparent,
                    ),
                    center = Offset(width * 0.50f, height * (0.50f + sin(motion) * 0.012f)),
                    radius = radius,
                ),
            )
        }

        // Directional lamp breath on the left side of the room once lit.
        if (lit && revealAmount > 0.001f) {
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

        // Stars twinkle in blackout and remain softly visible once lit.
        val starVisibility = (1f - revealAmount * 0.68f).coerceIn(0.28f, 1f)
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

        // Periodic shooting stars streak across the night sky; skipped when
        // reduced motion is requested.
        if (!reducedMotion && motion.isFinite()) {
            val orbit = motion / (2f * PI.toFloat())
            ShootingStars.forEach { star ->
                val raw = orbit * star.speed + star.seed
                val cycle = ((raw % 1f) + 1f) % 1f
                if (cycle < 0.20f) {
                    val progress = (cycle / 0.20f).coerceIn(0f, 1f)
                    val fade = (sin(progress * PI.toFloat()).coerceIn(0f, 1f) * 0.86f)
                    if (fade > 0.01f) {
                        val startX = star.x * width
                        val startY = star.y * height
                        val travelX = star.dx * width
                        val travelY = star.dy * height
                        val headX = (startX + travelX * progress).coerceIn(-width * 0.15f, width * 1.15f)
                        val headY = (startY + travelY * progress).coerceIn(-height * 0.15f, height * 1.15f)
                        val tailProgress = (progress - star.length * 0.35f).coerceIn(0f, 1f)
                        val tailX = (startX + travelX * tailProgress).coerceIn(-width * 0.15f, width * 1.15f)
                        val tailY = (startY + travelY * tailProgress).coerceIn(-height * 0.15f, height * 1.15f)
                        val head = Offset(headX, headY)
                        val tail = Offset(tailX, tailY)
                        val thickness = (star.thicknessDp * unit).coerceIn(0.8f, 6f)
                        drawLine(
                            brush = Brush.linearGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color.White.copy(alpha = fade * 0.48f),
                                    accent.copy(alpha = fade * 0.90f),
                                ),
                                start = tail,
                                end = head,
                            ),
                            start = tail,
                            end = head,
                            strokeWidth = thickness,
                            cap = StrokeCap.Round,
                        )
                        drawCircle(
                            Color.White.copy(alpha = (fade * 0.92f).coerceIn(0f, 1f)),
                            radius = thickness * 0.85f,
                            center = head,
                        )
                    }
                }
            }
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
