package com.whitelight.bakery.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.whitelight.bakery.state.BakeryAppState
import com.whitelight.bakery.theme.LightBlue

private val STATUSES = listOf("present", "late", "absent", "leave")
private val DATE_PATTERN = Regex("\\d{4}-\\d{2}-\\d{2}")

@Composable
fun AttendanceScreen(state: BakeryAppState) {
    var actionError by remember { mutableStateOf<String?>(null) }
    var dateDraft by remember(state.attendanceDate) { mutableStateOf(state.attendanceDate) }
    var committedDate by remember(state.attendanceDate) { mutableStateOf(state.attendanceDate) }
    val focusManager = LocalFocusManager.current

    fun commitDate() {
        if (DATE_PATTERN.matches(dateDraft) && dateDraft != committedDate) {
            committedDate = dateDraft
            state.updateAttendanceDate(dateDraft)
        }
    }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        PageHeader(
            eyebrow = "Workforce",
            title = "Attendance",
            subtitle = "Records are append-only and cannot be edited after posting.",
            action = { StatusPill("${state.attendance.size} recorded", StatusTone.INFO) },
        )
        OutlinedTextField(
            value = dateDraft,
            onValueChange = {
                dateDraft = it
                if (DATE_PATTERN.matches(it)) commitDate()
            },
            label = { Text("Work date (YYYY-MM-DD)") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Text,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(
                onDone = {
                    focusManager.clearFocus()
                    commitDate()
                },
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        ErrorBanner(actionError)

        if (state.employees.isEmpty()) {
            EmptyState("No employees in this factory yet, so there is no attendance to record.")
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(state.employees, key = { it.id }) { employee ->
                    val recorded = state.attendance.firstOrNull { it.employeeId == employee.id }
                    SurfaceCard(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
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
