package com.whitelight.bakery.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.PopupProperties
import com.whitelight.bakery.theme.BrandPrimary
import com.whitelight.bakery.theme.White
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

private val ISO_DATE = Regex("\\d{4}-\\d{2}-\\d{2}")
private val ISO_MONTH = Regex("\\d{4}-\\d{2}")
private val WEEKDAYS = listOf("S", "M", "T", "W", "T", "F", "S")
private val MONTH_NAMES = listOf(
    "January", "February", "March", "April", "May", "June",
    "July", "August", "September", "October", "November", "December",
)

/** Dropdown years start at 2015 and run through the current year plus two upcoming years. */
private fun pickerYears(): IntRange {
    val currentYear = Calendar.getInstance(Locale.US).get(Calendar.YEAR)
    return 2015..(currentYear + 2)
}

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

private fun formatIsoMonth(year: Int, month: Int): String =
    String.format(Locale.US, "%04d-%02d", year, month + 1)

private fun calendarFor(year: Int, month: Int, day: Int): Calendar {
    val safeMonth = month.coerceIn(0, 11)
    val first = Calendar.getInstance(Locale.US).apply {
        clear()
        set(Calendar.YEAR, year)
        set(Calendar.MONTH, safeMonth)
        set(Calendar.DAY_OF_MONTH, 1)
    }
    val maxDay = first.getActualMaximum(Calendar.DAY_OF_MONTH)
    return Calendar.getInstance(Locale.US).apply {
        clear()
        set(Calendar.YEAR, year)
        set(Calendar.MONTH, safeMonth)
        set(Calendar.DAY_OF_MONTH, day.coerceIn(1, maxDay))
    }
}

private fun firstOfMonth(calendar: Calendar): Calendar =
    calendarFor(calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH), 1)

/** Small labelled DropdownMenu used by both the date and month pickers. */
@Composable
private fun PickerDropdown(
    label: String,
    text: String,
    options: List<Pair<String, String>>,
    selectedId: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    Column(modifier = modifier) {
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
                Text(text, maxLines = 1)
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                modifier = Modifier.fillMaxWidth(),
                properties = PopupProperties(focusable = false),
            ) {
                options.forEach { (id, optionLabel) ->
                    DropdownMenuItem(
                        text = { Text(optionLabel) },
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
    ) {
        PickerDropdown(
            label = "Month",
            text = MONTH_NAMES[month.coerceIn(0, 11)],
            options = MONTH_NAMES.mapIndexed { index, name -> index.toString() to name },
            selectedId = month.toString(),
            onSelect = { onSelectMonthId(it, onMonthChange) },
            modifier = Modifier.weight(1f),
        )
        PickerDropdown(
            label = "Year",
            text = year.toString(),
            options = pickerYears().map { it.toString() to it.toString() },
            selectedId = year.toString(),
            onSelect = { selected ->
                selected.toIntOrNull()?.let(onYearChange)
            },
            modifier = Modifier.weight(1f),
        )
    }
}

private fun onSelectMonthId(id: String, onMonthChange: (Int) -> Unit) {
    id.toIntOrNull()?.let { month ->
        if (month in 0..11) onMonthChange(month)
    }
}

/** Read-only field that opens a calendar dialog with Month/Year dropdown selectors. */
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
        modifier = modifier.fillMaxWidth().height(56.dp),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = BrandPrimary),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = label.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = selected?.let { formatIsoDate(it) } ?: "Select date",
                style = MaterialTheme.typography.bodyLarge,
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
    var selected by remember { mutableStateOf(initialDate ?: Calendar.getInstance(Locale.US)) }
    var visibleMonth by remember { mutableStateOf(firstOfMonth(selected)) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = White,
            tonalElevation = 6.dp,
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    text = "Choose date",
                    style = MaterialTheme.typography.titleLarge,
                    color = BrandPrimary,
                )
                Spacer(Modifier.height(12.dp))
                MonthYearSelectors(
                    month = visibleMonth.get(Calendar.MONTH),
                    year = visibleMonth.get(Calendar.YEAR),
                    onMonthChange = { month ->
                        visibleMonth = calendarFor(visibleMonth.get(Calendar.YEAR), month, 1)
                        selected = calendarFor(
                            visibleMonth.get(Calendar.YEAR),
                            month,
                            selected.get(Calendar.DAY_OF_MONTH),
                        )
                    },
                    onYearChange = { year ->
                        visibleMonth = calendarFor(year, visibleMonth.get(Calendar.MONTH), 1)
                        selected = calendarFor(
                            year,
                            visibleMonth.get(Calendar.MONTH),
                            selected.get(Calendar.DAY_OF_MONTH),
                        )
                    },
                )
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth()) {
                    WEEKDAYS.forEach { day ->
                        Text(
                            text = day,
                            modifier = Modifier.weight(1f),
                            textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                val startOffset = visibleMonth.get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY
                val daysInMonth = visibleMonth.getActualMaximum(Calendar.DAY_OF_MONTH)
                for (week in 0..5) {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        for (weekday in 0..6) {
                            val dayNumber = week * 7 + weekday - startOffset + 1
                            if (dayNumber in 1..daysInMonth) {
                                TextButton(
                                    onClick = {
                                        selected = calendarFor(
                                            visibleMonth.get(Calendar.YEAR),
                                            visibleMonth.get(Calendar.MONTH),
                                            dayNumber,
                                        )
                                    },
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp),
                                ) { Text(dayNumber.toString()) }
                            } else {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    onClear?.let { clear ->
                        TextButton(onClick = clear) { Text("Clear") }
                    }
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    TextButton(onClick = { onConfirm(formatIsoDate(selected)) }) { Text("OK") }
                }
            }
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
    val displayText = selected?.let {
        "${MONTH_NAMES[it.get(Calendar.MONTH).coerceIn(0, 11)]} ${it.get(Calendar.YEAR)}"
    } ?: "Select month"

    OutlinedButton(
        onClick = { showPicker = true },
        modifier = modifier.fillMaxWidth().height(56.dp),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = BrandPrimary),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = label.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(text = displayText, style = MaterialTheme.typography.bodyLarge)
        }
    }

    if (showPicker) {
        var month by remember {
            mutableStateOf(selected?.get(Calendar.MONTH)?.coerceIn(0, 11)
                ?: Calendar.getInstance(Locale.US).get(Calendar.MONTH))
        }
        var year by remember {
            mutableStateOf(selected?.get(Calendar.YEAR)
                ?: Calendar.getInstance(Locale.US).get(Calendar.YEAR))
        }
        Dialog(onDismissRequest = { showPicker = false }) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = White,
                tonalElevation = 6.dp,
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Text(
                        text = "Choose month",
                        style = MaterialTheme.typography.titleLarge,
                        color = BrandPrimary,
                    )
                    Spacer(Modifier.height(12.dp))
                    MonthYearSelectors(
                        month = month,
                        year = year,
                        onMonthChange = { month = it },
                        onYearChange = { year = it },
                    )
                    Spacer(Modifier.height(20.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(onClick = { showPicker = false }) { Text("Cancel") }
                        TextButton(onClick = {
                            onValueChange(formatIsoMonth(year, month))
                            showPicker = false
                        }) { Text("OK") }
                    }
                }
            }
        }
    }
}
