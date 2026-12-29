package com.whitelight.bakery.desktop

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.whitelight.bakery.desktop.lamp.WhitelightLampEmblem
import com.whitelight.bakery.desktop.lamp.rememberDesktopPhase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

internal enum class GlassDoorPhase {
    Idle,
    EnterClosing,
    EnterLoading,
    EnterOpening,
    LeaveClosing,
    LeaveLoading,
    LeaveOpening,
}

internal val GlassDoorPhase.isEnterPhase: Boolean
    get() = this == GlassDoorPhase.EnterClosing ||
        this == GlassDoorPhase.EnterLoading ||
        this == GlassDoorPhase.EnterOpening

// `bakery_glass_doors2.html` uses T=1; keep those timings so the door sweep,
// emblem flight, status cadence and reveal match the reference.
private const val DOOR_CLOSE_MILLIS = 1700
private const val INITIAL_FLIGHT_WAIT_MILLIS = 1800L
private const val EMBLEM_TO_CENTER_MILLIS = 2000
private const val RING_FADE_IN_MILLIS = 500
private const val ARC_MILLIS = 3200
private const val TITLE_FADE_IN_MILLIS = 900
private const val STATUS_FADE_MILLIS = 400
private const val STATUS_HOLD_MILLIS = 1100L
private const val CONTENT_FADE_OUT_MILLIS = 600
private const val DUST_FADE_IN_MILLIS = 1800
private const val DUST_FADE_OUT_MILLIS = 2000
private const val DOOR_OPEN_MILLIS = 2400
private const val EMBLEM_TO_TARGET_MILLIS = 2200
private const val OPEN_SETTLE_WAIT_MILLIS = 2450L
private const val LAYOUT_SETTLE_MILLIS = 48L
private const val STAGGER_WINDOW_MILLIS = 6500L
private const val COUNTER_WINDOW_MILLIS = 4200L
private const val DUST_LOOP_MILLIS = 20000
private const val REDUCED_HOLD_MILLIS = 240L

private val GlassEase = CubicBezierEasing(0.65f, 0f, 0.25f, 1f)
private val LockDustWarm = Color(0xFFFFE6B0)

private data class LockDustParticle(
    val x: Float,
    val y: Float,
    val radiusDp: Float,
    val fallCycles: Int,
    val phase: Float,
)

private val LockDustParticles: List<LockDustParticle> = Random(613).let { random ->
    List(46) {
        LockDustParticle(
            x = random.nextFloat(),
            y = random.nextFloat(),
            radiusDp = 3.6f + random.nextFloat() * 5.6f,
            fallCycles = if (random.nextFloat() < 0.65f) 1 else 2,
            phase = random.nextFloat() * (2f * PI.toFloat()),
        )
    }
}

private val EnterStatusLines = listOf(
    "Checking your account…",
    "Loading your factories…",
    "Preparing your workspace…",
)

private val LeaveStatusLines = listOf(
    "Signing you out…",
    "Locking your workspace…",
    "Returning to login…",
)

/**
 * Drives the mirrored `bakery_glass_doors2.html` enter and leave transitions:
 * close both frosted lamp-tinted doors, fly the emblem to the progress ring,
 * cycle the status lines, then part the doors while the emblem settles into
 * its destination. Sign-out uses a re-entrancy guard and one cancellable job
 * that owns both the animation and the existing session teardown. Reduced
 * motion snaps through the same state changes without door/particle motion.
 */
internal class GlassDoorTransitionController(
    private val scope: CoroutineScope,
    val reducedMotion: Boolean,
) {
    var phase by mutableStateOf(GlassDoorPhase.Idle)
        private set
    var title by mutableStateOf("Welcome back")
        private set
    var status by mutableStateOf("")
        private set
    var loginResetKey by mutableStateOf(0)
        private set
    var showSignedInContent by mutableStateOf(true)
        private set
    var hideLoginEmblem by mutableStateOf(false)
        private set
    var hideHeaderEmblem by mutableStateOf(false)
        private set
    var revealToken by mutableStateOf(0)
        private set
    var counterToken by mutableStateOf(0)
        private set
    var emblemToTarget by mutableStateOf(false)
        private set
    var emblemFrom by mutableStateOf<Rect?>(null)
        private set
    var emblemTo by mutableStateOf<Rect?>(null)
        private set

    internal val doorClosed = Animatable(0f)
    internal val arcProgress = Animatable(0f)
    internal val ringAlpha = Animatable(0f)
    internal val titleAlpha = Animatable(0f)
    internal val dustAlpha = Animatable(0f)
    internal val emblemProgress = Animatable(0f)

    private var loginEmblemBounds: Rect? = null
    private var headerEmblemBounds: Rect? = null
    private var job: Job? = null
    private var revealResetJob: Job? = null
    private var counterResetJob: Job? = null
    private var revealSerial = 0
    private var counterSerial = 0

    fun updateLoginEmblemBounds(bounds: Rect) {
        if (bounds.width > 0f && bounds.height > 0f) loginEmblemBounds = bounds
    }

    fun updateHeaderEmblemBounds(bounds: Rect) {
        if (bounds.width > 0f && bounds.height > 0f) headerEmblemBounds = bounds
    }

    fun requestEnter() {
        if (phase != GlassDoorPhase.Idle) return
        job?.cancel()
        revealResetJob?.cancel()
        counterResetJob?.cancel()
        revealToken = 0
        counterToken = 0
        title = "Welcome back"
        status = ""
        hideLoginEmblem = false
        hideHeaderEmblem = false
        emblemToTarget = false

        if (reducedMotion) {
            showSignedInContent = true
            phase = GlassDoorPhase.Idle
            job = scope.launch { resetAnimations() }
            return
        }

        emblemFrom = loginEmblemBounds
        emblemTo = null
        hideLoginEmblem = true
        showSignedInContent = false
        phase = GlassDoorPhase.EnterClosing
        job = scope.launch {
            try {
                runEnter()
            } catch (cancelled: CancellationException) {
                throw cancelled
            }
        }
    }

    fun requestSignOut(signOut: (onComplete: () -> Unit) -> Unit) {
        if (phase != GlassDoorPhase.Idle) return
        job?.cancel()
        revealResetJob?.cancel()
        counterResetJob?.cancel()
        revealToken = 0
        counterToken = 0
        hideLoginEmblem = false
        hideHeaderEmblem = false
        emblemToTarget = false
        emblemTo = null
        showSignedInContent = true

        if (reducedMotion) {
            title = "See you soon"
            status = "Signing you out…"
            phase = GlassDoorPhase.LeaveLoading
            job = scope.launch {
                try {
                    doorClosed.snapTo(1f)
                    arcProgress.snapTo(1f)
                    ringAlpha.snapTo(1f)
                    titleAlpha.snapTo(1f)
                    dustAlpha.snapTo(0f)
                    emblemProgress.snapTo(1f)
                    loginResetKey++
                    val done = CompletableDeferred<Unit>()
                    signOut { done.complete(Unit) }
                    done.await()
                    loginResetKey++
                    delay(REDUCED_HOLD_MILLIS)
                    title = "Welcome back"
                    status = ""
                    resetAnimations()
                    emblemToTarget = false
                    hideLoginEmblem = false
                    hideHeaderEmblem = false
                    phase = GlassDoorPhase.Idle
                } catch (cancelled: CancellationException) {
                    throw cancelled
                }
            }
            return
        }

        title = "See you soon"
        status = ""
        emblemFrom = headerEmblemBounds
        hideHeaderEmblem = true
        phase = GlassDoorPhase.LeaveClosing
        job = scope.launch {
            try {
                runLeave(signOut)
            } catch (cancelled: CancellationException) {
                throw cancelled
            }
        }
    }

    private suspend fun resetAnimations() {
        doorClosed.snapTo(0f)
        arcProgress.snapTo(0f)
        ringAlpha.snapTo(0f)
        titleAlpha.snapTo(0f)
        dustAlpha.snapTo(0f)
        emblemProgress.snapTo(0f)
    }

    private suspend fun runEnter() = coroutineScope {
        resetAnimations()
        val dustIn = launch {
            dustAlpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(DUST_FADE_IN_MILLIS, easing = GlassEase),
            )
        }
        val closeJob = launch {
            doorClosed.animateTo(
                targetValue = 1f,
                animationSpec = tween(DOOR_CLOSE_MILLIS, easing = GlassEase),
            )
        }
        val flyToCenter = launch {
            emblemProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(EMBLEM_TO_CENTER_MILLIS, easing = GlassEase),
            )
        }

        delay(INITIAL_FLIGHT_WAIT_MILLIS)

        phase = GlassDoorPhase.EnterLoading
        val ringIn = launch {
            ringAlpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(RING_FADE_IN_MILLIS, easing = GlassEase),
            )
        }
        val arcJob = launch {
            arcProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(ARC_MILLIS, easing = GlassEase),
            )
        }
        val titleIn = launch {
            titleAlpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(TITLE_FADE_IN_MILLIS, easing = GlassEase),
            )
        }

        for (line in EnterStatusLines) {
            status = line
            delay(STATUS_HOLD_MILLIS)
        }

        closeJob.join()
        flyToCenter.join()
        ringIn.join()
        arcJob.join()
        titleIn.join()
        dustIn.join()

        // Reveal the workspace behind the still-closed doors and let layout
        // report the header emblem's final bounds before the flight back.
        showSignedInContent = true
        hideHeaderEmblem = true
        delay(LAYOUT_SETTLE_MILLIS)

        emblemTo = headerEmblemBounds
        emblemProgress.snapTo(0f)
        emblemToTarget = true
        phase = GlassDoorPhase.EnterOpening

        val staggerToken = ++revealSerial
        revealToken = staggerToken
        revealResetJob?.cancel()
        revealResetJob = scope.launch {
            delay(STAGGER_WINDOW_MILLIS)
            if (revealToken == staggerToken) revealToken = 0
        }

        val ringOut = launch {
            ringAlpha.animateTo(
                targetValue = 0f,
                animationSpec = tween(CONTENT_FADE_OUT_MILLIS, easing = GlassEase),
            )
        }
        val titleOut = launch {
            titleAlpha.animateTo(
                targetValue = 0f,
                animationSpec = tween(CONTENT_FADE_OUT_MILLIS, easing = GlassEase),
            )
        }
        val dustOut = launch {
            dustAlpha.animateTo(
                targetValue = 0f,
                animationSpec = tween(DUST_FADE_OUT_MILLIS, easing = GlassEase),
            )
        }
        val openJob = launch {
            doorClosed.animateTo(
                targetValue = 0f,
                animationSpec = tween(DOOR_OPEN_MILLIS, easing = GlassEase),
            )
        }
        val flyToHeader = launch {
            emblemProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(EMBLEM_TO_TARGET_MILLIS, easing = GlassEase),
            )
        }

        delay(OPEN_SETTLE_WAIT_MILLIS)
        ringOut.join()
        titleOut.join()
        dustOut.join()
        openJob.join()
        flyToHeader.join()
        resetAnimations()
        title = "Welcome back"
        status = ""
        hideHeaderEmblem = false
        hideLoginEmblem = false
        emblemToTarget = false
        phase = GlassDoorPhase.Idle

        val countToken = ++counterSerial
        counterToken = countToken
        counterResetJob?.cancel()
        counterResetJob = scope.launch {
            delay(COUNTER_WINDOW_MILLIS)
            if (counterToken == countToken) counterToken = 0
        }
    }

    private suspend fun runLeave(signOut: (onComplete: () -> Unit) -> Unit) = coroutineScope {
        resetAnimations()
        val dustIn = launch {
            dustAlpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(DUST_FADE_IN_MILLIS, easing = GlassEase),
            )
        }
        val closeJob = launch {
            doorClosed.animateTo(
                targetValue = 1f,
                animationSpec = tween(DOOR_CLOSE_MILLIS, easing = GlassEase),
            )
        }
        val flyToCenter = launch {
            emblemProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(EMBLEM_TO_CENTER_MILLIS, easing = GlassEase),
            )
        }

        delay(INITIAL_FLIGHT_WAIT_MILLIS)

        phase = GlassDoorPhase.LeaveLoading
        val ringIn = launch {
            ringAlpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(RING_FADE_IN_MILLIS, easing = GlassEase),
            )
        }
        val arcJob = launch {
            arcProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(ARC_MILLIS, easing = GlassEase),
            )
        }
        val titleIn = launch {
            titleAlpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(TITLE_FADE_IN_MILLIS, easing = GlassEase),
            )
        }

        // Existing session teardown starts behind the shut doors while the
        // status lines play; wait for it before opening onto the Login room.
        loginResetKey++
        val done = CompletableDeferred<Unit>()
        signOut { done.complete(Unit) }

        for (line in LeaveStatusLines) {
            status = line
            delay(STATUS_HOLD_MILLIS)
        }

        closeJob.join()
        flyToCenter.join()
        ringIn.join()
        arcJob.join()
        titleIn.join()
        dustIn.join()
        done.await()
        // Re-key once more so password, strength meter and transient login UI
        // are guaranteed fresh even if sign-out cleared the state during status.
        loginResetKey++
        delay(LAYOUT_SETTLE_MILLIS)

        emblemTo = loginEmblemBounds
        emblemProgress.snapTo(0f)
        emblemToTarget = true
        hideLoginEmblem = true
        phase = GlassDoorPhase.LeaveOpening

        val ringOut = launch {
            ringAlpha.animateTo(
                targetValue = 0f,
                animationSpec = tween(CONTENT_FADE_OUT_MILLIS, easing = GlassEase),
            )
        }
        val titleOut = launch {
            titleAlpha.animateTo(
                targetValue = 0f,
                animationSpec = tween(CONTENT_FADE_OUT_MILLIS, easing = GlassEase),
            )
        }
        val dustOut = launch {
            dustAlpha.animateTo(
                targetValue = 0f,
                animationSpec = tween(DUST_FADE_OUT_MILLIS, easing = GlassEase),
            )
        }
        val openJob = launch {
            doorClosed.animateTo(
                targetValue = 0f,
                animationSpec = tween(DOOR_OPEN_MILLIS, easing = GlassEase),
            )
        }
        val flyToLogin = launch {
            emblemProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(EMBLEM_TO_TARGET_MILLIS, easing = GlassEase),
            )
        }

        delay(OPEN_SETTLE_WAIT_MILLIS)
        ringOut.join()
        titleOut.join()
        dustOut.join()
        openJob.join()
        flyToLogin.join()
        resetAnimations()
        title = "Welcome back"
        status = ""
        emblemToTarget = false
        hideLoginEmblem = false
        hideHeaderEmblem = false
        phase = GlassDoorPhase.Idle
    }

    fun cancel() {
        // Cancelling the parent job cancels every child Animatable cleanly.
        job?.cancel()
        job = null
        revealResetJob?.cancel()
        counterResetJob?.cancel()
        revealResetJob = null
        counterResetJob = null
    }
}

/**
 * Reads the layout bounds in root pixels without the door-closed workspace
 * scale. The workspace layer scales to 0.9 around the root centre until the
 * glass doors part, so raw [boundsInRoot] would hand the emblem flight a
 * shrunken, centre-shifted 68dp slot instead of the final header target.
 */
internal fun LayoutCoordinates.boundsInRootUnscaled(): Rect {
    val scaled = boundsInRoot()
    val layoutWidth = size.width.toFloat()
    val layoutHeight = size.height.toFloat()
    if (layoutWidth <= 0f || layoutHeight <= 0f || scaled.width <= 0f || scaled.height <= 0f) {
        return scaled
    }
    val scaleX = scaled.width / layoutWidth
    val scaleY = scaled.height / layoutHeight
    if (!scaleX.isFinite() || !scaleY.isFinite() || scaleX <= 0f || scaleY <= 0f) {
        return scaled
    }
    if (kotlin.math.abs(scaleX - 1f) < 0.001f && kotlin.math.abs(scaleY - 1f) < 0.001f) {
        return scaled
    }
    val rootSize = findRootCoordinates().size
    val centerX = rootSize.width / 2f
    val centerY = rootSize.height / 2f
    return Rect(
        left = centerX + (scaled.left - centerX) / scaleX,
        top = centerY + (scaled.top - centerY) / scaleY,
        right = centerX + (scaled.right - centerX) / scaleX,
        bottom = centerY + (scaled.bottom - centerY) / scaleY,
    )
}

private fun lerpRect(start: Rect, end: Rect, fraction: Float): Rect {
    val t = if (fraction.isFinite()) fraction.coerceIn(0f, 1f) else 0f
    fun mix(a: Float, b: Float) = a + (b - a) * t
    return Rect(
        left = mix(start.left, end.left),
        top = mix(start.top, end.top),
        right = mix(start.right, end.right),
        bottom = mix(start.bottom, end.bottom),
    )
}

private fun lockDustStarPath(scale: Float): Path = Path().apply {
    moveTo(0f, -scale)
    quadraticBezierTo(0f, 0f, scale, 0f)
    quadraticBezierTo(0f, 0f, 0f, scale)
    quadraticBezierTo(0f, 0f, -scale, 0f)
    quadraticBezierTo(0f, 0f, 0f, -scale)
    close()
}

// Reusable unit stars: every particle draws these through a transform instead
// of allocating three new Paths per particle on every frame.
private val LockDustStarHalo = lockDustStarPath(1.75f)
private val LockDustStarMid = lockDustStarPath(1.32f)
private val LockDustStarCore = lockDustStarPath(1f)

private fun DrawScope.drawDustStar(
    path: Path,
    x: Float,
    y: Float,
    rotationDegrees: Float,
    radius: Float,
    color: Color,
    alpha: Float,
) {
    withTransform({
        translate(x, y)
        rotate(rotationDegrees, Offset.Zero)
        scale(radius, radius, Offset.Zero)
    }) {
        drawPath(path = path, color = color, alpha = alpha)
    }
}

/**
 * The glass-door transition overlay: two frosted lamp-tinted doors, warm seam
 * glow and 4-point star dust, a progress ring with the lamp emblem flying to
 * the header/login mark, and the serif title with cycled status lines.
 */
@Composable
internal fun GlassDoorLockOverlay(
    accent: Color,
    title: () -> String,
    status: () -> String,
    doorClosed: () -> Float,
    arcProgress: () -> Float,
    ringAlpha: () -> Float,
    titleAlpha: () -> Float,
    dustAlpha: () -> Float,
    emblemProgress: () -> Float,
    emblemToTarget: () -> Boolean,
    emblemFrom: () -> Rect?,
    emblemTo: () -> Rect?,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
) {
    val dustPhase: State<Float> = rememberDesktopPhase(
        durationMillis = DUST_LOOP_MILLIS,
        reducedMotion = reducedMotion,
        maxFps = 30,
    )
    val titleText = title()
    val statusText = status()
    val statusAlpha = remember { Animatable(0f) }
    LaunchedEffect(statusText, reducedMotion) {
        statusAlpha.snapTo(0f)
        if (statusText.isNotEmpty()) {
            if (reducedMotion) {
                statusAlpha.snapTo(0.8f)
            } else {
                statusAlpha.animateTo(
                    targetValue = 0.8f,
                    animationSpec = tween(STATUS_FADE_MILLIS, easing = GlassEase),
                )
            }
        }
    }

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
        val baseEmblemSize = minOf(160.dp, maxWidth * 0.48f, maxHeight * 0.34f)
        val density = LocalDensity.current
        val overlayWidthPx = constraints.maxWidth.toFloat()
        val overlayHeightPx = constraints.maxHeight.toFloat()
        val baseEmblemPx = with(density) { baseEmblemSize.toPx() }
        val centerPoint = Offset(overlayWidthPx / 2f, overlayHeightPx * 0.42f)
        val centerRect = Rect(
            left = centerPoint.x - baseEmblemPx / 2f,
            top = centerPoint.y - baseEmblemPx / 2f,
            right = centerPoint.x + baseEmblemPx / 2f,
            bottom = centerPoint.y + baseEmblemPx / 2f,
        )
        val fallbackSourceSize = with(density) { 140.dp.toPx() }
        val fallbackTargetSize = with(density) { 68.dp.toPx() }
        val fallbackSourceCenter = Offset(overlayWidthPx * 0.70f, overlayHeightPx * 0.17f)
        val fallbackTargetCenter = Offset(
            overlayWidthPx * 0.22f,
            with(density) { 56.dp.toPx() },
        )
        val fallbackSource = Rect(
            left = fallbackSourceCenter.x - fallbackSourceSize / 2f,
            top = fallbackSourceCenter.y - fallbackSourceSize / 2f,
            right = fallbackSourceCenter.x + fallbackSourceSize / 2f,
            bottom = fallbackSourceCenter.y + fallbackSourceSize / 2f,
        )
        val fallbackTarget = Rect(
            left = fallbackTargetCenter.x - fallbackTargetSize / 2f,
            top = fallbackTargetCenter.y - fallbackTargetSize / 2f,
            right = fallbackTargetCenter.x + fallbackTargetSize / 2f,
            bottom = fallbackTargetCenter.y + fallbackTargetSize / 2f,
        )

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
            accent = accent,
            dustPhase = dustPhase,
            dustAlpha = dustAlpha,
            reducedMotion = reducedMotion,
            modifier = Modifier.matchParentSize(),
        )

        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = ringTop)
                .size(ringSize)
                .graphicsLayer {
                    val alpha = ringAlpha().takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
                    this.alpha = alpha
                    val scale = 0.92f + 0.08f * alpha
                    scaleX = scale
                    scaleY = scale
                },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .drawWithCache {
                        val stroke = 2.5.dp.toPx()
                        val radius = size.minDimension * 0.47f
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val topLeft = Offset(center.x - radius, center.y - radius)
                        val arcSize = Size(radius * 2f, radius * 2f)
                        val trackStyle = Stroke(width = stroke)
                        val glowStyle = Stroke(width = stroke * 4.2f, cap = StrokeCap.Round)
                        val midStyle = Stroke(width = stroke * 2.1f, cap = StrokeCap.Round)
                        val coreStyle = Stroke(width = stroke, cap = StrokeCap.Round)
                        onDrawBehind {
                            drawCircle(
                                color = Color.White,
                                alpha = 0.13f,
                                radius = radius,
                                center = center,
                                style = trackStyle,
                            )
                            val progress = arcProgress().takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
                            if (progress > 0.001f) {
                                val sweep = 360f * progress
                                drawArc(
                                    color = accent,
                                    alpha = 0.22f,
                                    startAngle = -90f,
                                    sweepAngle = sweep,
                                    useCenter = false,
                                    topLeft = topLeft,
                                    size = arcSize,
                                    style = glowStyle,
                                )
                                drawArc(
                                    color = accent,
                                    alpha = 0.36f,
                                    startAngle = -90f,
                                    sweepAngle = sweep,
                                    useCenter = false,
                                    topLeft = topLeft,
                                    size = arcSize,
                                    style = midStyle,
                                )
                                drawArc(
                                    color = accent,
                                    startAngle = -90f,
                                    sweepAngle = sweep,
                                    useCenter = false,
                                    topLeft = topLeft,
                                    size = arcSize,
                                    style = coreStyle,
                                )
                            }
                        }
                    },
            )
            if (reducedMotion) {
                WhitelightLampEmblem(
                    accent = accent,
                    lit = true,
                    reveal = 1f,
                    modifier = Modifier.size(ringSize * 0.58f),
                )
            }
        }

        if (!reducedMotion) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .size(baseEmblemSize)
                    .graphicsLayer {
                        val progress = emblemProgress()
                            .takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
                        val origin = emblemFrom() ?: fallbackSource
                        val target = emblemTo() ?: fallbackTarget
                        val rect = if (emblemToTarget()) {
                            lerpRect(centerRect, target, progress)
                        } else {
                            lerpRect(origin, centerRect, progress)
                        }
                        val ownWidth = size.width.coerceAtLeast(1f)
                        val ownHeight = size.height.coerceAtLeast(1f)
                        val scale = (rect.width / ownWidth).coerceIn(0.05f, 4f)
                        scaleX = scale
                        scaleY = scale
                        translationX = rect.left + rect.width / 2f - ownWidth / 2f
                        translationY = rect.top + rect.height / 2f - ownHeight / 2f
                    },
            ) {
                WhitelightLampEmblem(
                    accent = accent,
                    lit = true,
                    reveal = 1f,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = textTop, start = 24.dp, end = 24.dp)
                .fillMaxWidth()
                .graphicsLayer {
                    val alpha = titleAlpha().takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
                    this.alpha = alpha
                    translationY = (1f - alpha) * 24.dp.toPx()
                },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = titleText,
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
                text = statusText,
                color = Color.White,
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 13.sp,
                    letterSpacing = 1.sp,
                ),
                modifier = Modifier.graphicsLayer {
                    alpha = statusAlpha.value.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
                },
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
            .drawWithCache {
                val width = size.width
                val height = size.height
                if (!width.isFinite() || !height.isFinite() || width <= 0f || height <= 0f) {
                    onDrawBehind { }
                } else {
                    val top = lerp(accent, Color(0xFF0B0E16), 0.66f)
                    val mid = Color(0xFF07090E).copy(alpha = 0.95f)
                    val bottom = lerp(accent, Color(0xFF07090E), 0.78f)
                    val startX = if (leftDoor) 0f else width
                    val endX = if (leftDoor) width else 0f
                    val doorBrush = Brush.linearGradient(
                        colors = listOf(top, mid, bottom),
                        start = Offset(startX, 0f),
                        end = Offset(endX, height),
                    )

                    // inset 0 0 40px #ffffff14: frosted inner rim and warm seam glow.
                    val rim = 40.dp.toPx().coerceAtMost(minOf(width, height) * 0.6f)
                    val seamX = if (leftDoor) width else 0f
                    val inward = if (leftDoor) -1f else 1f
                    val rimBrush = Brush.linearGradient(
                        colors = listOf(
                            accent.copy(alpha = 0.24f),
                            Color(0xFFF4E4C4).copy(alpha = 0.08f),
                            Color.Transparent,
                        ),
                        start = Offset(seamX, 0f),
                        end = Offset(seamX + inward * rim, 0f),
                    )
                    val sheenBrush = Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.06f),
                            Color.Transparent,
                            Color.White.copy(alpha = 0.04f),
                        ),
                        start = Offset(0f, 0f),
                        end = Offset(0f, height),
                    )
                    val seamStroke = 1.dp.toPx()
                    val lineX = if (leftDoor) width - seamStroke / 2f else seamStroke / 2f
                    val lineStart = Offset(lineX, 0f)
                    val lineEnd = Offset(lineX, height)
                    val seamGlowColor = accent.copy(alpha = 0.20f)
                    val seamColor = lerp(accent, LockDustWarm, 0.35f).copy(alpha = 0.86f)
                    val rimStyle = Stroke(width = seamStroke)
                    onDrawBehind {
                        drawRect(brush = doorBrush)
                        drawRect(brush = rimBrush)
                        drawRect(brush = sheenBrush)
                        drawLine(
                            color = seamGlowColor,
                            start = lineStart,
                            end = lineEnd,
                            strokeWidth = seamStroke * 5f,
                        )
                        drawLine(
                            color = seamColor,
                            start = lineStart,
                            end = lineEnd,
                            strokeWidth = seamStroke,
                        )
                        drawRect(
                            color = Color.White,
                            alpha = 0.05f,
                            style = rimStyle,
                        )
                    }
                }
            },
    )
}

@Composable
private fun LockDust(
    accent: Color,
    dustPhase: State<Float>,
    dustAlpha: () -> Float,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier) {
        val visibility = dustAlpha().takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
        if (visibility <= 0.001f) return@Canvas
        val width = size.width
        val height = size.height
        if (!width.isFinite() || !height.isFinite() || width <= 0f || height <= 0f) {
            return@Canvas
        }
        val unit = 1.dp.toPx().takeIf { it.isFinite() && it > 0f } ?: 1f
        val raw = if (reducedMotion) {
            0f
        } else {
            dustPhase.value.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
        }
        val twoPi = 2f * PI.toFloat()
        LockDustParticles.forEach { particle ->
            val pulse = 0.55f + 0.45f * sin(raw * twoPi * 22f + particle.phase)
            val radius = particle.radiusDp * unit * (0.6f + 0.6f * pulse)
            val x = particle.x * width +
                if (reducedMotion) 0f else sin(raw * twoPi * 4f + particle.phase) * 14f * unit
            val yFraction = if (reducedMotion) {
                particle.y
            } else {
                val shifted = particle.y - raw * particle.fallCycles
                ((shifted % 1f) + 1f) % 1f
            }
            val y = yFraction * height
            if (!x.isFinite() || !y.isFinite() || !radius.isFinite() || radius <= 0f) return@forEach
            val brightness = (0.45f + 0.55f * pulse).coerceIn(0f, 1f)
            val alpha = (visibility * brightness).coerceIn(0f, 1f)
            val angleDegrees = if (reducedMotion) {
                0f
            } else {
                (raw * twoPi * 2f + particle.phase) * (180f / PI.toFloat())
            }
            // Layered accent halos approximate the reference accent/white
            // drop shadows around each 4-point star.
            drawDustStar(
                path = LockDustStarHalo,
                x = x,
                y = y,
                rotationDegrees = angleDegrees,
                radius = radius,
                color = accent,
                alpha = (alpha * 0.10f).coerceIn(0f, 1f),
            )
            drawDustStar(
                path = LockDustStarMid,
                x = x,
                y = y,
                rotationDegrees = angleDegrees,
                radius = radius,
                color = accent,
                alpha = (alpha * 0.20f).coerceIn(0f, 1f),
            )
            drawDustStar(
                path = LockDustStarCore,
                x = x,
                y = y,
                rotationDegrees = angleDegrees,
                radius = radius,
                color = Color.White,
                alpha = alpha,
            )
        }
    }
}
