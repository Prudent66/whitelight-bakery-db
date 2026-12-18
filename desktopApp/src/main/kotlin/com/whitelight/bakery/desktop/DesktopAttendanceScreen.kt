package com.whitelight.bakery.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ButtonDefaults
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

private val DESKTOP_ATTENDANCE_STATUSES = listOf("present", "late", "absent", "leave")

/** Daily attendance capture for the selected factory scope. */
@Composable
fun DesktopAttendanceScreen(
    state: DesktopAppState,
    onNavigate: ((String, String?) -> Unit)? = null,
) {
    var actionError by remember { mutableStateOf<String?>(null) }

    BakeryLazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            DesktopPageHeader(
                eyebrow = "Workforce",
                title = "Attendance",
                subtitle = "Record daily attendance for the selected factory scope.",
            )
        }
        item {
            DesktopDatePickerField(
                value = state.attendanceDate,
                onValueChange = { date -> if (date.isNotBlank()) state.updateAttendanceDate(date) },
                label = "Work date",
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            DesktopErrorCard(actionError, onDismiss = { actionError = null })
        }
        if (state.employees.isEmpty()) {
            item {
                DesktopEmptyState("No employees in this factory scope, so there is no attendance to record.")
                if (onNavigate != null) {
                    TextButton(onClick = { onNavigate("Staff", null) }) { Text("Open Staff") }
                }
            }
        } else {
            items(state.employees, key = { it.id }) { employee ->
                val recorded = state.attendance.firstOrNull { it.employeeId == employee.id }
                DesktopSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                employee.fullName,
                                style = MaterialTheme.typography.titleMedium,
                                color = DesktopPrimary,
                                modifier = Modifier.weight(1f),
                            )
                            if (recorded != null) {
                                DesktopStatusPill(
                                    recorded.status.replaceFirstChar { it.uppercase() },
                                    when (recorded.status) {
                                        "present" -> DesktopStatusTone.POSITIVE
                                        "absent" -> DesktopStatusTone.DANGER
                                        "late", "leave" -> DesktopStatusTone.WARNING
                                        else -> DesktopStatusTone.NEUTRAL
                                    },
                                )
                            } else {
                                DesktopStatusPill("Not recorded", DesktopStatusTone.NEUTRAL)
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        DESKTOP_ATTENDANCE_STATUSES.chunked(2).forEach { statusRow ->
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
                                            containerColor = if (recorded?.status == status) {
                                                MaterialTheme.colorScheme.secondaryContainer
                                            } else {
                                                Color.Transparent
                                            },
                                            contentColor = if (recorded?.status == status) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.secondary,
                                        ),
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Text(status.replaceFirstChar { it.uppercase() })
                                    }
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                        }
                    }
                }
            }
        }
    }
}
