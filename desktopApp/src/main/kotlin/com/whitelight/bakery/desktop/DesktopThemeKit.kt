package com.whitelight.bakery.desktop

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollbarStyle
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.text.KeyboardOptions
import com.whitelight.bakery.shared.DecimalInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.whitelight.bakery.desktop.lamp.rememberReducedMotion
import kotlinx.coroutines.delay

/** Desktop status tones; mirrors the Android app vocabulary. */
enum class DesktopStatusTone { NEUTRAL, INFO, POSITIVE, WARNING, DANGER }

/**
 * Tab pills and similar page chrome supplied by a host. The root scroll
 * container renders it as its first item so only the window header stays fixed.
 */
internal val LocalDesktopPageHeader = compositionLocalOf<(@Composable () -> Unit)?> { null }

/** Horizontal breathing room applied inside the page scroll, not around its scrollbar. */
internal val LocalDesktopContentInsets = compositionLocalOf { 0.dp }

private val DesktopBlueScrollbarStyle = ScrollbarStyle(
    minimalHeight = 36.dp,
    thickness = 10.dp,
    shape = RoundedCornerShape(5.dp),
    hoverDurationMillis = 250,
    unhoverColor = DesktopPrimary.copy(alpha = 0.30f),
    hoverColor = DesktopPrimary.copy(alpha = 0.58f),
)

/**
 * Standard desktop card: lamp-reactive vivid container, crisp border, rounded
 * corners and soft elevation. Explicit call-site [colors] still win.
 */
@Composable
fun DesktopSurfaceCard(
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

/** Page header that uses the extra desktop width for a right-aligned action slot. */
@Composable
fun DesktopPageHeader(
    eyebrow: String,
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    BoxWithConstraints(modifier = modifier.fillMaxWidth().padding(bottom = 16.dp)) {
        val compact = maxWidth < 720.dp
        if (compact) {
            // Reflow page actions under the title instead of squeezing the title
            // into a one-character-wide column on a narrow or minimized window.
            Column(Modifier.fillMaxWidth()) {
                DesktopPageHeaderText(
                    eyebrow = eyebrow,
                    title = title,
                    subtitle = subtitle,
                    compact = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (action != null) {
                    Spacer(Modifier.height(8.dp))
                    Box(Modifier.fillMaxWidth()) { action() }
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
            ) {
                DesktopPageHeaderText(
                    eyebrow = eyebrow,
                    title = title,
                    subtitle = subtitle,
                    compact = false,
                    modifier = Modifier.weight(1f),
                )
                if (action != null) action()
            }
        }
    }
}

@Composable
private fun DesktopPageHeaderText(
    eyebrow: String,
    title: String,
    subtitle: String?,
    compact: Boolean,
    modifier: Modifier,
) {
    Column(modifier = modifier) {
        Text(
            text = eyebrow.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.secondary,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = title,
            style = if (compact) {
                MaterialTheme.typography.headlineMedium
            } else {
                MaterialTheme.typography.headlineLarge
            },
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
        if (subtitle != null) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun DesktopSectionTitle(text: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
            Spacer(Modifier.width(8.dp))
            Text(
                text.uppercase(),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
        Spacer(Modifier.height(6.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.outlineVariant))
    }
}

/** Highlighted metric card with a brand-coloured top rule. */
@Composable
fun DesktopInfoCard(
    title: String,
    value: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
) {
    val content = MaterialTheme.colorScheme.onPrimaryContainer
    DesktopSurfaceCard(
        modifier = modifier,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = content,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(4.dp)
                .background(
                    Brush.horizontalGradient(
                        listOf(content, MaterialTheme.colorScheme.primary),
                    ),
                ),
        )
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge, color = content)
            Text(
                value,
                style = MaterialTheme.typography.headlineSmall,
                color = content,
                modifier = Modifier.padding(top = 4.dp),
            )
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = content.copy(alpha = 0.78f),
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

@Composable
fun DesktopStatusPill(text: String, tone: DesktopStatusTone = DesktopStatusTone.NEUTRAL) {
    val (container, content) = when (tone) {
        DesktopStatusTone.POSITIVE -> DesktopSuccessContainer to DesktopSuccess
        DesktopStatusTone.WARNING -> DesktopWarningContainer to DesktopWarning
        DesktopStatusTone.DANGER -> DesktopDangerContainer to DesktopDanger
        DesktopStatusTone.INFO -> MaterialTheme.colorScheme.primary to
            MaterialTheme.colorScheme.onPrimary
        DesktopStatusTone.NEUTRAL -> MaterialTheme.colorScheme.secondaryContainer to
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
            text,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

@Composable
fun DesktopErrorCard(
    message: String?,
    onDismiss: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    if (message == null) return
    DesktopSurfaceCard(
        modifier = modifier,
        colors = CardDefaults.cardColors(
            containerColor = DesktopDangerContainer,
            contentColor = DesktopDanger,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            DesktopStatusPill("Error", DesktopStatusTone.DANGER)
            Spacer(Modifier.width(12.dp))
            Text(message, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            if (onDismiss != null) TextButton(onClick = onDismiss) { Text("Dismiss") }
        }
    }
}

/** Immediate success feedback after a create/save RPC. */
@Composable
fun DesktopSuccessCard(
    message: String?,
    onDismiss: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    if (message == null) return
    DesktopSurfaceCard(
        modifier = modifier,
        colors = CardDefaults.cardColors(
            containerColor = DesktopSuccessContainer,
            contentColor = DesktopSuccess,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            DesktopStatusPill("Success", DesktopStatusTone.POSITIVE)
            Spacer(Modifier.width(12.dp))
            Text(message, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            if (onDismiss != null) TextButton(onClick = onDismiss) { Text("Dismiss") }
        }
    }
}

@Composable
fun DesktopEmptyState(text: String) {
    val content = MaterialTheme.colorScheme.onPrimaryContainer
    DesktopSurfaceCard(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = content,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            DesktopEmptyStateIllustration()
            Spacer(Modifier.height(12.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium, color = content)
        }
    }
}

/** Tray-and-spark illustration shared by every desktop empty state. */
@Composable
private fun DesktopEmptyStateIllustration() {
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
 * Horizontally scrollable neumorphic desktop segmented tabs mirroring Android
 * [SubTabRow]: recessed palette-tinted track, safe [DesktopBakeryButton]
 * clicks, dual soft shadows, spring press-sink, and a selected `--bg` segment
 * with accent dot/rim + bold dark ink.
 */
@Composable
fun DesktopSubTabRow(
    selectedTabIndex: Int,
    tabs: List<String>,
    onSelect: (Int) -> Unit,
    compact: Boolean = false,
) {
    if (compact) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            if (maxWidth <= 640.dp) {
                CompactDesktopSubTabRow(
                    selectedTabIndex = selectedTabIndex,
                    tabs = tabs,
                    onSelect = onSelect,
                )
            } else {
                ScrollableDesktopSubTabRow(
                    selectedTabIndex = selectedTabIndex,
                    tabs = tabs,
                    onSelect = onSelect,
                )
            }
        }
    } else {
        ScrollableDesktopSubTabRow(
            selectedTabIndex = selectedTabIndex,
            tabs = tabs,
            onSelect = onSelect,
        )
    }
}

@Composable
private fun ScrollableDesktopSubTabRow(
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
                DesktopBakeryButton(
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

/** Desktop mirror of the compact Sales segmented rail used on narrow windows. */
@Composable
private fun CompactDesktopSubTabRow(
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
                DesktopBakeryButton(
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

@Composable
fun DesktopLoadingState(message: String = "Loading bakery data...") {
    DesktopSurfaceCard(modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.width(12.dp))
            Text(
                message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}

/** Human-readable message shown when a desktop picker has no rows to display. */
internal fun desktopPickerEmptyMessage(label: String): String {
    val name = label.trim().lowercase()
    val plural = if (name == "factory") "factories" else "${name}s"
    return "No $plural available yet"
}


/** Numeric desktop field with a decimal keyboard. */
@Composable
fun DesktopDecimalTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier.fillMaxWidth(),
) {
    OutlinedTextField(
        value = value,
        onValueChange = { onValueChange(DecimalInput.sanitize(it)) },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
        modifier = modifier,
    )
}


/** Visible vertical scrollbar drawn from core Compose primitives. */
@Composable
internal fun VerticalScrollIndicator(
    progress: Float,
    viewportPx: Float,
    maxScrollPx: Int,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val thumbPx = (viewportPx * viewportPx / (viewportPx + maxScrollPx.coerceAtLeast(0)))
        .coerceIn(32f, viewportPx)
    Box(modifier.width(8.dp), contentAlignment = Alignment.TopCenter) {
        Box(
            modifier = Modifier
                .graphicsLayer { translationY = (viewportPx - thumbPx) * progress.coerceIn(0f, 1f) }
                .width(6.dp)
                .height(with(density) { thumbPx.toDp() })
                .background(
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.30f),
                    RoundedCornerShape(3.dp),
                ),
        )
    }
}

/** Scrollable list with a visible vertical scrollbar and keyboard-safe bottom clearance. */
@Composable
fun BakeryLazyColumn(
    modifier: Modifier = Modifier,
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    contentPadding: PaddingValues = PaddingValues(end = 12.dp, bottom = 96.dp),
    content: LazyListScope.() -> Unit,
) {
    val listState = rememberLazyListState()
    val pageHeader = LocalDesktopPageHeader.current
    val pageInset = LocalDesktopContentInsets.current
    val layoutDirection = LocalLayoutDirection.current
    val resolvedContentPadding = PaddingValues(
        start = contentPadding.calculateStartPadding(layoutDirection) + pageInset,
        end = contentPadding.calculateEndPadding(layoutDirection) + pageInset,
        top = contentPadding.calculateTopPadding(),
        bottom = contentPadding.calculateBottomPadding(),
    )
    // Caller padding is applied to the scrolling content so the scrollbar can
    // stay anchored to the true right edge of the desktop window.
    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().then(modifier),
            state = listState,
            verticalArrangement = verticalArrangement,
            horizontalAlignment = horizontalAlignment,
            contentPadding = resolvedContentPadding,
        ) {
            if (pageHeader != null) {
                item(key = "__desktop_page_header__") {
                    pageHeader()
                    Spacer(Modifier.height(8.dp))
                }
            }
            content()
        }
        VerticalScrollbar(
            adapter = rememberScrollbarAdapter(listState),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .width(10.dp),
            style = DesktopBlueScrollbarStyle,
        )
    }
}

/** Scrollable column with a visible vertical scrollbar and generous bottom clearance. */
@Composable
fun BakeryScrollableColumn(
    modifier: Modifier = Modifier,
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scrollState = rememberScrollState()
    val pageHeader = LocalDesktopPageHeader.current
    val pageInset = LocalDesktopContentInsets.current
    // Caller padding stays inside the scroll area; the scrollbar hugs the
    // window edge instead of overlapping card controls and date selectors.
    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = pageInset)
                .then(modifier)
                .verticalScroll(scrollState),
            verticalArrangement = verticalArrangement,
            horizontalAlignment = horizontalAlignment,
        ) {
            if (pageHeader != null) {
                pageHeader()
                Spacer(Modifier.height(8.dp))
            }
            content()
            Spacer(Modifier.height(96.dp))
        }
        VerticalScrollbar(
            adapter = rememberScrollbarAdapter(scrollState),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .width(10.dp),
            style = DesktopBlueScrollbarStyle,
        )
    }
}

/** Form card that flows into the single page scroll container. */
@Composable
fun DesktopFormCard(
    modifier: Modifier = Modifier,
    colors: CardColors = CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ),
    elevation: CardElevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    DesktopSurfaceCard(
        modifier = modifier,
        colors = colors,
        elevation = elevation,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            content()
        }
    }
}

/** Dropdown with a visible field label and a wide, easy-to-hit desktop button. */
@Composable
fun DesktopPickerMenu(
    label: String,
    options: List<Pair<String, String>>,
    selectedId: String?,
    modifier: Modifier = Modifier.width(280.dp),
    onSelect: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val labelText = options.firstOrNull { it.first == selectedId }?.second ?: "Select $label"
    Column(modifier = modifier) {
        Text(
            label.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = DesktopMuted,
        )
        Spacer(Modifier.height(4.dp))
        Box {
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
                properties = PopupProperties(focusable = false),
            ) {
                if (options.isEmpty()) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = desktopPickerEmptyMessage(label),
                                color = DesktopMuted,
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

/** Equal-width metric cards on wide windows; a single column when the window is narrow. */
@Composable
fun DesktopResponsiveCardRow(
    modifier: Modifier = Modifier,
    minCardWidth: Dp = 280.dp,
    cards: List<@Composable () -> Unit>,
) {
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        if (maxWidth >= minCardWidth * cards.size.coerceAtLeast(1) + 16.dp) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                cards.forEach { card -> Box(Modifier.weight(1f)) { card() } }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                cards.forEach { card -> card() }
            }
        }
    }
}

/**
 * Wide desktop windows get a persistent navigation pane beside the content;
 * narrower windows fall back to a single column.
 */
@Composable
fun DesktopTwoPane(
    modifier: Modifier = Modifier,
    minSplitWidth: Dp = 980.dp,
    navigation: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        if (maxWidth >= minSplitWidth) {
            Row {
                Box(
                    Modifier
                        .width(240.dp)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(16.dp),
                ) { navigation() }
                Box(Modifier.weight(1f).padding(24.dp)) { content() }
            }
        } else {
            Column {
                Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant).padding(12.dp)) { navigation() }
                Box(Modifier.weight(1f).padding(16.dp)) { content() }
            }
        }
    }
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
