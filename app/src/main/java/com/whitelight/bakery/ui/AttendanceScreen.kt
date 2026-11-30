package com.whitelight.bakery.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.whitelight.bakery.state.BakeryAppState
import com.whitelight.bakery.theme.LightBlue

private val STATUSES = listOf("present", "late", "absent", "leave")

@Composable
fun AttendanceScreen(state: BakeryAppState) {
    var actionError by remember { mutableStateOf<String?>(null) }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        OutlinedTextField(
            value = state.attendanceDate,
            onValueChange = { state.updateAttendanceDate(it) },
            label = { Text("Work date (YYYY-MM-DD)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        )
        Text(
            text = "${state.attendance.size} record(s) on ${state.attendanceDate}. Records are immutable.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ErrorBanner(actionError)

        if (state.employees.isEmpty()) {
            EmptyState("No employees in this factory yet, so there is no attendance to record.")
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(state.employees, key = { it.id }) { employee ->
                    val recorded = state.attendance.firstOrNull { it.employeeId == employee.id }
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(text = employee.fullName, style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = if (recorded != null) "Recorded: ${recorded.status}" else "Not recorded yet",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(modifier = Modifier.padding(top = 8.dp)) {
                                STATUSES.forEach { status ->
                                    OutlinedButton(
                                        onClick = {
                                            state.markAttendance(employee, status) { error ->
                                                actionError = error
                                            }
                                        },
                                        enabled = recorded == null,
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            containerColor = if (recorded?.status == status) LightBlue else Color.Transparent,
                                        ),
                                        modifier = Modifier.padding(end = 4.dp),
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
