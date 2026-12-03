package com.whitelight.bakery.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.PopupProperties
import com.whitelight.bakery.theme.BrandPrimary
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
            text = year.coercePickerYear().toString(),
            options = pickerYears().map { it.toString() to it.toString() },
            selectedId = year.toString(),
            onSelect = { selected ->
                selected.toIntOrNull()?.let { onYearChange(it.coercePickerYear()) }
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
    var selected by remember { mutableStateOf(normalizedPickerDate(initialDate)) }
    val month = selected.get(Calendar.MONTH)
    val year = selected.get(Calendar.YEAR).coercePickerYear()
    val daysInMonth = calendarFor(year, month, 1).getActualMaximum(Calendar.DAY_OF_MONTH)

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = White,
            tonalElevation = 6.dp,
            modifier = Modifier.fillMaxWidth().heightIn(max = 560.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
            ) {
                Text(
                    text = "Choose date",
                    style = MaterialTheme.typography.titleLarge,
                    color = BrandPrimary,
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
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "Day",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val columns = if (maxWidth < 320.dp) 5 else 7
                    (1..31).chunked(columns).forEach { week ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            week.forEach { day ->
                                DayTile(
                                    day = day,
                                    enabled = day <= daysInMonth,
                                    isSelected = day == selected.get(Calendar.DAY_OF_MONTH),
                                    onClick = { selected = calendarFor(year, month, day) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            for (index in week.size until columns) {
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

@Composable
private fun DayTile(
    day: Int,
    enabled: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(44.dp),
        shape = RoundedCornerShape(8.dp),
        contentPadding = PaddingValues(0.dp),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = if (isSelected) BrandPrimary else Color.Transparent,
            contentColor = if (isSelected) White else BrandPrimary,
            disabledContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f),
        ),
    ) {
        Text(text = day.toString(), style = MaterialTheme.typography.bodyMedium)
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
        "${MONTH_NAMES[it.get(Calendar.MONTH).coerceIn(0, 11)]} ${it.get(Calendar.YEAR).coercePickerYear()}"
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
        val initial = normalizedPickerDate(selected)
        var month by remember { mutableStateOf(initial.get(Calendar.MONTH)) }
        var year by remember { mutableStateOf(initial.get(Calendar.YEAR).coercePickerYear()) }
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
                        onYearChange = { year = it.coercePickerYear() },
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
