package com.whitelight.bakery.desktop.lamp

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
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

// The starfield is sampled at ~30fps instead of every display frame; the
// drift/twinkle motion is slow enough that the lower rate looks identical
// while halving the full-window redraw cost.
private const val STARFIELD_FRAME_INTERVAL_NANOS = 33_000_000L

/** Unit 4-point star centred on the origin, reused under a scale transform. */
private fun unitStarPath(): Path = Path().apply {
    moveTo(0.00f, -0.50f)
    lineTo(0.11f, -0.11f)
    lineTo(0.50f, 0.00f)
    lineTo(0.11f, 0.11f)
    lineTo(0.00f, 0.50f)
    lineTo(-0.11f, 0.11f)
    lineTo(-0.50f, 0.00f)
    lineTo(-0.11f, -0.11f)
    close()
}

/**
 * The dark room behind the login dashboard, matching `bakery_login.html`:
 * `#05070a` base with a radial wash centred at 20% / 8% and tinted by the
 * active lamp accent `--c`, twinkling 4-point star particles, and one periodic
 * shooting-star streak. Reduced motion keeps the sky static and skips the
 * streak completely.
 *
 * The room wash, unit glow brush and star path are cached per size/accent with
 * [drawWithCache], and the drift/twinkle phase is sampled at ~30fps, so the
 * full-window backdrop no longer allocates 28 radial gradients + 28 paths per
 * frame.
 */
@Composable
fun LampRoomBackdrop(
    accent: Color,
    lit: Boolean,
    reveal: () -> Float = { 1f },
    modifier: Modifier = Modifier,
) {
    val phase = rememberLampFloatPhase()
    val reducedMotion = rememberReducedMotion()
    val starPhase = remember { mutableStateOf(0f) }
    LaunchedEffect(reducedMotion, phase) {
        if (reducedMotion) {
            starPhase.value = 0f
            return@LaunchedEffect
        }
        var lastSample = 0L
        while (true) {
            withFrameNanos { frameTimeNanos ->
                if (lastSample == 0L) lastSample = frameTimeNanos
                if (frameTimeNanos - lastSample >= STARFIELD_FRAME_INTERVAL_NANOS) {
                    lastSample = frameTimeNanos
                    starPhase.value = phase.value
                }
            }
        }
    }
    Spacer(
        modifier.drawWithCache {
            val width = size.width
            val height = size.height
            val base = LampRoom.Background
            val center = Offset(width * 0.20f, height * 0.08f)
            val reach = maxOf(width, height).let { if (it.isFinite()) it.coerceIn(1f, 8192f) else 1f }
            val tint = lerp(base, accent, 0.22f)
            val radialColors = List(21) { index ->
                val t = index / 20f
                if (t <= 0.55f) {
                    lerp(tint, base, (t / 0.55f).coerceIn(0f, 1f))
                } else {
                    base
                }
            }
            // Static room wash: built once per size/accent instead of per frame.
            val washBrush = Brush.radialGradient(
                colors = radialColors,
                center = center,
                radius = reach,
            )
            // Unit glow brush drawn under a translate/scale transform per star.
            // Radius 1.3 matches glowRadius / (radiusPx * 2f) in the unified
            // star transform so the gradient always fills the glow circle.
            val glowBrush = Brush.radialGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.38f),
                    accent.copy(alpha = 0.22f),
                    Color.Transparent,
                ),
                center = Offset.Zero,
                radius = 1.3f,
            )
            val starPath = unitStarPath()
            // Fixed-origin tail brush for the shooting star; translated and
            // rotated at draw time so no gradient is allocated per frame.
            val shootingTailBrush = Brush.linearGradient(
                colors = listOf(
                    Color.Transparent,
                    Color.White,
                ),
                start = Offset(-80f, 0f),
                end = Offset.Zero,
            )
            onDrawBehind {
                if (!width.isFinite() || !height.isFinite() || width <= 0f || height <= 0f) return@onDrawBehind
                val motion = starPhase.value.takeIf { it.isFinite() } ?: 0f
                val revealAmount = reveal().let { if (it.isFinite()) it.coerceIn(0f, 1f) else 0f }
                val unit = 1.dp.toPx().takeIf { it.isFinite() && it > 0f } ?: 1f
                val elapsed = if (reducedMotion) {
                    0f
                } else {
                    ((motion / (2f * PI.toFloat())) * 9f).let { if (it.isFinite()) it else 0f }
                }

                clipRect(0f, 0f, width, height) {
                    drawRect(base)
                    drawRect(brush = washBrush)

                    // .fly: white 4-point stars with a white + accent drop shadow.
                    // Lit keeps them at 0.55 opacity; blackout lifts them to full.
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

                        // One transform per star for both glow and 4-point
                        // core: halves matrix save/restore calls vs. two
                        // transforms, with no per-frame path or brush creation.
                        withTransform({
                            translate(cx, cy)
                            rotate(rotation, pivot = Offset.Zero)
                            scale(radiusPx * 2f, radiusPx * 2f, pivot = Offset.Zero)
                        }) {
                            drawCircle(
                                brush = glowBrush,
                                radius = 1.3f,
                                center = Offset.Zero,
                                alpha = alpha,
                            )
                            drawPath(starPath, Color.White.copy(alpha = alpha))
                        }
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
                            val length = 80f * unit
                            withTransform({
                                translate(headBase.x, headBase.y)
                                rotate(18f, pivot = Offset.Zero)
                            }) {
                                drawLine(
                                    brush = shootingTailBrush,
                                    start = Offset(-length, 0f),
                                    end = Offset.Zero,
                                    alpha = fade,
                                    strokeWidth = (2f * unit).coerceIn(1f, 8f),
                                    cap = StrokeCap.Round,
                                )
                                drawCircle(
                                    Color.White.copy(alpha = (fade * 0.8f).coerceIn(0f, 1f)),
                                    radius = (1.4f * unit).coerceIn(0.8f, 6f),
                                    center = Offset.Zero,
                                )
                            }
                        }
                    }
                }
            }
        },
    )
}
