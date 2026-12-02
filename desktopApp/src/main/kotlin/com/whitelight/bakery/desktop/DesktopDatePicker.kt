package com.whitelight.bakery.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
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
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

private val DESKTOP_ISO_DATE = Regex("\\d{4}-\\d{2}-\\d{2}")
private val DESKTOP_WEEKDAYS = listOf("S", "M", "T", "W", "T", "F", "S")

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

private fun formatDesktopDate(calendar: Calendar): String =
    SimpleDateFormat("yyyy-MM-dd", Locale.US).format(calendar.time)

private fun desktopMonthLabel(calendar: Calendar): String =
    SimpleDateFormat("MMMM yyyy", Locale.US).format(calendar.time)

private fun desktopFirstOfMonth(calendar: Calendar): Calendar =
    Calendar.getInstance(Locale.US).apply {
        clear()
        set(Calendar.YEAR, calendar.get(Calendar.YEAR))
        set(Calendar.MONTH, calendar.get(Calendar.MONTH))
        set(Calendar.DAY_OF_MONTH, 1)
    }

private fun desktopShiftedMonth(calendar: Calendar, months: Int): Calendar =
    Calendar.getInstance(Locale.US).apply {
        clear()
        set(Calendar.YEAR, calendar.get(Calendar.YEAR))
        set(Calendar.MONTH, calendar.get(Calendar.MONTH) + months)
        set(Calendar.DAY_OF_MONTH, 1)
    }

private fun desktopDayInMonth(calendar: Calendar, day: Int): Calendar =
    Calendar.getInstance(Locale.US).apply {
        clear()
        set(Calendar.YEAR, calendar.get(Calendar.YEAR))
        set(Calendar.MONTH, calendar.get(Calendar.MONTH))
        set(Calendar.DAY_OF_MONTH, day)
    }

/** Read-only field that opens a real calendar dialog; emits a validated `yyyy-MM-dd` value. */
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
    var selected by remember { mutableStateOf(initialDate ?: Calendar.getInstance(Locale.US)) }
    var visibleMonth by remember { mutableStateOf(desktopFirstOfMonth(selected)) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = DesktopWhite,
            tonalElevation = 6.dp,
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    text = "Choose date",
                    style = MaterialTheme.typography.titleLarge,
                    color = DesktopPrimary,
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = {
                        visibleMonth = desktopShiftedMonth(visibleMonth, -1)
                        selected = visibleMonth
                    }) { Text("Prev") }
                    Text(desktopMonthLabel(visibleMonth), style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = {
                        visibleMonth = desktopShiftedMonth(visibleMonth, 1)
                        selected = visibleMonth
                    }) { Text("Next") }
                }
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth()) {
                    DESKTOP_WEEKDAYS.forEach { day ->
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
                                    onClick = { selected = desktopDayInMonth(visibleMonth, dayNumber) },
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
                    TextButton(onClick = { onConfirm(formatDesktopDate(selected)) }) { Text("OK") }
                }
            }
        }
    }
}
