package com.whitelight.bakery.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.whitelight.bakery.ui.lamp.WhitelightLampEmblem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

internal enum class SignOutLockPhase { Idle, Closing, Clearing, Opening }

private const val LOCK_CLOSE_MILLIS = 1100
private const val LOCK_ARC_MILLIS = 2200
private const val LOCK_CONTENT_FADE_MILLIS = 420
private const val LOCK_CLEAR_HOLD_MILLIS = 850L
private const val LOCK_OPEN_MILLIS = 1600
private const val LOCK_REDUCED_HOLD_MILLIS = 240L

private val LockDustWarm = Color(0xFFFFE6B0)

private data class LockDustParticle(
    val x: Float,
    val y: Float,
    val radiusDp: Float,
    val speedDp: Float,
)

private val LockDustParticles: List<LockDustParticle> = Random(613).let { random ->
    List(44) {
        LockDustParticle(
            x = random.nextFloat(),
            y = random.nextFloat(),
            radiusDp = 0.6f + random.nextFloat() * 2.5f,
            speedDp = 10f + random.nextFloat() * 42f,
        )
    }
}

/**
 * Drives the mirrored `bakery_glass_doors.html` lock transition on sign out:
 * close both frosted lamp-tinted doors, clear the session behind them while
 * showing the locking progress, then reopen and settle onto the Login
 * Dashboard. Reduced motion snaps through the same lock and teardown without
 * sliding the doors. All animation and teardown coordination lives in one
 * cancellable job owned by the composition.
 */
internal class SignOutLockController(
    private val scope: CoroutineScope,
    private val reducedMotion: Boolean,
) {
    var phase by mutableStateOf(SignOutLockPhase.Idle)
        private set
    var status by mutableStateOf("Locking workspace…")
        private set
    var loginResetKey by mutableStateOf(0)
        private set

    internal val doorClosed = Animatable(0f)
    internal val arcProgress = Animatable(0f)
    internal val contentAlpha = Animatable(0f)

    private var job: Job? = null

    fun requestSignOut(signOut: (onComplete: () -> Unit) -> Unit) {
        if (phase != SignOutLockPhase.Idle) return
        job?.cancel()
        // Re-key the Login Dashboard so password/visibility/errors/register mode
        // and every other transient login field start from a clean slate.
        loginResetKey++
        job = scope.launch {
            try {
                if (reducedMotion) {
                    phase = SignOutLockPhase.Closing
                    status = "Clearing session…"
                    doorClosed.snapTo(1f)
                    arcProgress.snapTo(1f)
                    contentAlpha.snapTo(1f)
                    val done = CompletableDeferred<Unit>()
                    signOut { done.complete(Unit) }
                    done.await()
                    loginResetKey++
                    delay(LOCK_REDUCED_HOLD_MILLIS)
                    phase = SignOutLockPhase.Idle
                    doorClosed.snapTo(0f)
                    arcProgress.snapTo(0f)
                    contentAlpha.snapTo(0f)
                    return@launch
                }

                val easing = CubicBezierEasing(0.65f, 0f, 0.25f, 1f)
                phase = SignOutLockPhase.Closing
                status = "Locking workspace…"
                doorClosed.snapTo(0f)
                arcProgress.snapTo(0f)
                contentAlpha.snapTo(0f)

                val arcJob = launch {
                    arcProgress.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(
                            durationMillis = LOCK_ARC_MILLIS,
                            easing = LinearEasing,
                        ),
                    )
                }
                doorClosed.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = LOCK_CLOSE_MILLIS, easing = easing),
                )

                // The doors are shut; clear the session behind the frosted glass.
                phase = SignOutLockPhase.Clearing
                status = "Clearing session…"
                val reveal = launch {
                    contentAlpha.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = LOCK_CONTENT_FADE_MILLIS),
                    )
                }
                val done = CompletableDeferred<Unit>()
                signOut { done.complete(Unit) }
                val minimumHold = launch { delay(LOCK_CLEAR_HOLD_MILLIS) }
                reveal.join()
                minimumHold.join()
                done.await()
                loginResetKey++

                phase = SignOutLockPhase.Opening
                arcJob.cancel()
                val fadeOut = launch {
                    contentAlpha.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(durationMillis = LOCK_CONTENT_FADE_MILLIS),
                    )
                }
                val openJob = launch {
                    doorClosed.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(durationMillis = LOCK_OPEN_MILLIS, easing = easing),
                    )
                }
                fadeOut.join()
                openJob.join()
                phase = SignOutLockPhase.Idle
                doorClosed.snapTo(0f)
                arcProgress.snapTo(0f)
                contentAlpha.snapTo(0f)
            } catch (cancelled: CancellationException) {
                throw cancelled
            }
        }
    }

    fun cancel() {
        // Cancelling the parent job cancels every child Animatable cleanly.
        job?.cancel()
        job = null
    }
}

/**
 * The glass-doors lock overlay: two frosted lamp-tinted doors slide inward with
 * a warm seam and floating dust, a progress ring and locking status fade in,
 * and then the doors part again over the Login Dashboard.
 */
@Composable
internal fun GlassDoorLockOverlay(
    accent: Color,
    status: () -> String,
    doorClosed: () -> Float,
    arcProgress: () -> Float,
    contentAlpha: () -> Float,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
) {
    val dustPhase: State<Float> = if (reducedMotion) {
        remember { mutableStateOf(0f) }
    } else {
        val transition = rememberInfiniteTransition(label = "glass-lock-dust")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 6000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "glass-lock-dust-phase",
        )
    }
    val statusText = status()
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent().changes.forEach { it.consume() }
                    }
                }
            },
    ) {
        val doorWidth = maxWidth * 0.505f
        val ringSize = minOf(maxWidth * 0.56f, maxHeight * 0.38f, 208.dp)
        val ringTop = (maxHeight * 0.42f - ringSize / 2).coerceAtLeast(0.dp)
        val textTop = maxOf(maxHeight * 0.59f, ringTop + ringSize + 12.dp)

        LockDoor(
            accent = accent,
            leftDoor = true,
            closed = doorClosed,
            modifier = Modifier
                .align(Alignment.TopStart)
                .width(doorWidth)
                .fillMaxHeight(),
        )
        LockDoor(
            accent = accent,
            leftDoor = false,
            closed = doorClosed,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .width(doorWidth)
                .fillMaxHeight(),
        )
        LockDust(
            dustPhase = dustPhase,
            doorClosed = doorClosed,
            reducedMotion = reducedMotion,
            modifier = Modifier.matchParentSize(),
        )

        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = ringTop)
                .size(ringSize)
                .graphicsLayer {
                    val alpha = contentAlpha().takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
                    this.alpha = alpha
                    val scale = 0.92f + 0.08f * alpha
                    scaleX = scale
                    scaleY = scale
                },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.matchParentSize()) {
                val stroke = 2.5.dp.toPx()
                val radius = size.minDimension * 0.47f
                val center = Offset(size.width / 2f, size.height / 2f)
                drawCircle(
                    color = Color.White.copy(alpha = 0.13f),
                    radius = radius,
                    center = center,
                    style = Stroke(width = stroke),
                )
                val progress = arcProgress().takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
                if (progress > 0.001f) {
                    val topLeft = Offset(center.x - radius, center.y - radius)
                    val arcSize = Size(radius * 2f, radius * 2f)
                    val sweep = 360f * progress
                    drawArc(
                        color = accent.copy(alpha = 0.26f),
                        startAngle = -90f,
                        sweepAngle = sweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = stroke * 3.2f, cap = StrokeCap.Round),
                    )
                    drawArc(
                        color = accent,
                        startAngle = -90f,
                        sweepAngle = sweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = stroke, cap = StrokeCap.Round),
                    )
                }
            }
            WhitelightLampEmblem(
                accent = accent,
                lit = true,
                reveal = 1f,
                modifier = Modifier.size(ringSize * 0.58f),
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = textTop, start = 24.dp, end = 24.dp)
                .fillMaxWidth()
                .graphicsLayer {
                    val alpha = contentAlpha().takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
                    this.alpha = alpha
                    translationY = (1f - alpha) * 16.dp.toPx()
                },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = statusText,
                color = Color.White,
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.Bold,
                    fontSize = 25.sp,
                ),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "WHITE LIGHT BAKERY · SECURE LOCK",
                color = Color.White.copy(alpha = 0.75f),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 13.sp,
                    letterSpacing = 1.sp,
                ),
            )
        }
    }
}

@Composable
private fun LockDoor(
    accent: Color,
    leftDoor: Boolean,
    closed: () -> Float,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .graphicsLayer {
                val progress = closed().takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
                val shift = size.width * 1.02f * (1f - progress)
                translationX = if (leftDoor) -shift else shift
            }
            .drawBehind {
                val width = size.width
                val height = size.height
                if (!width.isFinite() || !height.isFinite() || width <= 0f || height <= 0f) {
                    return@drawBehind
                }
                val top = lerp(accent, Color(0xFF0B0E16), 0.66f)
                val mid = Color(0xFF07090E).copy(alpha = 0.95f)
                val bottom = lerp(accent, Color(0xFF07090E), 0.78f)
                val startX = if (leftDoor) 0f else width
                val endX = if (leftDoor) width else 0f
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(top, mid, bottom),
                        start = Offset(startX, 0f),
                        end = Offset(endX, height),
                    ),
                )

                // inset 0 0 40px #ffffff14: frosted inner rim and warm seam glow.
                val rim = 40.dp.toPx().coerceAtMost(minOf(width, height) * 0.6f)
                val seamX = if (leftDoor) width else 0f
                val inward = if (leftDoor) -1f else 1f
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            accent.copy(alpha = 0.24f),
                            Color(0xFFF4E4C4).copy(alpha = 0.08f),
                            Color.Transparent,
                        ),
                        start = Offset(seamX, 0f),
                        end = Offset(seamX + inward * rim, 0f),
                    ),
                )
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.06f),
                            Color.Transparent,
                            Color.White.copy(alpha = 0.04f),
                        ),
                        start = Offset(0f, 0f),
                        end = Offset(0f, height),
                    ),
                )

                val seamStroke = 1.dp.toPx()
                val lineX = if (leftDoor) width - seamStroke / 2f else seamStroke / 2f
                drawLine(
                    color = accent.copy(alpha = 0.18f),
                    start = Offset(lineX, 0f),
                    end = Offset(lineX, height),
                    strokeWidth = seamStroke * 5f,
                )
                drawLine(
                    color = lerp(accent, LockDustWarm, 0.35f).copy(alpha = 0.85f),
                    start = Offset(lineX, 0f),
                    end = Offset(lineX, height),
                    strokeWidth = seamStroke,
                )
                drawRect(
                    color = Color.White.copy(alpha = 0.05f),
                    style = Stroke(width = seamStroke),
                )
            },
    )
}

@Composable
private fun LockDust(
    dustPhase: State<Float>,
    doorClosed: () -> Float,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier) {
        val visibility = doorClosed().takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
        if (visibility <= 0.001f) return@Canvas
        val width = size.width
        val height = size.height
        if (!width.isFinite() || !height.isFinite() || width <= 0f || height <= 0f) {
            return@Canvas
        }
        val unit = 1.dp.toPx().takeIf { it.isFinite() && it > 0f } ?: 1f
        val timeSeconds = if (reducedMotion) {
            0f
        } else {
            val raw = dustPhase.value.takeIf { it.isFinite() } ?: 0f
            raw.coerceIn(0f, 1f) * 6f
        }
        LockDustParticles.forEach { particle ->
            val y = if (reducedMotion) {
                particle.y * height
            } else {
                val travel = particle.speedDp * unit * timeSeconds
                val wrapped = ((particle.y * height - travel) % height + height) % height
                wrapped
            }
            val baseX = particle.x * width
            val x = if (reducedMotion) {
                baseX
            } else {
                baseX + sin(timeSeconds * 1.2f + particle.y * 60f) * 12f * unit
            }
            if (x.isFinite() && y.isFinite()) {
                val shimmer = if (reducedMotion) {
                    0.62f
                } else {
                    0.3f + 0.6f * abs(sin(timeSeconds * 1.11f + particle.x * 37f))
                }
                val alpha = (visibility * shimmer * 0.85f).coerceIn(0f, 1f)
                val radius = (particle.radiusDp * unit).coerceIn(0.5f, 64f)
                drawCircle(
                    color = LockDustWarm.copy(alpha = (alpha * 0.28f).coerceIn(0f, 1f)),
                    radius = radius * 2.6f,
                    center = Offset(x, y),
                )
                drawCircle(
                    color = LockDustWarm.copy(alpha = alpha),
                    radius = radius,
                    center = Offset(x, y),
                )
            }
        }
    }
}
