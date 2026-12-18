package com.whitelight.bakery.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import com.whitelight.bakery.state.BakeryAppState
import com.whitelight.bakery.theme.LightBlue

private val STATUSES = listOf("present", "late", "absent", "leave")

@Composable
fun AttendanceScreen(
    state: BakeryAppState,
    onNavigate: ((String, String?) -> Unit)? = null,
) {
    var actionError by remember { mutableStateOf<String?>(null) }

    fun selectDate(date: String) {
        if (date.isBlank()) return
        state.updateAttendanceDate(date)
    }

    BakeryLazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            BakeryDatePickerField(
                value = state.attendanceDate,
                onValueChange = { selectDate(it) },
                label = "Work date",
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            ErrorBanner(actionError, onDismiss = { actionError = null })
        }

        if (state.employees.isEmpty()) {
            item {
                EmptyState("No employees in this factory yet, so there is no attendance to record.")
                if (onNavigate != null) {
                    TextButton(onClick = { onNavigate("Staff", null) }) { Text("Open Staff") }
                }
            }
        } else {
            items(state.employees, key = { it.id }) { employee ->
                    val recorded = state.attendance.firstOrNull { it.employeeId == employee.id }
                    SurfaceCard(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = employee.fullName,
                                    style = MaterialTheme.typography.titleMedium,
                                    modifier = Modifier.weight(1f),
                                )
                                if (recorded != null) {
                                    StatusPill(
                                        recorded.status.replaceFirstChar { it.uppercase() },
                                        when (recorded.status) {
                                            "present" -> StatusTone.POSITIVE
                                            "absent" -> StatusTone.DANGER
                                            "late", "leave" -> StatusTone.WARNING
                                            else -> StatusTone.NEUTRAL
                                        },
                                    )
                                } else {
                                    StatusPill("Not recorded", StatusTone.NEUTRAL)
                                }
                            }
                            Column(
                                modifier = Modifier.padding(top = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                STATUSES.chunked(2).forEach { statusRow ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        statusRow.forEach { status ->
                                            OutlinedButton(
                                                onClick = {
                                                    state.markAttendance(employee, status) { error ->
                                                        actionError = error
                                                    }
                                                },
                                                enabled = recorded == null,
                                                colors = ButtonDefaults.outlinedButtonColors(
                                                    containerColor = if (recorded?.status == status) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                                                    contentColor = if (recorded?.status == status) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.secondary,
                                                ),
                                                modifier = Modifier.weight(1f),
                                            ) {
                                                Text(status.replaceFirstChar { it.uppercase() })
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
    }
}
