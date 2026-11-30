package com.whitelight.bakery.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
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
fun PayrollScreen(state: BakeryAppState) {
    var actionError by remember { mutableStateOf<String?>(null) }
    val monthLabel = state.payrollMonth.take(7)

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        OutlinedTextField(
            value = monthLabel,
            onValueChange = { state.updatePayrollMonth(it) },
            label = { Text("Period month (YYYY-MM)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        )
        ErrorBanner(actionError)

        if (state.payrollRuns.isEmpty()) {
            EmptyState("No payroll runs for $monthLabel. Runs are created with status draft; nothing is marked paid automatically.")
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(state.payrollRuns, key = { it.id }) { run ->
                    val items = state.payrollItems.filter { it.payrollRunId == run.id }
                    val netTotal = items.sumOf { it.netPay }
                    SurfaceCard(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = run.periodMonth.take(7),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(text = "Status: ${run.status}", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = "${items.size} staff  |  Net pay: ${money(netTotal)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(8.dp))
                            Row {
                                items.take(3).forEach { item ->
                                    Text(
                                        text = "Net ${money(item.netPay)}  ",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                                if (items.size > 3) {
                                    Text("+${items.size - 3} more", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                            if (run.status == "draft" && state.canApprovePayroll) {
                                Spacer(Modifier.height(8.dp))
                                Button(onClick = {
                                    state.approvePayrollRun(run.id) { error -> actionError = error }
                                }) {
                                    Text("Approve run")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
