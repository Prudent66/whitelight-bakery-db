package com.whitelight.bakery.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Read-only staff directory for the owner dashboard. */
@Composable
fun DesktopStaffScreen(
    state: DesktopAppState,
    onNavigate: ((String, String?) -> Unit)? = null,
) {
    var query by remember { mutableStateOf("") }
    val employees = state.employees.filter {
        it.fullName.contains(query, ignoreCase = true) ||
            it.employeeCode.contains(query, ignoreCase = true) ||
            it.roleTitle.contains(query, ignoreCase = true)
    }

    fun factoryLabel(id: String): String =
        state.factories.firstOrNull { it.id == id }?.code ?: id.take(8)

    BakeryLazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            DesktopPageHeader(
                eyebrow = "Workforce",
                title = "Staff",
                subtitle = "Employees in the selected factory scope.",
            )
        }
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("Search staff") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(4.dp))
        }
        if (employees.isEmpty()) {
            item {
                DesktopEmptyState("No employees in this factory scope yet.")
                if (onNavigate != null) {
                    TextButton(onClick = { onNavigate("Users", null) }) { Text("Open Users") }
                }
            }
        } else {
            items(employees, key = { it.id }) { employee ->
                DesktopSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "${employee.employeeCode}  -  ${employee.fullName}",
                                style = MaterialTheme.typography.titleMedium,
                                color = DesktopPrimary,
                                modifier = Modifier.weight(1f),
                            )
                            DesktopStatusPill(
                                employee.status.replaceFirstChar { it.uppercase() },
                                if (employee.status == "active") {
                                    DesktopStatusTone.POSITIVE
                                } else {
                                    DesktopStatusTone.WARNING
                                },
                            )
                        }
                        Text(employee.roleTitle, style = MaterialTheme.typography.bodyMedium, color = DesktopPrimary)
                        Text(
                            "Factory: ${factoryLabel(employee.factoryId)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = DesktopMuted,
                        )
                        Text(
                            "Status: ${employee.status}" + (employee.phone?.let { "  |  $it" } ?: ""),
                            style = MaterialTheme.typography.bodySmall,
                            color = DesktopMuted,
                        )
                        Text(
                            "Base salary: ${money(employee.baseSalary)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = DesktopMuted,
                        )
                    }
                }
            }
        }
    }
}
