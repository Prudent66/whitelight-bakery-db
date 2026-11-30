package com.whitelight.bakery.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.whitelight.bakery.state.BakeryAppState

@Composable
fun StaffListScreen(state: BakeryAppState) {
    var query by remember { mutableStateOf("") }
    val employees = state.employees.filter {
        it.fullName.contains(query, ignoreCase = true) ||
            it.employeeCode.contains(query, ignoreCase = true) ||
            it.roleTitle.contains(query, ignoreCase = true)
    }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        PageHeader(
            eyebrow = "Workforce",
            title = "Staff",
            subtitle = "Employees visible in the current factory scope.",
            action = { StatusPill("${employees.size} in view", StatusTone.INFO) },
        )
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("Search staff") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        if (employees.isEmpty()) {
            EmptyState("No employees yet. Add staff from the web admin or Supabase table editor.")
        } else {
            LazyColumn(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                items(employees, key = { it.id }) { employee ->
                    SurfaceCard(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                Text(
                                    text = "${employee.employeeCode}  -  ${employee.fullName}",
                                    style = MaterialTheme.typography.titleMedium,
                                    modifier = Modifier.weight(1f),
                                )
                                StatusPill(
                                    employee.status.replaceFirstChar { it.uppercase() },
                                    if (employee.status == "active") StatusTone.POSITIVE else StatusTone.WARNING,
                                )
                            }
                            Text(text = employee.roleTitle, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = "Status: ${employee.status}" +
                                    (employee.phone?.let { "  |  $it" } ?: ""),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "Base salary: ${money(employee.baseSalary)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}
