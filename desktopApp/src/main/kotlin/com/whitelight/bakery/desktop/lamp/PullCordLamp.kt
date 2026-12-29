package com.whitelight.bakery.desktop.lamp

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlin.math.min

/** Swinging gold cord bead token from `bakery_login.html`. */
private val CordBeadGold = Color(0xFFE8B84A)

private val LampBaseFill = Color(0xFF3A4352)
private val LampOutline = Color(0xFF9AA4B5)
private val LampArm = Color(0xFFAEB8C9)
private val LampCord = Color(0xFFC5CCD8)
private val LampJoint = Color(0xFFDFE5EE)
private val LampShadeFill = Color(0xFF465166)

// Static geometry in the 64 x 80 viewBox. Built once so the per-frame draw
// never allocates new paths or brushes while the cord swings and head nods.
private val LampArmPath = Path().apply {
    moveTo(22f, 71f)
    lineTo(10f, 46f)
    lineTo(28f, 20f)
}

private val LampBeamPath = Path().apply {
    moveTo(11f, -9f)
    lineTo(82f, -30f)
    lineTo(82f, 34f)
    lineTo(11f, 9f)
    close()
}

private val LampShadePath = Path().apply {
    moveTo(12f, -12f)
    cubicTo(-9f, -13f, -9f, 13f, 12f, 12f)
    close()
}

/**
 * Desk lamp with a clickable pull cord, ported from the `64 x 80` SVG in
 * `bakery_login.html`: elliptical base, two-segment articulated arm, pivoting
 * shade with a nodding head, directional beam cone and a swinging cord with
 * the `#e8b84a` gold bead. [pull] is the 0..1 spring progress of the cord;
 * [lit] reveals the bulb and beam; reduced motion freezes the nod and swing.
 *
 * The swing and nod loops are kept as [State] values and read inside the
 * Canvas draw lambda (never in composition), so the lamp animates purely in
 * the draw phase without recomposing the header or login screen every frame.
 */
@Composable
fun PullCordLamp(
    accent: Color,
    lit: Boolean,
    pull: () -> Float,
    onPull: () -> Unit,
    modifier: Modifier = Modifier,
    description: String = "Desk lamp with a pull cord",
    onClickLabel: String = "Pull the lamp cord",
    reveal: () -> Float = { 1f },
    direction: Float = 0f,
    beamColor: Color = accent,
) {
    val reducedMotion = rememberReducedMotion()
    val swingState: State<Float> = if (reducedMotion) {
        remember { mutableStateOf(0.5f) }
    } else {
        val transition = rememberInfiniteTransition(label = "lamp-cord-swing")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "lamp-cord-swing-value",
        )
    }
    val nodState: State<Float> = if (reducedMotion) {
        remember { mutableStateOf(0.5f) }
    } else {
        val transition = rememberInfiniteTransition(label = "lamp-head-nod")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 3500, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "lamp-head-nod-value",
        )
    }
    val beamBrush = remember(beamColor) {
        Brush.linearGradient(
            colors = listOf(
                beamColor.copy(alpha = 0.68f),
                beamColor.copy(alpha = 0.30f),
                Color.Transparent,
            ),
            start = Offset(11f, 0f),
            end = Offset(82f, 0f),
        )
    }

    Box(
        modifier = modifier
            .clickable(role = Role.Button, onClickLabel = onClickLabel, onClick = onPull)
            .semantics { contentDescription = description },
    ) {
        Canvas(Modifier.matchParentSize()) {
            val width = size.width
            val height = size.height
            if (!width.isFinite() || !height.isFinite() || width <= 0f || height <= 0f) return@Canvas
            val scale = min(width / 64f, height / 80f)
            if (!scale.isFinite() || scale <= 0f) return@Canvas
            val offsetX = (width - 64f * scale) / 2f
            val offsetY = (height - 80f * scale) / 2f
            val safePull = pull().let { if (it.isFinite()) it.coerceIn(0f, 1f) else 0f }
            val drop = 9f * safePull
            val illumination = if (lit) {
                reveal().let { if (it.isFinite()) it.coerceIn(0f, 1f) else 0f }
            } else {
                0f
            }
            val safeDirection = if (direction.isFinite()) direction.coerceIn(-1f, 1f) else 0f
            val headRotation = (17f + safeDirection * 2.5f).coerceIn(10f, 24f)
            val swingNormalized = swingState.value.let { if (it.isFinite()) it.coerceIn(0f, 1f) else 0.5f }
            val nodNormalized = nodState.value.let { if (it.isFinite()) it.coerceIn(0f, 1f) else 0.5f }
            val swingDegrees = if (reducedMotion) 0f else ((swingNormalized * 2f - 1f) * 3f).coerceIn(-3f, 3f)
            val nodDegrees = if (reducedMotion) 0f else ((nodNormalized * 2f - 1f) * 4f).coerceIn(-4f, 4f)

            withTransform({
                translate(offsetX, offsetY)
                scale(scale, scale, Offset.Zero)
            }) {
                // Base ellipse.
                drawOval(
                    color = LampBaseFill,
                    topLeft = Offset(7f, 68f),
                    size = Size(30f, 8f),
                )
                drawOval(
                    color = LampOutline,
                    topLeft = Offset(7f, 68f),
                    size = Size(30f, 8f),
                    style = Stroke(width = 0.8f),
                )

                // Articulated arm and shoulder joint.
                drawPath(
                    LampArmPath,
                    color = LampArm,
                    style = Stroke(width = 2.6f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
                drawCircle(LampJoint, radius = 3f, center = Offset(10f, 46f))

                // Hanging pull cord + gold bead (swings from the arm/shade top).
                withTransform({ rotate(swingDegrees, pivot = Offset(32f, 24f)) }) {
                    drawLine(
                        color = LampCord,
                        start = Offset(32f, 24f),
                        end = Offset(32f, 52f + drop),
                        strokeWidth = 0.9f,
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        color = LampCord,
                        start = Offset(32f, 30f),
                        end = Offset(32f, 52f + drop),
                        strokeWidth = 0.9f,
                        cap = StrokeCap.Round,
                    )
                    drawCircle(
                        color = CordBeadGold,
                        radius = 3.6f,
                        center = Offset(32f, 55f + drop),
                    )
                }

                // Swivelling / nodding lamp head + directional beam cone.
                withTransform({
                    translate(28f, 20f)
                    rotate(headRotation, pivot = Offset.Zero)
                }) {
                    withTransform({ rotate(nodDegrees, pivot = Offset.Zero) }) {
                        if (lit && illumination > 0.001f) {
                            drawPath(
                                path = LampBeamPath,
                                brush = beamBrush,
                                alpha = illumination,
                            )
                        }

                        drawPath(LampShadePath, color = LampShadeFill)
                        drawPath(
                            LampShadePath,
                            color = LampOutline,
                            style = Stroke(width = 0.8f, join = StrokeJoin.Round),
                        )

                        if (lit && illumination > 0.001f) {
                            // Lit bulb face at the shade opening (`.glow`).
                            drawOval(
                                color = accent.copy(alpha = illumination),
                                topLeft = Offset(12f - 3.2f, -11f),
                                size = Size(6.4f, 22f),
                            )
                        }
                        drawCircle(LampJoint, radius = 3f, center = Offset.Zero)
                    }
                }
            }
        }
    }
}
