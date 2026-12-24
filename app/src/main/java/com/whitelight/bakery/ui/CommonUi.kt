package com.whitelight.bakery.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardColors
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CardElevation
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.whitelight.bakery.shared.DecimalInput
import com.whitelight.bakery.theme.Border
import com.whitelight.bakery.theme.BrandAccent
import com.whitelight.bakery.theme.BrandPrimary
import com.whitelight.bakery.theme.Golden
import com.whitelight.bakery.theme.GoldenDark
import com.whitelight.bakery.theme.White
import com.whitelight.bakery.theme.Highlight
import com.whitelight.bakery.theme.LightBlue
import com.whitelight.bakery.theme.Success
import com.whitelight.bakery.theme.SuccessContainer
import com.whitelight.bakery.ui.lamp.rememberReducedMotion
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Tones shared by badges and banners across every screen. */
enum class StatusTone { NEUTRAL, INFO, POSITIVE, WARNING, DANGER }

/**
 * Standard card: lamp-reactive vivid container, crisp border, rounded corners
 * and soft elevation everywhere. Explicit call-site [colors] still win.
 */
@Composable
fun SurfaceCard(
    modifier: Modifier = Modifier,
    colors: CardColors = CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ),
    elevation: CardElevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = modifier,
        colors = colors,
        elevation = elevation,
        shape = RoundedCornerShape(16.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        content = content,
    )
}

/**
 * Form card that flows into the single page scroll container. Keeping the form
 * in the page scroll avoids a second nested scrollbar on phones and desktop.
 */
@Composable
fun BakeryFormCard(
    modifier: Modifier = Modifier,
    colors: CardColors = CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ),
    content: @Composable ColumnScope.() -> Unit,
) {
    SurfaceCard(
        modifier = modifier,
        colors = colors,
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            content()
        }
    }
}

/** Uppercase eyebrow + title + subtitle, wrapping gracefully on narrow screens. */
@Composable
fun PageHeader(
    eyebrow: String,
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    BoxWithConstraints(modifier = modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        val compact = maxWidth < 600.dp
        @Composable
        fun HeadingText() {
            Text(
                text = eyebrow.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.secondary,
            )
            Text(
                text = title,
                style = if (compact) MaterialTheme.typography.headlineSmall
                else MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (compact) {
            Column {
                HeadingText()
                if (action != null) {
                    Spacer(Modifier.height(10.dp))
                    action()
                }
            }
        } else {
            Row(verticalAlignment = Alignment.Bottom) {
                Column(modifier = Modifier.weight(1f)) { HeadingText() }
                if (action != null) action()
            }
        }
    }
}

/** Section label with a brand dot and a hairline rule so long lists scan easily. */
@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth().padding(top = 12.dp, bottom = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = text.uppercase(),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
        Spacer(Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(MaterialTheme.colorScheme.outlineVariant),
        )
    }
}

/**
 * Highlighted metric card used by dashboards and summary rows. The container
 * tint stays reactive to the active lamp shade via `primaryContainer`.
 * [valueMaxLines] lets identity cards keep an email address on one line with
 * an ellipsis instead of wrapping mid-domain.
 */
@Composable
fun InfoCard(
    title: String,
    value: String,
    subtitle: String? = null,
    valueMaxLines: Int = Int.MAX_VALUE,
) {
    val singleLineValue = valueMaxLines == 1
    val content = MaterialTheme.colorScheme.onPrimaryContainer
    SurfaceCard(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = content,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .background(
                    Brush.horizontalGradient(
                        listOf(content, MaterialTheme.colorScheme.primary),
                    ),
                ),
        )
        Column(modifier = Modifier.padding(16.dp)) {
            Text(text = title, style = MaterialTheme.typography.labelLarge, color = content)
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall,
                color = content,
                maxLines = if (valueMaxLines < 1) 1 else valueMaxLines,
                softWrap = !singleLineValue,
                overflow = if (singleLineValue) TextOverflow.Ellipsis else TextOverflow.Clip,
                modifier = Modifier.padding(top = 4.dp),
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = content.copy(alpha = 0.78f),
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

/** Compact semantic badge for statuses such as Approved, Draft or Blocked. */
@Composable
fun StatusPill(text: String, tone: StatusTone = StatusTone.NEUTRAL) {
    val (container, content) = when (tone) {
        StatusTone.POSITIVE -> com.whitelight.bakery.theme.SuccessContainer to com.whitelight.bakery.theme.Success
        StatusTone.WARNING -> com.whitelight.bakery.theme.WarningContainer to com.whitelight.bakery.theme.Warning
        StatusTone.DANGER -> com.whitelight.bakery.theme.DangerContainer to com.whitelight.bakery.theme.Danger
        StatusTone.INFO -> MaterialTheme.colorScheme.primary to
            MaterialTheme.colorScheme.onPrimary
        StatusTone.NEUTRAL -> MaterialTheme.colorScheme.secondaryContainer to
            MaterialTheme.colorScheme.onSecondaryContainer
    }
    Surface(
        color = container,
        contentColor = content,
        shape = RoundedCornerShape(50),
        shadowElevation = 2.dp,
        border = BorderStroke(1.dp, content.copy(alpha = 0.42f)),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

/** Inline error card with a clear label and dismiss action. */
@Composable
fun ErrorBanner(message: String?, onDismiss: (() -> Unit)? = null) {
    if (message == null) return
    SurfaceCard(
        colors = CardDefaults.cardColors(
            containerColor = com.whitelight.bakery.theme.DangerContainer,
            contentColor = com.whitelight.bakery.theme.Danger,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatusPill("Error", StatusTone.DANGER)
            Spacer(Modifier.width(10.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            if (onDismiss != null) {
                TextButton(onClick = onDismiss) { Text("Dismiss") }
            }
        }
    }
}

/** Inline success card shown immediately after a create/save RPC succeeds. */
@Composable
fun SuccessBanner(message: String?, onDismiss: (() -> Unit)? = null) {
    if (message == null) return
    SurfaceCard(
        colors = CardDefaults.cardColors(
            containerColor = SuccessContainer,
            contentColor = Success,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatusPill("Success", StatusTone.POSITIVE)
            Spacer(Modifier.width(10.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            if (onDismiss != null) {
                TextButton(onClick = onDismiss) { Text("Dismiss") }
            }
        }
    }
}

/** Intentional empty state instead of blank space or a lonely line of text. */
@Composable
fun EmptyState(text: String) {
    val content = MaterialTheme.colorScheme.onPrimaryContainer
    SurfaceCard(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = content,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            EmptyStateIllustration()
            Spacer(Modifier.height(12.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = content,
            )
        }
    }
}

/** Small tray-and-spark illustration used instead of a dot in empty states. */
@Composable
private fun EmptyStateIllustration() {
    val soft = MaterialTheme.colorScheme.secondaryContainer
    val accent = MaterialTheme.colorScheme.primary
    Canvas(modifier = Modifier.size(64.dp)) {
        val s = size.minDimension
        drawCircle(color = soft, radius = s * 0.48f)
        drawRoundRect(
            color = accent,
            topLeft = Offset(s * 0.22f, s * 0.34f),
            size = Size(s * 0.56f, s * 0.34f),
            cornerRadius = CornerRadius(s * 0.06f, s * 0.06f),
            style = Stroke(width = s * 0.045f),
        )
        drawLine(
            color = accent,
            start = Offset(s * 0.30f, s * 0.26f),
            end = Offset(s * 0.70f, s * 0.26f),
            strokeWidth = s * 0.05f,
        )
        drawCircle(
            color = accent,
            radius = s * 0.055f,
            center = Offset(s * 0.50f, s * 0.51f),
        )
    }
}

/**
 * Horizontally scrollable neumorphic segmented tabs synced to the lamp
 * palette. The recessed pill track uses the shade foreground/outline tokens;
 * each segment is a safe [BakeryButton] with dual soft shadows and spring
 * press-sink. The selected segment lifts onto the exact `--bg` surface with a
 * crisp accent dot + rim and bold `--d` ink, while idle segments stay
 * translucent and readable.
 */
@Composable
fun SubTabRow(
    selectedTabIndex: Int,
    tabs: List<String>,
    onSelect: (Int) -> Unit,
    compact: Boolean = false,
) {
    if (compact) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            if (maxWidth <= 640.dp) {
                CompactSubTabRow(
                    selectedTabIndex = selectedTabIndex,
                    tabs = tabs,
                    onSelect = onSelect,
                )
            } else {
                ScrollableSubTabRow(
                    selectedTabIndex = selectedTabIndex,
                    tabs = tabs,
                    onSelect = onSelect,
                )
            }
        }
    } else {
        ScrollableSubTabRow(
            selectedTabIndex = selectedTabIndex,
            tabs = tabs,
            onSelect = onSelect,
        )
    }
}

@Composable
private fun ScrollableSubTabRow(
    selectedTabIndex: Int,
    tabs: List<String>,
    onSelect: (Int) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val trackFill = scheme.secondaryContainer.copy(alpha = 0.58f)
    val trackRim = scheme.onBackground.copy(alpha = 0.14f)
    val selectedFill = scheme.background
    val selectedInk = scheme.onBackground
    val selectedDot = scheme.primary
    val idleFill = scheme.background.copy(alpha = 0.56f)
    val idleInk = scheme.onBackground.copy(alpha = 0.80f)
    val trackShape = RoundedCornerShape(30.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .clip(trackShape)
            .background(trackFill)
            .border(1.dp, trackRim, trackShape),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            tabs.forEachIndexed { index, title ->
                val selected = selectedTabIndex == index
                BakeryButton(
                    onClick = { onSelect(index) },
                    shape = RoundedCornerShape(20.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 9.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (selected) selectedFill else idleFill,
                        contentColor = if (selected) selectedInk else idleInk,
                        disabledContainerColor = idleFill.copy(alpha = 0.4f),
                        disabledContentColor = idleInk.copy(alpha = 0.5f),
                    ),
                    lightShadow = Color.White.copy(alpha = if (selected) 0.92f else 0.58f),
                    darkShadow = Color.Black.copy(alpha = if (selected) 0.32f else 0.18f),
                    focusRingColor = selectedDot,
                    rimColor = if (selected) selectedDot.copy(alpha = 0.52f) else selectedInk.copy(alpha = 0.14f),
                    sheen = false,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        if (selected) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(selectedDot),
                            )
                        }
                        Text(
                            text = title,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Sales keeps all five segments fully inside the rail on narrow phones
 * instead of clipping a trailing pill at the scroll viewport edge. Each
 * segment is weighted to its label so the row fits Tecno Pova widths without
 * losing the selected dot, rim or focus ring inside the rounded rail clip.
 */
@Composable
private fun CompactSubTabRow(
    selectedTabIndex: Int,
    tabs: List<String>,
    onSelect: (Int) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val trackFill = scheme.secondaryContainer.copy(alpha = 0.58f)
    val trackRim = scheme.onBackground.copy(alpha = 0.14f)
    val selectedFill = scheme.background
    val selectedInk = scheme.onBackground
    val selectedDot = scheme.primary
    val idleFill = scheme.background.copy(alpha = 0.56f)
    val idleInk = scheme.onBackground.copy(alpha = 0.80f)
    val trackShape = RoundedCornerShape(30.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 6.dp)
            .clip(trackShape)
            .background(trackFill)
            .border(1.dp, trackRim, trackShape),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabs.forEachIndexed { index, title ->
                val selected = selectedTabIndex == index
                BakeryButton(
                    onClick = { onSelect(index) },
                    modifier = Modifier.weight(
                        when (title) {
                            "Customers" -> 1.26f
                            "Orders" -> 0.90f
                            "Payments" -> 1.00f
                            "Deliveries" -> 1.00f
                            "Top Distributors" -> 1.54f
                            else -> 1.00f
                        },
                    ),
                    shape = RoundedCornerShape(18.dp),
                    contentPadding = PaddingValues(horizontal = 2.dp, vertical = 7.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (selected) selectedFill else idleFill,
                        contentColor = if (selected) selectedInk else idleInk,
                        disabledContainerColor = idleFill.copy(alpha = 0.4f),
                        disabledContentColor = idleInk.copy(alpha = 0.5f),
                    ),
                    lightShadow = Color.White.copy(alpha = if (selected) 0.92f else 0.58f),
                    darkShadow = Color.Black.copy(alpha = if (selected) 0.32f else 0.18f),
                    focusRingColor = selectedDot,
                    rimColor = if (selected) selectedDot.copy(alpha = 0.52f) else selectedInk.copy(alpha = 0.14f),
                    sheen = false,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        if (selected) {
                            Box(
                                modifier = Modifier
                                    .size(4.dp)
                                    .clip(CircleShape)
                                    .background(selectedDot),
                            )
                            Spacer(Modifier.width(3.dp))
                        }
                        Text(
                            text = title,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                                letterSpacing = 0.sp,
                            ),
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/** Keeps leading zeroes and a single decimal point while the user types. */
internal fun numericInput(raw: String): String = DecimalInput.sanitize(raw)

/** Numeric text field with a decimal keyboard and clean Done-key focus handling. */
@Composable
fun DecimalTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val focusManager = LocalFocusManager.current
    OutlinedTextField(
        value = value,
        onValueChange = { onValueChange(DecimalInput.sanitize(it)) },
        label = { Text(label) },
        singleLine = true,
        enabled = enabled,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Decimal,
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
        modifier = modifier,
    )
}

/** Consistent loading state used while scoped data is being fetched. */
@Composable
fun LoadingState(message: String = "Loading bakery data...") {
    SurfaceCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}

/** Human-readable message shown when a picker has no rows to display. */
internal fun pickerEmptyMessage(label: String): String {
    val name = label.trim().lowercase()
    val plural = if (name == "factory") "factories" else "${name}s"
    return "No $plural available yet"
}


/**
 * Page chrome (factory scope, destination title, tab pills) supplied by the
 * shell or a tab host. The root scroll container renders it as its first item
 * so only the company header stays pinned while everything else scrolls.
 */
internal val LocalPageHeader = compositionLocalOf<(@Composable () -> Unit)?> { null }

/** Visible vertical scrollbar drawn from core Compose primitives. */
@Composable
internal fun VerticalScrollIndicator(
    progress: Float,
    viewportPx: Float,
    maxScrollPx: Int,
    modifier: Modifier = Modifier,
    onScrollToFraction: ((Float) -> Unit)? = null,
) {
    val density = LocalDensity.current
    // A tall form above the list can leave a viewport smaller than the minimum thumb.
    // Never coerce with an inverted range (min > max) or an infinite/NaN viewport.
    val safeViewportPx = viewportPx.takeIf { it.isFinite() && it > 0f } ?: 1f
    val maxThumbPx = minOf(32f, safeViewportPx)
    val thumbPx = (safeViewportPx * safeViewportPx /
        (safeViewportPx + maxScrollPx.coerceAtLeast(0)))
        .takeIf { it.isFinite() }
        ?.coerceIn(1f, maxThumbPx)
        ?: maxThumbPx
    // The indicator box hugs the far right edge; TopEnd keeps the thumb flush
    // against it instead of centring it with a gap. The 12dp track stays inside
    // the standard page padding so it never sits over text or numbers.
    val safeProgress = if (progress.isFinite()) progress.coerceIn(0f, 1f) else 0f
    Box(
        modifier = modifier
            .width(12.dp)
            .then(
                if (onScrollToFraction != null) {
                    Modifier.pointerInput(onScrollToFraction) {
                        detectVerticalDragGestures(
                            onDragStart = { offset ->
                                onScrollToFraction(
                                    (offset.y / size.height.coerceAtLeast(1))
                                        .coerceIn(0f, 1f),
                                )
                            },
                            onVerticalDrag = { change, _ ->
                                onScrollToFraction(
                                    (change.position.y / size.height.coerceAtLeast(1))
                                        .coerceIn(0f, 1f),
                                )
                                change.consume()
                            },
                        )
                    }
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.TopEnd,
    ) {
        Box(
            modifier = Modifier
                .graphicsLayer {
                    val offset = (safeViewportPx - thumbPx) * safeProgress
                    translationY = if (offset.isFinite()) offset else 0f
                }
                .width(6.dp)
                .height(with(density) { thumbPx.toDp() })
                .background(
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.30f),
                    RoundedCornerShape(3.dp),
                ),
        )
    }
}

/** Scrollable list with a visible vertical scrollbar. */
@Composable
fun BakeryLazyColumn(
    modifier: Modifier = Modifier,
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    content: LazyListScope.() -> Unit,
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val pageHeader = LocalPageHeader.current
    // Caller padding is applied to the content only, leaving the indicator
    // aligned with the true right edge of the screen.
    BoxWithConstraints(modifier = Modifier.fillMaxSize().imePadding()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().then(modifier),
            state = listState,
            verticalArrangement = verticalArrangement,
            horizontalAlignment = horizontalAlignment,
            contentPadding = PaddingValues(bottom = 128.dp),
        ) {
            if (pageHeader != null) {
                item(key = "__page_header__") {
                    pageHeader()
                    Spacer(Modifier.height(4.dp))
                }
            }
            content()
        }
        val density = LocalDensity.current
        val viewportPx = with(density) { maxHeight.toPx() }
        val info = listState.layoutInfo
        val progress = if (info.totalItemsCount > 1) {
            (info.visibleItemsInfo.firstOrNull()?.index ?: 0).toFloat() / (info.totalItemsCount - 1)
        } else 0f
        VerticalScrollIndicator(
            progress = progress,
            viewportPx = viewportPx,
            maxScrollPx = (info.totalItemsCount - info.visibleItemsInfo.size).coerceAtLeast(0),
            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
            onScrollToFraction = { fraction ->
                val total = listState.layoutInfo.totalItemsCount
                if (total > 0) {
                    val target = (fraction.coerceIn(0f, 1f) * (total - 1))
                        .roundToInt()
                        .coerceIn(0, total - 1)
                    scope.launch { listState.scrollToItem(target) }
                }
            },
        )
    }
}

/** Scrollable column with a visible vertical scrollbar. */
@Composable
fun BakeryScrollableColumn(
    modifier: Modifier = Modifier,
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()
    val pageHeader = LocalPageHeader.current
    // Caller padding is applied to the content only, leaving the indicator
    // aligned with the true right edge of the screen.
    BoxWithConstraints(modifier = Modifier.fillMaxSize().imePadding()) {
        Column(
            modifier = Modifier.fillMaxSize().then(modifier).verticalScroll(scrollState),
            verticalArrangement = verticalArrangement,
            horizontalAlignment = horizontalAlignment,
        ) {
            if (pageHeader != null) {
                pageHeader()
                Spacer(Modifier.height(8.dp))
            }
            content()
            // Extra space keeps the last field/button above the keyboard and bottom bar.
            Spacer(Modifier.height(128.dp))
        }
        val density = LocalDensity.current
        val viewportPx = with(density) { maxHeight.toPx() }
        val progress = if (scrollState.maxValue > 0) {
            scrollState.value.toFloat() / scrollState.maxValue
        } else 0f
        VerticalScrollIndicator(
            progress = progress,
            viewportPx = viewportPx,
            maxScrollPx = scrollState.maxValue,
            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
            onScrollToFraction = { fraction ->
                scope.launch {
                    scrollState.scrollTo(
                        (fraction.coerceIn(0f, 1f) * scrollState.maxValue).roundToInt(),
                    )
                }
            },
        )
    }
}

/** Compact dropdown reused by forms across the app. */
@Composable
fun PickerMenu(
    label: String,
    options: List<Pair<String, String>>,
    selectedId: String?,
    onSelect: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val labelText = options.firstOrNull { it.first == selectedId }?.second ?: "Select $label"
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(4.dp))
        Box(modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = { expanded = true },
                modifier = Modifier.fillMaxWidth().height(48.dp),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = MaterialTheme.colorScheme.secondary,
                ),
            ) {
                Text(labelText, maxLines = 1)
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                modifier = Modifier.fillMaxWidth(),
                properties = PopupProperties(focusable = false),
            ) {
                if (options.isEmpty()) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = pickerEmptyMessage(label),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                        enabled = false,
                        onClick = {},
                    )
                } else {
                    options.forEach { (id, text) ->
                        DropdownMenuItem(
                            text = { Text(text) },
                            onClick = {
                                onSelect(id)
                                expanded = false
                            },
                        )
                    }
                }
            }
        }
    }
}

/** Responsive row of metric cards: one column on phones, equal columns when wide. */
@Composable
fun ResponsiveCardRow(
    modifier: Modifier = Modifier,
    minCardWidth: Dp = 260.dp,
    cards: List<@Composable () -> Unit>,
) {
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        if (maxWidth >= minCardWidth * 2 + 16.dp) {
            Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)) {
                cards.forEach { card ->
                    Box(modifier = Modifier.weight(1f)) { card() }
                }
            }
        } else {
            Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)) {
                cards.forEach { card -> card() }
            }
        }
    }
}

fun money(value: Double): String {
    val format = NumberFormat.getNumberInstance(Locale.US)
    format.minimumFractionDigits = 2
    format.maximumFractionDigits = 2
    return format.format(value)
}

private val StaggerEase = CubicBezierEasing(0.65f, 0f, 0.25f, 1f)

/**
 * `bakery_glass_doors2.html` workspace reveal: opacity 0->1,
 * translateY 70px->0 and scale .92->1 over 1100ms, delayed 900+n*220ms.
 * Reduced motion and the inactive token render content directly.
 */
@Composable
fun StaggeredReveal(
    index: Int,
    trigger: Int,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val reducedMotion = rememberReducedMotion()
    if (reducedMotion || trigger <= 0) {
        Box(modifier = modifier) { content() }
    } else {
        StaggeredRevealContent(index = index, trigger = trigger, modifier = modifier, content = content)
    }
}

@Composable
private fun StaggeredRevealContent(
    index: Int,
    trigger: Int,
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(trigger, index) {
        progress.snapTo(0f)
        delay(900L + index.coerceAtLeast(0) * 220L)
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 1100, easing = StaggerEase),
        )
    }
    Box(modifier = modifier.graphicsLayer {
        val value = progress.value.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
        alpha = value
        translationY = (1f - value) * 70.dp.toPx()
        val scale = 0.92f + 0.08f * value
        scaleX = scale
        scaleY = scale
    }) {
        content()
    }
}

/** Numeric counter ticking at the reference 140ms cadence after the enter reveal. */
@Composable
fun rememberAnimatedCount(target: Int, trigger: Int): Int {
    val reducedMotion = rememberReducedMotion()
    return if (reducedMotion || trigger <= 0) {
        target
    } else {
        AnimatedCountValue(target = target, trigger = trigger)
    }
}

@Composable
private fun AnimatedCountValue(target: Int, trigger: Int): Int {
    var value by remember(target, trigger) { mutableStateOf(0) }
    LaunchedEffect(target, trigger) {
        value = 0
        if (target > 0) {
            val ticks = minOf(target, 24)
            for (tick in 1..ticks) {
                delay(140L)
                value = if (target <= 24) tick else ((target.toLong() * tick) / ticks).toInt()
            }
            value = target
        }
    }
    return value
}
