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
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.whitelight.bakery.state.BakeryAppState

@Composable
fun PayrollScreen(
    state: BakeryAppState,
    onNavigate: ((String, String?) -> Unit)? = null,
) {
    var actionError by remember { mutableStateOf<String?>(null) }
    var showCreateForm by remember { mutableStateOf(false) }
    var formFactoryId by remember {
        mutableStateOf(state.selectedFactoryId ?: state.factories.singleOrNull()?.id)
    }
    var formError by remember { mutableStateOf<String?>(null) }
    val monthLabel = state.payrollMonth.take(7)

    BakeryLazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Column {
        BakeryMonthPickerField(
            value = monthLabel,
            onValueChange = { value ->
                if (value.length == 7 && value != monthLabel) state.updatePayrollMonth(value)
            },
            label = "Period month",
            modifier = Modifier.fillMaxWidth(),
        )
        ErrorBanner(actionError, onDismiss = { actionError = null })

        if (state.canCreatePayrollRun) {
            Button(onClick = { showCreateForm = !showCreateForm }) {
                Text(if (showCreateForm) "Hide payroll form" else "Create payroll run")
            }
            if (showCreateForm) {
                Spacer(Modifier.height(8.dp))
                val activeEmployees = state.employees.filter {
                    it.factoryId == formFactoryId && it.status == "active"
                }
                BakeryFormCard(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("New payroll run for $monthLabel", style = MaterialTheme.typography.titleMedium)
                        if (state.isOwner) {
                            Spacer(Modifier.height(8.dp))
                            PickerMenu(
                                label = "Factory",
                                options = state.factories.filter { it.isActive }
                                    .map { it.id to "${it.code} - ${it.name}" },
                                selectedId = formFactoryId,
                                onSelect = { formFactoryId = it },
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "${activeEmployees.size} active employee(s) will receive a draft payroll line " +
                                "based on their base salary.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (activeEmployees.isEmpty()) {
                            Text(
                                "No active employees in this factory yet. Add staff (with a base salary) before creating payroll.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (onNavigate != null) {
                                TextButton(onClick = { onNavigate("Staff", null) }) { Text("Open Staff") }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        ErrorBanner(formError, onDismiss = { formError = null })
                        Button(
                            onClick = {
                                if (formFactoryId == null) {
                                    formError = "Choose the factory for this payroll run."
                                } else if (activeEmployees.isEmpty()) {
                                    formError = "Add active employees before creating a payroll run."
                                } else if (
                                    state.payrollRuns.any {
                                        it.factoryId == formFactoryId &&
                                            it.periodMonth.take(7) == monthLabel
                                    }
                                ) {
                                    formError = "A payroll run already exists for this factory and month."
                                } else {
                                    state.createPayrollRun(
                                        factoryId = formFactoryId!!,
                                        periodMonth = state.payrollMonth,
                                        employees = activeEmployees,
                                    ) { error ->
                                        formError = error
                                        if (error == null) showCreateForm = false
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("Create draft payroll run") }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }

            }
        }
        if (state.payrollRuns.isEmpty()) {
            item {
                Column {
                    EmptyState("No payroll runs for $monthLabel. Runs are created with status draft; nothing is marked paid automatically.")
                    if (state.canCreatePayrollRun) {
                        TextButton(onClick = { showCreateForm = true }) { Text("Create payroll run") }
                    }
                    if (state.employees.none { it.status == "active" } && onNavigate != null) {
                        TextButton(onClick = { onNavigate("Staff", null) }) { Text("Open Staff") }
                    }
                }
            }
        } else {
            items(state.payrollRuns.distinctBy { it.id }, key = { it.id }) { run ->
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
