package com.whitelight.bakery.desktop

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
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val DESKTOP_ISO_DATE = Regex("\\d{4}-\\d{2}-\\d{2}")
private val DESKTOP_ISO_MONTH = Regex("\\d{4}-\\d{2}")
private val DESKTOP_MONTH_NAMES = listOf(
    "January", "February", "March", "April", "May", "June",
    "July", "August", "September", "October", "November", "December",
)
private const val DESKTOP_PICKER_START_YEAR = 2015
private const val DESKTOP_PICKER_END_YEAR = 2050

private fun desktopPickerYears(): IntRange =
    DESKTOP_PICKER_START_YEAR..DESKTOP_PICKER_END_YEAR

private fun Int.coerceDesktopPickerYear(): Int = coerceIn(desktopPickerYears())

internal fun desktopTodayIsoDate(): String =
    SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

internal fun desktopTodayIsoMonth(): String = desktopTodayIsoDate().take(7)

private fun parseDesktopDate(value: String?): Calendar? {
    if (value.isNullOrBlank() || !DESKTOP_ISO_DATE.matches(value)) return null
    return try {
        val format = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }
        val parsed = format.parse(value) ?: return null
        Calendar.getInstance(Locale.US).apply { time = parsed }
    } catch (_: Exception) {
        null
    }
}

private fun parseDesktopMonth(value: String?): Calendar? {
    if (value.isNullOrBlank() || !DESKTOP_ISO_MONTH.matches(value)) return null
    return try {
        val parts = value.split("-")
        val year = parts[0].toInt()
        val month = parts[1].toInt() - 1
        if (month !in 0..11 || year !in desktopPickerYears()) return null
        desktopCalendarFor(year, month, 1)
    } catch (_: Exception) {
        null
    }
}

private fun formatDesktopDate(calendar: Calendar): String =
    SimpleDateFormat("yyyy-MM-dd", Locale.US).format(calendar.time)

private fun formatDesktopMonth(year: Int, month: Int): String =
    String.format(Locale.US, "%04d-%02d", year, month + 1)

private fun desktopCalendarFor(year: Int, month: Int, day: Int): Calendar {
    val safeYear = year.coerceDesktopPickerYear()
    val safeMonth = month.coerceIn(0, 11)
    val first = Calendar.getInstance(Locale.US).apply {
        clear()
        set(Calendar.YEAR, safeYear)
        set(Calendar.MONTH, safeMonth)
        set(Calendar.DAY_OF_MONTH, 1)
    }
    val maxDay = first.getActualMaximum(Calendar.DAY_OF_MONTH)
    return Calendar.getInstance(Locale.US).apply {
        clear()
        set(Calendar.YEAR, safeYear)
        set(Calendar.MONTH, safeMonth)
        set(Calendar.DAY_OF_MONTH, day.coerceIn(1, maxDay))
    }
}

private fun normalizedDesktopDate(value: Calendar?): Calendar {
    val source = value ?: Calendar.getInstance(Locale.US)
    return desktopCalendarFor(
        source.get(Calendar.YEAR).coerceDesktopPickerYear(),
        source.get(Calendar.MONTH).coerceIn(0, 11),
        source.get(Calendar.DAY_OF_MONTH),
    )
}

@Composable
private fun DesktopPickerDropdown(
    label: String,
    text: String,
    options: List<Pair<String, String>>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    Column(modifier = modifier) {
        Text(
            text = label.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = DesktopMuted,
        )
        Spacer(Modifier.height(4.dp))
        Box(modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = { expanded = true },
                modifier = Modifier.fillMaxWidth().height(48.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = DesktopPrimary),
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
private fun DesktopMonthYearSelectors(
    month: Int,
    year: Int,
    onMonthChange: (Int) -> Unit,
    onYearChange: (Int) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        DesktopPickerDropdown(
            label = "Month",
            text = DESKTOP_MONTH_NAMES[month.coerceIn(0, 11)],
            options = DESKTOP_MONTH_NAMES.mapIndexed { index, name -> index.toString() to name },
            onSelect = { id ->
                id.toIntOrNull()?.let { value -> if (value in 0..11) onMonthChange(value) }
            },
            modifier = Modifier.weight(1f),
        )
        DesktopPickerDropdown(
            label = "Year",
            text = year.coerceDesktopPickerYear().toString(),
            options = desktopPickerYears().map { it.toString() to it.toString() },
            onSelect = { id ->
                id.toIntOrNull()?.let { value -> onYearChange(value.coerceDesktopPickerYear()) }
            },
            modifier = Modifier.weight(1f),
        )
    }
}

/** Read-only field that opens the responsive date picker; no manual typing. */
@Composable
fun DesktopDatePickerField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    allowClear: Boolean = false,
) {
    var showPicker by remember { mutableStateOf(false) }
    val selected = parseDesktopDate(value)

    OutlinedButton(
        onClick = { showPicker = true },
        modifier = modifier.fillMaxWidth().height(56.dp),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = DesktopPrimary),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = label.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = DesktopMuted,
            )
            Text(
                text = selected?.let { formatDesktopDate(it) } ?: "Select date",
                style = MaterialTheme.typography.bodyLarge,
            )
        }
    }

    if (showPicker) {
        DesktopCalendarDialog(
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
private fun DesktopCalendarDialog(
    initialDate: Calendar?,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
    onClear: (() -> Unit)?,
) {
    var selected by remember { mutableStateOf(normalizedDesktopDate(initialDate)) }
    val month = selected.get(Calendar.MONTH)
    val year = selected.get(Calendar.YEAR).coerceDesktopPickerYear()
    val daysInMonth = desktopCalendarFor(year, month, 1).getActualMaximum(Calendar.DAY_OF_MONTH)

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = DesktopWhite,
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
                    color = DesktopPrimary,
                )
                Spacer(Modifier.height(12.dp))
                DesktopMonthYearSelectors(
                    month = month,
                    year = year,
                    onMonthChange = { newMonth ->
                        selected = desktopCalendarFor(
                            year,
                            newMonth,
                            selected.get(Calendar.DAY_OF_MONTH),
                        )
                    },
                    onYearChange = { newYear ->
                        selected = desktopCalendarFor(
                            newYear.coerceDesktopPickerYear(),
                            month,
                            selected.get(Calendar.DAY_OF_MONTH),
                        )
                    },
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "Day",
                    style = MaterialTheme.typography.labelSmall,
                    color = DesktopMuted,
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
                                DesktopDayTile(
                                    day = day,
                                    enabled = day <= daysInMonth,
                                    isSelected = day == selected.get(Calendar.DAY_OF_MONTH),
                                    onClick = { selected = desktopCalendarFor(year, month, day) },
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
                    TextButton(onClick = { onConfirm(formatDesktopDate(selected)) }) { Text("OK") }
                }
            }
        }
    }
}

@Composable
private fun DesktopDayTile(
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
            containerColor = if (isSelected) DesktopPrimary else Color.Transparent,
            contentColor = if (isSelected) DesktopWhite else DesktopPrimary,
            disabledContentColor = DesktopMuted,
        ),
    ) {
        Text(text = day.toString(), style = MaterialTheme.typography.bodyMedium)
    }
}

/** Month-only field for payroll periods; emits `yyyy-MM` with a 2015-2050 selector. */
@Composable
fun DesktopMonthPickerField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
) {
    var showPicker by remember { mutableStateOf(false) }
    val selected = parseDesktopMonth(value)
    val displayText = selected?.let {
        "${DESKTOP_MONTH_NAMES[it.get(Calendar.MONTH).coerceIn(0, 11)]} ${it.get(Calendar.YEAR).coerceDesktopPickerYear()}"
    } ?: "Select month"

    OutlinedButton(
        onClick = { showPicker = true },
        modifier = modifier.fillMaxWidth().height(56.dp),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = DesktopPrimary),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = label.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = DesktopMuted,
            )
            Text(text = displayText, style = MaterialTheme.typography.bodyLarge)
        }
    }

    if (showPicker) {
        val initial = normalizedDesktopDate(selected)
        var month by remember { mutableStateOf(initial.get(Calendar.MONTH)) }
        var year by remember { mutableStateOf(initial.get(Calendar.YEAR).coerceDesktopPickerYear()) }
        Dialog(onDismissRequest = { showPicker = false }) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = DesktopWhite,
                tonalElevation = 6.dp,
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Text(
                        text = "Choose month",
                        style = MaterialTheme.typography.titleLarge,
                        color = DesktopPrimary,
                    )
                    Spacer(Modifier.height(12.dp))
                    DesktopMonthYearSelectors(
                        month = month,
                        year = year,
                        onMonthChange = { month = it },
                        onYearChange = { year = it.coerceDesktopPickerYear() },
                    )
                    Spacer(Modifier.height(20.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(onClick = { showPicker = false }) { Text("Cancel") }
                        TextButton(onClick = {
                            onValueChange(formatDesktopMonth(year, month))
                            showPicker = false
                        }) { Text("OK") }
                    }
                }
            }
        }
    }
}
