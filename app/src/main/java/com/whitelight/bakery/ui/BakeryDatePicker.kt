package com.whitelight.bakery.ui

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
import com.whitelight.bakery.theme.BrandPrimary
import com.whitelight.bakery.theme.White
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

private val ISO_DATE = Regex("\\d{4}-\\d{2}-\\d{2}")
private val WEEKDAYS = listOf("S", "M", "T", "W", "T", "F", "S")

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

private fun formatIsoDate(calendar: Calendar): String =
    SimpleDateFormat("yyyy-MM-dd", Locale.US).format(calendar.time)

private fun monthLabel(calendar: Calendar): String =
    SimpleDateFormat("MMMM yyyy", Locale.US).format(calendar.time)

private fun firstOfMonth(calendar: Calendar): Calendar =
    Calendar.getInstance(Locale.US).apply {
        clear()
        set(Calendar.YEAR, calendar.get(Calendar.YEAR))
        set(Calendar.MONTH, calendar.get(Calendar.MONTH))
        set(Calendar.DAY_OF_MONTH, 1)
    }

private fun shiftedMonth(calendar: Calendar, months: Int): Calendar =
    Calendar.getInstance(Locale.US).apply {
        clear()
        set(Calendar.YEAR, calendar.get(Calendar.YEAR))
        set(Calendar.MONTH, calendar.get(Calendar.MONTH) + months)
        set(Calendar.DAY_OF_MONTH, 1)
    }

private fun dayInMonth(calendar: Calendar, day: Int): Calendar =
    Calendar.getInstance(Locale.US).apply {
        clear()
        set(Calendar.YEAR, calendar.get(Calendar.YEAR))
        set(Calendar.MONTH, calendar.get(Calendar.MONTH))
        set(Calendar.DAY_OF_MONTH, day)
    }

/** Read-only field that opens a real calendar dialog; emits a validated `yyyy-MM-dd` value. */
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = {
                        visibleMonth = shiftedMonth(visibleMonth, -1)
                        selected = visibleMonth
                    }) { Text("Prev") }
                    Text(monthLabel(visibleMonth), style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = {
                        visibleMonth = shiftedMonth(visibleMonth, 1)
                        selected = visibleMonth
                    }) { Text("Next") }
                }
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
                                    onClick = { selected = dayInMonth(visibleMonth, dayNumber) },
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
