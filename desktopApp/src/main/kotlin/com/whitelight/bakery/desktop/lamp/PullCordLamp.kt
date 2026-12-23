package com.whitelight.bakery.desktop.lamp

import androidx.compose.animation.core.Animatable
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Full pull distance in the prototype's viewBox units. */
private const val CORD_TRAVEL = 52f

/** Swinging gold cord bead token from `bakery_login.html`. */
private val CordBeadGold = Color(0xFFE8B84A)

/**
 * Desk lamp with a clickable pull cord, ported from the prototype SVG.
 *
 * [pull] is the 0..1 spring progress of the cord: it yanks down quickly and
 * springs back, so the knob and the cord stretch follow it. [lit] turns on the
 * bulb, the glow and the cone of light; [accent] colours the metalwork trim,
 * the bulb halo and the light cone. [direction] (clamped to -1..1) swivels the
 * lamp head and beam so each lamp shade casts light in its own direction.
 */
@Composable
fun PullCordLamp(
    accent: Color,
    lit: Boolean,
    pull: Float,
    onPull: () -> Unit,
    modifier: Modifier = Modifier,
    description: String = "Desk lamp with a pull cord",
    onClickLabel: String = "Pull the lamp cord",
    reveal: Float = 1f,
    direction: Float = 0f,
    beamColor: Color = accent,
) {
    val reducedMotion = rememberReducedMotion()
    val pulsePhase: Float = if (reducedMotion) {
        0f
    } else {
        val pulse = rememberInfiniteTransition(label = "lamp-cord-pulse")
        val pulseValue by pulse.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(2200), RepeatMode.Restart),
            label = "lamp-cord-pulse-phase",
        )
        if (pulseValue.isFinite()) pulseValue.coerceIn(0f, 1f) else 0f
    }
    val swingPhase = rememberLampFloatPhase()
    val flash = remember { Animatable(0f) }
    // Every fresh lit shade / cord pull flashes the beam bright and settles to
    // its steady glow, like `.lamp.lit .beam` in the prototype.
    LaunchedEffect(lit, beamColor, reducedMotion) {
        if (!lit || reducedMotion) {
            flash.snapTo(0f)
            return@LaunchedEffect
        }
        flash.snapTo(1f)
        flash.animateTo(
            targetValue = 0f,
            animationSpec = tween(durationMillis = 620, easing = FastOutSlowInEasing),
        )
    }

    Box(
        modifier = modifier
            .clickable(role = Role.Button, onClickLabel = onClickLabel, onClick = onPull)
            .semantics { contentDescription = description },
    ) {
        Canvas(Modifier.matchParentSize()) {
            val scale = min(size.width / 180f, size.height / 268f)
            if (!scale.isFinite() || scale <= 0f) return@Canvas
            val offsetX = (size.width - 180f * scale) / 2f
            val offsetY = (size.height - 268f * scale) / 2f
            val safePull = if (pull.isFinite()) pull.coerceIn(0f, 2f) else 0f
            val travel = CORD_TRAVEL * safePull
            val illumination = if (lit && reveal.isFinite()) reveal.coerceIn(0f, 1f) else 0f
            val flashValue = if (lit && flash.value.isFinite()) flash.value.coerceIn(0f, 1f) else 0f
            val beamStrength = if (lit) {
                (illumination * (0.62f + 0.70f * flashValue + 0.16f * illumination))
                    .let { if (it.isFinite()) it.coerceIn(0f, 1.48f) else 0f }
            } else {
                0f
            }
            fun beamAlpha(base: Float): Float = (base * beamStrength).coerceIn(0f, 1f)
            val safeDirection = if (direction.isFinite()) direction.coerceIn(-1f, 1f) else 0f
            val headPivot = Offset(92f, 150f)
            // Positive directions swing the beam to the right on screen.
            val headRotation = -safeDirection * 16f
            val poolCenterX = 82f + safeDirection * 52f

            withTransform({
                translate(offsetX, offsetY)
                scale(scale, scale, Offset.Zero)
                translate(0f, -92f)
            }) {
                // Floor pool of light, following the swivelled beam.
                if (lit && illumination > 0f) {
                    drawOval(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                beamColor.copy(alpha = beamAlpha(0.46f)),
                                Color.Transparent,
                            ),
                            center = Offset(poolCenterX, 352f),
                            radius = 100f,
                        ),
                        topLeft = Offset(poolCenterX - 100f, 336f),
                        size = Size(200f, 32f),
                    )
                }

                // Cone of light, rotating with the lamp head.
                if (lit && illumination > 0f) {
                    withTransform({ rotate(degrees = headRotation, pivot = headPivot) }) {
                        val coneA = Path().apply {
                            moveTo(62f, 153f)
                            lineTo(129f, 153f)
                            lineTo(125f, 352f)
                            lineTo(-34f, 352f)
                            close()
                        }
                        drawPath(
                            coneA,
                            Brush.linearGradient(
                                colorStops = arrayOf(
                                    0f to beamColor.copy(alpha = beamAlpha(0.86f)),
                                    0.55f to beamColor.copy(alpha = beamAlpha(0.58f)),
                                    1f to beamColor.copy(alpha = beamAlpha(0.18f)),
                                ),
                                start = Offset(0f, 153f),
                                end = Offset(0f, 352f),
                            ),
                        )
                        val coneB = Path().apply {
                            moveTo(80f, 153f)
                            lineTo(122f, 153f)
                            lineTo(120f, 352f)
                            lineTo(14f, 352f)
                            close()
                        }
                        drawPath(
                            coneB,
                            Brush.linearGradient(
                                colorStops = arrayOf(
                                    0f to beamColor.copy(alpha = beamAlpha(0.62f)),
                                    1f to beamColor.copy(alpha = beamAlpha(0.06f)),
                                ),
                                start = Offset(0f, 153f),
                                end = Offset(0f, 352f),
                            ),
                        )
                    }
                }

                // Base, arms and joints.
                val metal = Brush.linearGradient(
                    colors = listOf(LampRoom.MetalLight, LampRoom.MetalMid, LampRoom.MetalDark),
                    start = Offset(52f, 105f),
                    end = Offset(132f, 151f),
                )
                drawOval(metal, topLeft = Offset(34f, 343f), size = Size(92f, 16f))
                drawOval(
                    accent,
                    topLeft = Offset(71f, 346.9f),
                    size = Size(18f, 5.2f),
                    style = Stroke(2f),
                )
                drawLine(
                    LampRoom.ArmDark,
                    Offset(80f, 346f),
                    Offset(58f, 256f),
                    strokeWidth = 6f,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    Color.White.copy(alpha = 0.08f),
                    Offset(78.5f, 344f),
                    Offset(56.8f, 256f),
                    strokeWidth = 1.2f,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    LampRoom.ArmDark,
                    Offset(58f, 256f),
                    Offset(92f, 154f),
                    strokeWidth = 6f,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    Color.White.copy(alpha = 0.08f),
                    Offset(56.5f, 254f),
                    Offset(90.5f, 152f),
                    strokeWidth = 1.2f,
                    cap = StrokeCap.Round,
                )
                drawCircle(LampRoom.JointFill, radius = 5.5f, center = Offset(58f, 256f))
                drawCircle(
                    accent,
                    radius = 5.5f,
                    center = Offset(58f, 256f),
                    style = Stroke(2f),
                )

                // Lamp head, rim and bulb swivel around the arm joint so each
                // shade aims its silhouette and beam in a distinct direction.
                withTransform({ rotate(degrees = headRotation, pivot = headPivot) }) {
                    val head = Path().apply {
                        moveTo(52f, 151f)
                        cubicTo(52f, 121f, 66f, 105f, 92f, 105f)
                        cubicTo(118f, 105f, 132f, 121f, 132f, 151f)
                        close()
                    }
                    drawPath(head, metal)
                    val highlight = Path().apply {
                        moveTo(62f, 128f)
                        cubicTo(66f, 116f, 76f, 110f, 88f, 108f)
                    }
                    drawPath(
                        highlight,
                        Color.White.copy(alpha = 0.1f),
                        style = Stroke(2f, cap = StrokeCap.Round),
                    )

                    // Rim, bulb and head joint.
                    drawOval(LampRoom.JointFill, topLeft = Offset(52f, 144.5f), size = Size(80f, 15f))
                    drawOval(
                        beamColor,
                        topLeft = Offset(52f, 144.5f),
                        size = Size(80f, 15f),
                        style = Stroke(2f),
                    )
                    if (lit && illumination > 0f) {
                        drawOval(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = illumination),
                                    Color.White.copy(alpha = 0.9f * illumination),
                                    Color.Transparent,
                                ),
                                center = Offset(92f, 152f),
                                radius = 30f,
                            ),
                            topLeft = Offset(60f, 146f),
                            size = Size(64f, 12f),
                        )
                        drawOval(
                            beamColor.copy(alpha = beamAlpha(0.42f)),
                            topLeft = Offset(44f, 141.5f),
                            size = Size(96f, 21f),
                        )
                    }
                    drawCircle(LampRoom.JointFill, radius = 3.6f, center = Offset(92f, 154f))
                    drawCircle(
                        accent,
                        radius = 3.6f,
                        center = Offset(92f, 154f),
                        style = Stroke(1.6f),
                    )

                    // Metal rim highlight on the cone opening.
                    if (lit && illumination > 0f) {
                        drawOval(
                            beamColor.copy(alpha = beamAlpha(0.55f + 0.35f * flashValue)),
                            topLeft = Offset(52f, 149f),
                            size = Size(80f, 8f),
                            style = Stroke(1f, join = StrokeJoin.Round),
                        )
                    }
                }

                // Pull cord: anchored to the swivelled rim, stretches down and
                // then springs back.
                val tiltRad = Math.toRadians(headRotation.toDouble())
                val anchorDx = 115f - headPivot.x
                val anchorDy = 155f - headPivot.y
                val cordAnchor = Offset(
                    headPivot.x + (anchorDx * cos(tiltRad) - anchorDy * sin(tiltRad)).toFloat(),
                    headPivot.y + (anchorDx * sin(tiltRad) + anchorDy * cos(tiltRad)).toFloat(),
                )
                // Cord anchored to the swivelled rim with a subtle gold-bead swing.
                val rawSwing = sin(swingPhase.value.takeIf { it.isFinite() } ?: 0f) * 0.14f
                val safeSwing = if (rawSwing.isFinite()) rawSwing.coerceIn(-0.28f, 0.28f) else 0f
                val cordLength = (57f * (1f + travel / 59f)).let {
                    if (it.isFinite()) it.coerceIn(57f, 240f) else 57f
                }
                val beadX = (cordAnchor.x + sin(safeSwing) * cordLength)
                    .let { if (it.isFinite()) it.coerceIn(-64f, 244f) else cordAnchor.x }
                val beadY = (cordAnchor.y + cos(safeSwing) * cordLength)
                    .let { if (it.isFinite()) it.coerceIn(0f, 360f) else cordAnchor.y + 57f }
                val knob = Offset(beadX, beadY)
                drawLine(
                    CordBeadGold.copy(alpha = 0.86f),
                    cordAnchor,
                    knob,
                    strokeWidth = 1.8f,
                    cap = StrokeCap.Round,
                )
                if (!lit) {
                    drawCircle(
                        CordBeadGold.copy(alpha = ((1f - pulsePhase) * 0.7f).coerceIn(0f, 1f)),
                        radius = (7f + 11f * pulsePhase).coerceIn(7f, 30f),
                        center = knob,
                        style = Stroke(1.2f),
                    )
                }
                drawCircle(LampRoom.KnobFill, radius = 6.5f, center = knob)
                drawCircle(CordBeadGold, radius = 6.5f, center = knob, style = Stroke(2f))
                drawCircle(CordBeadGold, radius = 2.2f, center = knob)
                drawCircle(
                    Color(0xFFFFF3C4).copy(alpha = 0.82f),
                    radius = 1.4f,
                    center = Offset(knob.x - 1.6f, knob.y - 1.8f),
                )
            }
        }
    }
}
