package com.whitelight.bakery.desktop.lamp

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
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

// One reusable unit star; per-frame drawing only translates/rotates/scales it.
private val NightStarPath: Path = Path().apply {
    moveTo(0f, -1f)
    lineTo(0.22f, -0.22f)
    lineTo(1f, 0f)
    lineTo(0.22f, 0.22f)
    lineTo(0f, 1f)
    lineTo(-0.22f, 0.22f)
    lineTo(-1f, 0f)
    lineTo(-0.22f, -0.22f)
    close()
}

private const val SHOOTING_STAR_ANGLE_DEGREES = 18f
private val ShootingStarAngleRadians = (18.0 * PI / 180.0).toFloat()
private val ShootingStarDirX = cos(ShootingStarAngleRadians)
private val ShootingStarDirY = sin(ShootingStarAngleRadians)

/**
 * Pre-built normalized gradient brushes. Every brush is created once per lamp
 * accent and drawn through DrawScope transforms, so the Skia shaders cached by
 * ShaderBrush are reused instead of allocating 30 radial gradients per frame.
 */
private data class NightSkyBrushes(
    val wash: Brush,
    val starGlow: Brush,
    val streak: Brush,
)

private fun buildNightSkyBrushes(accent: Color): NightSkyBrushes {
    val base = LampRoom.Background
    val tint = lerp(base, accent, 0.22f)
    val radialColors = List(21) { index ->
        val t = index / 20f
        if (t <= 0.55f) {
            lerp(tint, base, (t / 0.55f).coerceIn(0f, 1f))
        } else {
            base
        }
    }
    return NightSkyBrushes(
        wash = Brush.radialGradient(
            colors = radialColors,
            center = Offset.Zero,
            radius = 1f,
        ),
        starGlow = Brush.radialGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.38f),
                accent.copy(alpha = 0.22f),
                Color.Transparent,
            ),
            center = Offset.Zero,
            radius = 1f,
        ),
        streak = Brush.linearGradient(
            colors = listOf(Color.Transparent, Color.White),
            start = Offset.Zero,
            end = Offset(1f, 0f),
        ),
    )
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
    val reducedMotion = rememberReducedMotion()
    val starCycle = rememberDesktopPhase(
        durationMillis = 9_000,
        reducedMotion = reducedMotion,
        maxFps = 30,
    )
    val brushes = remember(accent) { buildNightSkyBrushes(accent) }
    Canvas(modifier) {
        val width = size.width
        val height = size.height
        if (!width.isFinite() || !height.isFinite() || width <= 0f || height <= 0f) return@Canvas
        val base = LampRoom.Background
        val cycle = if (reducedMotion) {
            0f
        } else {
            starCycle.value.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
        }
        val revealAmount = if (reveal.isFinite()) reveal.coerceIn(0f, 1f) else 0f
        val unit = 1.dp.toPx().takeIf { it.isFinite() && it > 0f } ?: 1f
        val elapsed = cycle * 9f

        clipRect(0f, 0f, width, height) {
            drawRect(base)

            // radial-gradient(circle at 20% 8%, color-mix(--c 22%, #05070a), #05070a 55%)
            val centerX = width * 0.20f
            val centerY = height * 0.08f
            val reach = maxOf(width, height).let { it * (0.98f + 0.04f * if (lit) revealAmount else 1f) }
                .let { if (it.isFinite()) it.coerceIn(1f, 8192f) else 1f }
            withTransform({
                translate(centerX, centerY)
                scale(reach, reach, Offset.Zero)
            }) {
                drawRect(
                    brush = brushes.wash,
                    topLeft = Offset(-centerX / reach, -centerY / reach),
                    size = Size(width / reach, height / reach),
                )
            }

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
                val radiusPx = (star.sizeDp.dp.toPx() * 0.5f * scale)
                    .let { if (it.isFinite()) it.coerceIn(0.5f, 128f) else 1f }
                val alpha = (flyOpacity * innerAlpha * star.brightness).coerceIn(0f, 1f)
                if (alpha <= 0.004f) return@forEach

                val glowRadius = (radiusPx * 2.6f).let { if (it.isFinite()) it.coerceIn(1f, 256f) else 1f }
                withTransform({
                    translate(cx, cy)
                    scale(glowRadius, glowRadius, Offset.Zero)
                }) {
                    drawCircle(
                        brush = brushes.starGlow,
                        radius = 1f,
                        center = Offset.Zero,
                        alpha = alpha,
                    )
                }
                withTransform({
                    translate(cx, cy)
                    rotate(rotation, Offset.Zero)
                    scale(radiusPx, radiusPx, Offset.Zero)
                }) {
                    drawPath(
                        path = NightStarPath,
                        color = Color.White,
                        alpha = alpha,
                    )
                }
            }

            // Periodic shooting star: a white tail streaking down-right on an
            // 18 degree diagonal, six second cycle with a one second delay.
            if (!reducedMotion) {
                val cycleRaw = (elapsed - 1f) / 6f
                val meteorCycle = ((cycleRaw % 1f) + 1f) % 1f
                if (meteorCycle < 0.16f) {
                    val progress = (meteorCycle / 0.16f).coerceIn(0f, 1f)
                    val fade = (1f - progress).coerceIn(0f, 1f)
                    val startX = -90f * unit
                    val startY = height * 0.08f
                    val headX = startX + 520f * unit * progress
                    val headY = startY + 170f * unit * progress
                    val length = 80f * unit
                    if (length > 0.0001f) {
                        val tailX = headX - ShootingStarDirX * length
                        val tailY = headY - ShootingStarDirY * length
                        val lineWidth = (2f * unit).coerceIn(1f, 8f)
                        withTransform({
                            translate(tailX, tailY)
                            rotate(SHOOTING_STAR_ANGLE_DEGREES, Offset.Zero)
                            scale(length, length, Offset.Zero)
                        }) {
                            drawLine(
                                brush = brushes.streak,
                                start = Offset.Zero,
                                end = Offset(1f, 0f),
                                strokeWidth = lineWidth / length,
                                cap = StrokeCap.Round,
                                alpha = fade,
                            )
                        }
                    }
                    drawCircle(
                        color = Color.White,
                        radius = (1.4f * unit).coerceIn(0.8f, 6f),
                        center = Offset(headX, headY),
                        alpha = (fade * 0.8f).coerceIn(0f, 1f),
                    )
                }
            }
        }
    }
}
