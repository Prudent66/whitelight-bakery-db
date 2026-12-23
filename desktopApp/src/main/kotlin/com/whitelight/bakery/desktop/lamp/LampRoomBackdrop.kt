package com.whitelight.bakery.desktop.lamp

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

private data class NightStar(
    val x: Float,
    val y: Float,
    val sizeDp: Float,
    val driftSeed: Float,
    val twinkleSeed: Float,
    val brightness: Float,
)

// Fixed seeds keep the same constellation across recompositions; the canvas
// only drifts/twinkles it, so blackout always feels like the same night sky.
private val NightStars: List<NightStar> = run {
    val random = Random(23)
    List(28) { index ->
        NightStar(
            x = 0.04f + random.nextFloat() * 0.92f,
            y = 0.04f + random.nextFloat() * 0.92f,
            sizeDp = 10f + random.nextFloat() * 9f,
            driftSeed = random.nextFloat() * 6.28318f,
            twinkleSeed = random.nextFloat() * 6.28318f,
            brightness = if (index < 10) 0.95f else 0.62f + random.nextFloat() * 0.25f,
        )
    }
}

/**
 * The dark room behind the login dashboard, matching `bakery_login.html`:
 * `#05070a` base with a radial wash centred at 20% / 8% and tinted by the
 * active lamp accent `--c`, twinkling 4-point star particles, and one periodic
 * shooting-star streak. Reduced motion keeps the sky static and skips the
 * streak completely.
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
        val base = LampRoom.Background
        val motion = phase.value.takeIf { it.isFinite() } ?: 0f
        val revealAmount = if (reveal.isFinite()) reveal.coerceIn(0f, 1f) else 0f
        val unit = 1.dp.toPx().takeIf { it.isFinite() && it > 0f } ?: 1f
        val elapsed = if (reducedMotion) 0f else ((motion / (2f * PI.toFloat())) * 9f)
            .let { if (it.isFinite()) it else 0f }

        clipRect(0f, 0f, width, height) {
            drawRect(base)

            // radial-gradient(circle at 20% 8%, color-mix(--c 22%, #05070a), #05070a 55%)
            val center = Offset(width * 0.20f, height * 0.08f)
            val reach = maxOf(width, height).let { it * (0.98f + 0.04f * if (lit) revealAmount else 1f) }
                .let { if (it.isFinite()) it.coerceIn(1f, 8192f) else 1f }
            val tint = lerp(base, accent, 0.22f)
            val radialColors = List(21) { index ->
                val t = index / 20f
                if (t <= 0.55f) {
                    lerp(tint, base, (t / 0.55f).coerceIn(0f, 1f))
                } else {
                    base
                }
            }
            drawRect(
                brush = Brush.radialGradient(
                    colors = radialColors,
                    center = center,
                    radius = reach,
                ),
            )

            // .fly: white 4-point stars with a white + accent drop shadow. Lit
            // keeps them at 0.55 opacity; blackout lifts them to full opacity.
            val flyOpacity = if (lit) 0.55f + 0.45f * (1f - revealAmount) else 1f
            val time = elapsed
            NightStars.forEach { star ->
                val driftWave = if (reducedMotion) 0f else {
                    sin(time * (2f * PI.toFloat() / 12f) + star.driftSeed) * 0.5f + 0.5f
                }
                val twinkleWave = if (reducedMotion) 0f else {
                    sin(time * (2f * PI.toFloat() / 3.6f) + star.twinkleSeed)
                }
                val twinkle = (twinkleWave + 1f) * 0.5f
                val scale = if (reducedMotion) 1f else (0.45f + 0.70f * twinkle).coerceIn(0.35f, 1.25f)
                val innerAlpha = if (reducedMotion) 1f else (0.35f + 0.65f * twinkle).coerceIn(0f, 1f)
                val rotation = if (reducedMotion) 0f else (22.5f + 22.5f * twinkleWave).coerceIn(0f, 45f)

                val cx = (star.x * width + driftWave * 14f * unit).coerceIn(0f, width)
                val cy = (star.y * height - driftWave * 26f * unit).coerceIn(0f, height)
                val centerStar = Offset(cx, cy)
                val radiusPx = (star.sizeDp.dp.toPx() * 0.5f * scale)
                    .let { if (it.isFinite()) it.coerceIn(0.5f, 128f) else 1f }
                val alpha = (flyOpacity * innerAlpha * star.brightness).coerceIn(0f, 1f)
                if (alpha <= 0.004f) return@forEach

                val glowRadius = (radiusPx * 2.6f).let { if (it.isFinite()) it.coerceIn(1f, 256f) else 1f }
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = (alpha * 0.38f).coerceIn(0f, 1f)),
                            accent.copy(alpha = (alpha * 0.22f).coerceIn(0f, 1f)),
                            Color.Transparent,
                        ),
                        center = centerStar,
                        radius = glowRadius,
                    ),
                    radius = glowRadius,
                    center = centerStar,
                )

                val path = Path()
                val angleRad = rotation * PI.toFloat() / 180f
                val c = cos(angleRad)
                val s = sin(angleRad)
                val points = arrayOf(
                    0.00f to -0.50f,
                    0.11f to -0.11f,
                    0.50f to 0.00f,
                    0.11f to 0.11f,
                    0.00f to 0.50f,
                    -0.11f to 0.11f,
                    -0.50f to 0.00f,
                    -0.11f to -0.11f,
                )
                points.forEachIndexed { index, (px, py) ->
                    val scaledX = px * radiusPx * 2f
                    val scaledY = py * radiusPx * 2f
                    val rx = scaledX * c - scaledY * s + cx
                    val ry = scaledX * s + scaledY * c + cy
                    if (index == 0) path.moveTo(rx, ry) else path.lineTo(rx, ry)
                }
                path.close()
                drawPath(path, Color.White.copy(alpha = alpha))
            }

            // Periodic shooting star: a white tail streaking down-right on an
            // 18 degree diagonal, six second cycle with a one second delay.
            if (!reducedMotion && elapsed >= 0f) {
                val cycleRaw = (elapsed - 1f) / 6f
                val cycle = ((cycleRaw % 1f) + 1f) % 1f
                if (cycle < 0.16f) {
                    val progress = (cycle / 0.16f).coerceIn(0f, 1f)
                    val fade = (1f - progress).coerceIn(0f, 1f)
                    val start = Offset(-90f * unit, height * 0.08f)
                    val travel = Offset(520f * unit, 170f * unit)
                    val headBase = Offset(start.x + travel.x * progress, start.y + travel.y * progress)
                    val angle = 18f * PI.toFloat() / 180f
                    val dir = Offset(cos(angle), sin(angle))
                    val length = 80f * unit
                    val tail = Offset(headBase.x - dir.x * length, headBase.y - dir.y * length)
                    drawLine(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.White.copy(alpha = fade),
                            ),
                            start = tail,
                            end = headBase,
                        ),
                        start = tail,
                        end = headBase,
                        strokeWidth = (2f * unit).coerceIn(1f, 8f),
                        cap = StrokeCap.Round,
                    )
                    drawCircle(
                        Color.White.copy(alpha = (fade * 0.8f).coerceIn(0f, 1f)),
                        radius = (1.4f * unit).coerceIn(0.8f, 6f),
                        center = headBase,
                    )
                }
            }
        }
    }
}
