package com.whitelight.bakery.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.PopupProperties
import com.whitelight.bakery.theme.BrandPrimary
import com.whitelight.bakery.theme.BrandPrimaryDark
import com.whitelight.bakery.theme.Highlight
import com.whitelight.bakery.theme.LightBlue
import com.whitelight.bakery.theme.MutedText
import com.whitelight.bakery.theme.White
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val ISO_DATE = Regex("\\d{4}-\\d{2}-\\d{2}")
private val ISO_MONTH = Regex("\\d{4}-\\d{2}")
private val MONTH_NAMES = listOf(
    "January", "February", "March", "April", "May", "June",
    "July", "August", "September", "October", "November", "December",
)
private val WEEKDAY_LABELS = listOf("SUN", "MON", "TUE", "WED", "THU", "FRI", "SAT")
private const val PICKER_START_YEAR = 2015
private const val PICKER_END_YEAR = 2050

/** Year dropdown is fixed to 2015 through 2050. */
private fun pickerYears(): IntRange = PICKER_START_YEAR..PICKER_END_YEAR

private fun Int.coercePickerYear(): Int = coerceIn(pickerYears())

private fun parseIsoDate(value: String?): Calendar? {
    if (value.isNullOrBlank() || !ISO_DATE.matches(value)) return null
    return try {
        val format = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }
        val parsed = format.parse(value) ?: return null
        Calendar.getInstance(Locale.US).apply { time = parsed }
    } catch (_: Exception) {
        null
    }
}

private fun parseIsoMonth(value: String?): Calendar? {
    if (value.isNullOrBlank() || !ISO_MONTH.matches(value)) return null
    return try {
        val parts = value.split("-")
        val year = parts[0].toInt()
        val month = parts[1].toInt() - 1
        if (month !in 0..11 || year !in pickerYears()) return null
        calendarFor(year, month, 1)
    } catch (_: Exception) {
        null
    }
}

private fun formatIsoDate(calendar: Calendar): String =
    SimpleDateFormat("yyyy-MM-dd", Locale.US).format(calendar.time)

private fun formatDisplayDate(calendar: Calendar): String =
    SimpleDateFormat("dd MMM yyyy", Locale.US).format(calendar.time)

private fun formatFullDate(calendar: Calendar): String =
    SimpleDateFormat("EEEE, dd MMMM yyyy", Locale.US).format(calendar.time)

private fun formatMonthYear(calendar: Calendar): String =
    SimpleDateFormat("MMMM yyyy", Locale.US).format(calendar.time)

/** Default value for record-date fields; still fully editable through the picker. */
internal fun todayIsoDate(): String =
    SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

private fun formatIsoMonth(year: Int, month: Int): String =
    String.format(Locale.US, "%04d-%02d", year, month + 1)

private fun calendarFor(year: Int, month: Int, day: Int): Calendar {
    val safeMonth = month.coerceIn(0, 11)
    val first = Calendar.getInstance(Locale.US).apply {
        clear()
        set(Calendar.YEAR, year.coercePickerYear())
        set(Calendar.MONTH, safeMonth)
        set(Calendar.DAY_OF_MONTH, 1)
    }
    val maxDay = first.getActualMaximum(Calendar.DAY_OF_MONTH)
    return Calendar.getInstance(Locale.US).apply {
        clear()
        set(Calendar.YEAR, year.coercePickerYear())
        set(Calendar.MONTH, safeMonth)
        set(Calendar.DAY_OF_MONTH, day.coerceIn(1, maxDay))
    }
}

private fun normalizedPickerDate(value: Calendar?): Calendar {
    val source = value ?: Calendar.getInstance(Locale.US)
    return calendarFor(
        source.get(Calendar.YEAR).coercePickerYear(),
        source.get(Calendar.MONTH).coerceIn(0, 11),
        source.get(Calendar.DAY_OF_MONTH),
    )
}

private fun shiftPickerMonth(value: Calendar, delta: Int): Calendar {
    val target = Calendar.getInstance(Locale.US).apply {
        clear()
        set(value.get(Calendar.YEAR), value.get(Calendar.MONTH) + delta, 1)
    }
    return calendarFor(
        target.get(Calendar.YEAR),
        target.get(Calendar.MONTH),
        value.get(Calendar.DAY_OF_MONTH),
    )
}

private fun isToday(value: Calendar): Boolean {
    val today = Calendar.getInstance(Locale.US)
    return value.get(Calendar.YEAR) == today.get(Calendar.YEAR) &&
        value.get(Calendar.DAY_OF_YEAR) == today.get(Calendar.DAY_OF_YEAR)
}

private fun atPickerBoundary(calendar: Calendar): Boolean =
    calendar.get(Calendar.YEAR).coercePickerYear() == PICKER_START_YEAR &&
        calendar.get(Calendar.MONTH) == Calendar.JANUARY

private fun atPickerUpperBoundary(calendar: Calendar): Boolean =
    calendar.get(Calendar.YEAR).coercePickerYear() == PICKER_END_YEAR &&
        calendar.get(Calendar.MONTH) == Calendar.DECEMBER

/** Small labelled DropdownMenu used by both the date and month pickers. */
@Composable
private fun PickerDropdown(
    label: String,
    text: String,
    options: List<Pair<String, String>>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    BoxWithConstraints(modifier = modifier) {
        val menuWidth = maxWidth.coerceAtMost(220.dp)
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = label.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = MutedText,
            )
            Spacer(Modifier.height(4.dp))
            Box(modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = { expanded = true },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    border = BorderStroke(1.dp, BrandPrimary),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.secondary),
                ) {
                    Text(text, maxLines = 1, fontWeight = FontWeight.SemiBold)
                }
                DropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false },
                    modifier = Modifier
                        .width(menuWidth)
                        .heightIn(max = 240.dp),
                    properties = PopupProperties(focusable = false),
                ) {
                    val listState = rememberLazyListState()
                    Box(modifier = Modifier.width(menuWidth).height(220.dp)) {
                        LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                            items(options) { (id, optionLabel) ->
                                DropdownMenuItem(
                                    text = { Text(optionLabel) },
                                    onClick = {
                                        onSelect(id)
                                        expanded = false
                                    },
                                )
                            }
                        }
                        val info = listState.layoutInfo
                        val total = info.totalItemsCount
                        val visible = info.visibleItemsInfo.size
                        val progress = if (total > 1) {
                            (info.visibleItemsInfo.firstOrNull()?.index ?: 0).toFloat() / (total - 1)
                        } else 0f
                        val density = androidx.compose.ui.platform.LocalDensity.current
                        val viewportPx = with(density) { 220.dp.toPx() }
                        val maxScrollPx = if (visible > 0) {
                            (viewportPx * (total - visible).coerceAtLeast(0) / visible).toInt()
                        } else 0
                        VerticalScrollIndicator(
                            progress = progress,
                            viewportPx = viewportPx,
                            maxScrollPx = maxScrollPx,
                            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MonthYearSelectors(
    month: Int,
    year: Int,
    onMonthChange: (Int) -> Unit,
    onYearChange: (Int) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        PickerDropdown(
            label = "Month",
            text = MONTH_NAMES[month.coerceIn(0, 11)],
            options = MONTH_NAMES.mapIndexed { index, name -> index.toString() to name },
            onSelect = { id ->
                id.toIntOrNull()?.let { value ->
                    if (value in 0..11) onMonthChange(value)
                }
            },
            modifier = Modifier.weight(1f),
        )
        PickerDropdown(
            label = "Year",
            text = year.coercePickerYear().toString(),
            options = pickerYears().map { it.toString() to it.toString() },
            onSelect = { id ->
                id.toIntOrNull()?.let { onYearChange(it.coercePickerYear()) }
            },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun PickerNavButton(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.height(44.dp).padding(horizontal = 2.dp),
        border = BorderStroke(1.dp, if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.secondary),
    ) {
        Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun MonthNavHeader(
    title: String,
    subtitle: String,
    previousEnabled: Boolean,
    nextEnabled: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        PickerNavButton("<", previousEnabled, onPrevious)
        Column(
            modifier = Modifier.weight(1f),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = BrandPrimary,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MutedText,
                textAlign = TextAlign.Center,
            )
        }
        PickerNavButton(">", nextEnabled, onNext)
    }
}

@Composable
private fun SelectedDateReadout(calendar: Calendar) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.primaryContainer,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Text(
                text = "SELECTED DATE",
                style = MaterialTheme.typography.labelSmall,
                color = MutedText,
            )
            Text(
                text = formatFullDate(calendar),
                style = MaterialTheme.typography.bodyLarge,
                color = BrandPrimary,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun SelectedMonthReadout(calendar: Calendar) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.primaryContainer,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Text(
                text = "SELECTED PERIOD",
                style = MaterialTheme.typography.labelSmall,
                color = MutedText,
            )
            Text(
                text = formatMonthYear(calendar),
                style = MaterialTheme.typography.bodyLarge,
                color = BrandPrimary,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

/** Read-only field that opens the responsive date picker; no manual typing. */
@Composable
fun BakeryDatePickerField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    allowClear: Boolean = false,
) {
    var showPicker by remember { mutableStateOf(false) }
    val selected = parseIsoDate(value)

    OutlinedButton(
        onClick = { showPicker = true },
        modifier = modifier.fillMaxWidth().height(58.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.secondary),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = label.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = MutedText,
            )
            Text(
                text = selected?.let { formatDisplayDate(it) } ?: "Select date",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }

    if (showPicker) {
        BakeryCalendarDialog(
            initialDate = selected,
            onDismiss = { showPicker = false },
            onConfirm = { date ->
                onValueChange(date)
                showPicker = false
            },
            onClear = if (allowClear) {
                {
                    onValueChange("")
                    showPicker = false
                }
            } else {
                null
            },
        )
    }
}

@Composable
private fun BakeryCalendarDialog(
    initialDate: Calendar?,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
    onClear: (() -> Unit)?,
) {
    var selected by remember { mutableStateOf(normalizedPickerDate(initialDate)) }
    val month = selected.get(Calendar.MONTH)
    val year = selected.get(Calendar.YEAR).coercePickerYear()
    val firstOfMonth = calendarFor(year, month, 1)
    val daysInMonth = firstOfMonth.getActualMaximum(Calendar.DAY_OF_MONTH)
    val leadingBlanks = firstOfMonth.get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY
    val cells = buildList<Int?> {
        repeat(leadingBlanks) { add(null) }
        for (day in 1..daysInMonth) add(day)
        while (size % 7 != 0) add(null)
    }.chunked(7)

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = White,
            border = BorderStroke(1.dp, BrandPrimary),
            tonalElevation = 6.dp,
            shadowElevation = 8.dp,
            modifier = Modifier.fillMaxWidth().heightIn(max = 640.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
            ) {
                Text(
                    text = "Choose date",
                    style = MaterialTheme.typography.titleLarge,
                    color = BrandPrimary,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(10.dp))
                MonthNavHeader(
                    title = formatMonthYear(selected),
                    subtitle = "2015 - 2050",
                    previousEnabled = !atPickerBoundary(selected),
                    nextEnabled = !atPickerUpperBoundary(selected),
                    onPrevious = { selected = shiftPickerMonth(selected, -1) },
                    onNext = { selected = shiftPickerMonth(selected, 1) },
                )
                Spacer(Modifier.height(12.dp))
                MonthYearSelectors(
                    month = month,
                    year = year,
                    onMonthChange = { newMonth ->
                        selected = calendarFor(year, newMonth, selected.get(Calendar.DAY_OF_MONTH))
                    },
                    onYearChange = { newYear ->
                        selected = calendarFor(
                            newYear.coercePickerYear(),
                            month,
                            selected.get(Calendar.DAY_OF_MONTH),
                        )
                    },
                )
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    WEEKDAY_LABELS.forEach { weekday ->
                        Text(
                            text = weekday,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.labelSmall,
                            color = BrandPrimary,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                cells.forEach { week ->
                    Row(modifier = Modifier.fillMaxWidth()) {
                        week.forEach { day ->
                            if (day == null) {
                                Spacer(Modifier.weight(1f).height(40.dp))
                            } else {
                                DayTile(
                                    day = day,
                                    enabled = true,
                                    isSelected = day == selected.get(Calendar.DAY_OF_MONTH),
                                    isToday = isToday(calendarFor(year, month, day)),
                                    onClick = { selected = calendarFor(year, month, day) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                SelectedDateReadout(selected)
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(
                        onClick = { selected = normalizedPickerDate(null) },
                        border = BorderStroke(1.dp, BrandPrimary),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.secondary),
                    ) {
                        Text("Today", fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.weight(1f))
                    onClear?.let { clear ->
                        TextButton(onClick = clear) { Text("Clear", color = MutedText) }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onDismiss) { Text("Cancel", color = MutedText) }
                    Spacer(Modifier.height(0.dp))
                    Button(
                        onClick = { onConfirm(formatIsoDate(selected)) },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                    ) {
                        Text("OK", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun DayTile(
    day: Int,
    enabled: Boolean,
    isSelected: Boolean,
    isToday: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.height(40.dp).padding(2.dp),
        contentAlignment = Alignment.Center,
    ) {
        val shape = CircleShape
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(shape)
                .background(
                    when {
                        isSelected -> MaterialTheme.colorScheme.primary
                        isToday -> MaterialTheme.colorScheme.secondaryContainer
                        else -> Color.Transparent
                    },
                )
                .then(
                    if (isToday && !isSelected) Modifier.border(1.dp, MaterialTheme.colorScheme.primary, shape) else Modifier,
                )
                .clickable(enabled = enabled, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = day.toString(),
                style = MaterialTheme.typography.bodyMedium,
                color = when {
                    isSelected -> MaterialTheme.colorScheme.onPrimary
                    enabled -> BrandPrimaryDark
                    else -> MutedText.copy(alpha = 0.35f)
                },
                fontWeight = if (isSelected || isToday) FontWeight.Bold else FontWeight.Normal,
            )
        }
    }
}

/** Month-only field (no day) for payroll periods; emits `yyyy-MM`. */
@Composable
fun BakeryMonthPickerField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
) {
    var showPicker by remember { mutableStateOf(false) }
    val selected = parseIsoMonth(value)
    val displayText = selected?.let { formatMonthYear(it) } ?: "Select month"

    OutlinedButton(
        onClick = { showPicker = true },
        modifier = modifier.fillMaxWidth().height(58.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.secondary),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = label.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = MutedText,
            )
            Text(
                text = displayText,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }

    if (showPicker) {
        val initial = normalizedPickerDate(selected)
        var month by remember { mutableStateOf(initial.get(Calendar.MONTH)) }
        var year by remember { mutableStateOf(initial.get(Calendar.YEAR).coercePickerYear()) }
        fun selectedMonth(): Calendar = calendarFor(year, month, 1)

        Dialog(onDismissRequest = { showPicker = false }) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = White,
                border = BorderStroke(1.dp, BrandPrimary),
                tonalElevation = 6.dp,
                shadowElevation = 8.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(18.dp),
                ) {
                    Text(
                        text = "Choose month",
                        style = MaterialTheme.typography.titleLarge,
                        color = BrandPrimary,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(10.dp))
                    MonthNavHeader(
                        title = formatMonthYear(selectedMonth()),
                        subtitle = "Payroll period",
                        previousEnabled = !atPickerBoundary(selectedMonth()),
                        nextEnabled = !atPickerUpperBoundary(selectedMonth()),
                        onPrevious = {
                            val previous = shiftPickerMonth(selectedMonth(), -1)
                            month = previous.get(Calendar.MONTH)
                            year = previous.get(Calendar.YEAR).coercePickerYear()
                        },
                        onNext = {
                            val next = shiftPickerMonth(selectedMonth(), 1)
                            month = next.get(Calendar.MONTH)
                            year = next.get(Calendar.YEAR).coercePickerYear()
                        },
                    )
                    Spacer(Modifier.height(12.dp))
                    MonthYearSelectors(
                        month = month,
                        year = year,
                        onMonthChange = { month = it },
                        onYearChange = { year = it.coercePickerYear() },
                    )
                    Spacer(Modifier.height(14.dp))
                    SelectedMonthReadout(selectedMonth())
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = {
                            val today = normalizedPickerDate(null)
                            month = today.get(Calendar.MONTH)
                            year = today.get(Calendar.YEAR).coercePickerYear()
                        },
                        border = BorderStroke(1.dp, BrandPrimary),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.secondary),
                    ) {
                        Text("This month", fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(onClick = { showPicker = false }) { Text("Cancel", color = MutedText) }
                        Button(
                            onClick = {
                                onValueChange(formatIsoMonth(year, month))
                                showPicker = false
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                        ) {
                            Text("OK", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}
