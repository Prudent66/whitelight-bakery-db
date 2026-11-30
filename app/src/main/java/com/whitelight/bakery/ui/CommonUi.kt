package com.whitelight.bakery.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.whitelight.bakery.theme.Border
import com.whitelight.bakery.theme.BrandAccent
import com.whitelight.bakery.theme.BrandPrimary
import com.whitelight.bakery.theme.White
import com.whitelight.bakery.theme.Highlight
import com.whitelight.bakery.theme.LightBlue
import java.text.NumberFormat
import java.util.Locale

/** Tones shared by badges and banners across every screen. */
enum class StatusTone { NEUTRAL, INFO, POSITIVE, WARNING, DANGER }

/** Standard card: subtle border, rounded corners and soft elevation everywhere. */
@Composable
fun SurfaceCard(
    modifier: Modifier = Modifier,
    colors: CardColors = CardDefaults.cardColors(
        containerColor = White,
        contentColor = BrandPrimary,
    ),
    elevation: CardElevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = modifier,
        colors = colors,
        elevation = elevation,
        shape = RoundedCornerShape(16.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, Border),
        content = content,
    )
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
                color = BrandAccent,
            )
            Text(
                text = title,
                style = if (compact) MaterialTheme.typography.headlineSmall
                else MaterialTheme.typography.headlineMedium,
                color = BrandPrimary,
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
                    .background(BrandAccent),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = text.uppercase(),
                style = MaterialTheme.typography.labelLarge,
                color = BrandPrimary,
            )
        }
        Spacer(Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(Border),
        )
    }
}

/** Highlighted metric card used by dashboards and summary rows. */
@Composable
fun InfoCard(title: String, value: String, subtitle: String? = null) {
    SurfaceCard(
        colors = CardDefaults.cardColors(containerColor = Highlight, contentColor = BrandPrimary),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .background(Brush.horizontalGradient(listOf(BrandPrimary, BrandAccent))),
        )
        Column(modifier = Modifier.padding(16.dp)) {
            Text(text = title, style = MaterialTheme.typography.labelLarge, color = BrandPrimary)
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall,
                color = BrandPrimary,
                modifier = Modifier.padding(top = 4.dp),
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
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
        StatusTone.INFO -> LightBlue to BrandPrimary
        StatusTone.NEUTRAL -> Highlight to BrandPrimary
    }
    Surface(
        color = container,
        contentColor = content,
        shape = RoundedCornerShape(50),
        shadowElevation = 0.dp,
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
fun ErrorBanner(message: String?, onDismiss: () -> Unit = {}) {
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
            TextButton(onClick = onDismiss) { Text("Dismiss") }
        }
    }
}

/** Intentional empty state instead of blank space or a lonely line of text. */
@Composable
fun EmptyState(text: String) {
    SurfaceCard(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Highlight, contentColor = BrandPrimary),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(LightBlue),
                contentAlignment = Alignment.Center,
            ) {
                Text("•", style = MaterialTheme.typography.headlineMedium, color = BrandPrimary)
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = BrandPrimary,
            )
        }
    }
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
                color = BrandAccent,
            )
            Spacer(Modifier.width(12.dp))
            Text(text = message, style = MaterialTheme.typography.bodyMedium, color = BrandPrimary)
        }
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
                colors = ButtonDefaults.outlinedButtonColors(contentColor = BrandPrimary),
            ) {
                Text(labelText, maxLines = 1)
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                modifier = Modifier.fillMaxWidth(),
            ) {
                options.forEach { (id, text) ->
                    DropdownMenuItem(
                        text = { Text(text) },
                        onClick = { onSelect(id); expanded = false },
                    )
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
