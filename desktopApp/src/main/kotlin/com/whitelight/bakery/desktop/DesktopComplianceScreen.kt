package com.whitelight.bakery.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.whitelight.bakery.shared.AppModules
import com.whitelight.bakery.shared.ASSIGNABLE_ROLES
import com.whitelight.bakery.shared.BakeryRole
import com.whitelight.bakery.shared.CompliancePenalty
import com.whitelight.bakery.shared.PenaltyRule
import com.whitelight.bakery.shared.label

private fun safeDesktopNumber(value: Double): Double = if (value.isFinite()) value else 0.0
private fun safeDesktopNumberText(value: Double): String = safeDesktopNumber(value).toString()
private fun safeDesktopModule(): String = AppModules.PENALTY_MODULES.firstOrNull() ?: "attendance"

private fun safeDesktopRole(id: String, fallback: BakeryRole): BakeryRole =
    ASSIGNABLE_ROLES.firstOrNull { it.name.equals(id, ignoreCase = true) } ?: fallback

/** Owner-only compliance controls: SLA/deduction rules and penalty review. */
@Composable
fun DesktopComplianceScreen(state: DesktopAppState) {
    val tabs = listOf("Rules", "Penalties")
    var tab by remember { mutableStateOf(0) }
    val safeTab = tab.coerceIn(tabs.indices)

    val inheritedHeader = LocalDesktopPageHeader.current
    CompositionLocalProvider(
        LocalDesktopPageHeader provides {
            inheritedHeader?.invoke()
            DesktopSubTabRow(
                selectedTabIndex = safeTab,
                tabs = tabs,
                onSelect = { tab = it.coerceIn(tabs.indices) },
            )
            Spacer(Modifier.height(8.dp))
        },
    ) {
        if (safeTab == 0) DesktopPenaltyRulesScreen(state) else DesktopPenaltiesScreen(state)
    }
}

@Composable
private fun DesktopPenaltyRulesScreen(state: DesktopAppState) {
    var factoryId by remember { mutableStateOf<String?>(null) }
    var role by remember { mutableStateOf<BakeryRole>(BakeryRole.STORE_KEEPER) }
    var module by remember { mutableStateOf(safeDesktopModule()) }
    var hours by remember { mutableStateOf("24") }
    var amount by remember { mutableStateOf("0") }
    var error by remember { mutableStateOf<String?>(null) }

    BakeryLazyColumn(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Column {
        Text("Deadline & deduction rules", style = MaterialTheme.typography.titleLarge, color = DesktopPrimary)
        Spacer(Modifier.height(8.dp))
        DesktopFormCard(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer, contentColor = DesktopPrimary),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        ) {
            Row(modifier = Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    DesktopPickerMenu(
                        "Factory",
                        listOf(Pair("", "All factories")) + state.factories.filter { it.isActive }.map { it.id to "${it.code} - ${it.name}" },
                        factoryId ?: "",
                    ) { factoryId = it.takeIf { value -> value.isNotBlank() } }
                    Spacer(Modifier.height(8.dp))
                    DesktopPickerMenu("Role", ASSIGNABLE_ROLES.map { it.name.lowercase() to it.label() }, role.name.lowercase()) {
                        role = safeDesktopRole(it, role)
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    DesktopPickerMenu("Module", AppModules.PENALTY_MODULES.map { it to it.replace('_', ' ') }, module) {
                        module = it.takeIf { value -> value.isNotBlank() } ?: safeDesktopModule()
                    }
                    Spacer(Modifier.height(8.dp))
                    DesktopDecimalTextField(value = hours, onValueChange = { hours = it }, label = "Deadline (hours)")
                }
                Column(modifier = Modifier.weight(1f)) {
                    DesktopDecimalTextField(value = amount, onValueChange = { amount = it }, label = "Deduction amount")
                    Spacer(Modifier.height(8.dp))
                    DesktopBakeryButton(
                        onClick = {
                            val h = hours.toDoubleOrNull()
                            val a = amount.toDoubleOrNull()
                            if (h == null || !h.isFinite() || h <= 0 || a == null || !a.isFinite() || a < 0) {
                                error = "Enter a positive deadline and a non-negative deduction."
                            } else {
                                state.createPenaltyRule(factoryId, role, module, h, a, true) { message ->
                                    error = message
                                    if (message == null) { hours = "24"; amount = "0" }
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                    ) {
                        Text("Save deadline rule", maxLines = 1, softWrap = false)
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }
            DesktopErrorCard(
                error,
                onDismiss = { error = null },
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }

        Spacer(Modifier.height(12.dp))
        Text("Configured rules (${state.penaltyRules.size})", style = MaterialTheme.typography.titleMedium, color = DesktopPrimary)
            }
        }
        if (state.penaltyRules.isEmpty()) {
            item { Text("No deadline rules configured yet.", color = DesktopMuted) }
        } else {
            items(state.penaltyRules.distinctBy { it.id }, key = { it.id }) { rule ->
                DesktopRuleRow(state, rule)
            }
        }
    }
}

@Composable
private fun DesktopRuleRow(state: DesktopAppState, rule: PenaltyRule) {
    var hours by remember(rule.id) { mutableStateOf(safeDesktopNumberText(rule.deadlineHours)) }
    var amount by remember(rule.id) { mutableStateOf(safeDesktopNumberText(rule.deductionAmount)) }
    var error by remember { mutableStateOf<String?>(null) }
    val factoryLabel = state.factories.firstOrNull { it.id == rule.factoryId }?.code ?: "All factories"

    DesktopSurfaceCard(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = DesktopWhite, contentColor = DesktopPrimary),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Row(modifier = Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(modifier = Modifier.weight(1f)) {
                Text("$factoryLabel | ${rule.role.label()} | ${rule.module}", style = MaterialTheme.typography.titleMedium, color = DesktopPrimary)
                DesktopErrorCard(error, onDismiss = { error = null })
            }
            OutlinedTextField(value = hours, onValueChange = { hours = it }, label = { Text("Hours") }, singleLine = true)
            OutlinedTextField(value = amount, onValueChange = { amount = it }, label = { Text("Deduction") }, singleLine = true)
            DesktopBakeryButton(onClick = {
                val h = hours.toDoubleOrNull()
                val a = amount.toDoubleOrNull()
                if (h == null || !h.isFinite() || h <= 0 || a == null || !a.isFinite() || a < 0) {
                    error = "Enter valid values."
                } else {
                    state.updatePenaltyRule(rule.id, h, a, rule.isActive) { error = it }
                }
            }) { Text("Save") }
            TextButton(onClick = {
                state.updatePenaltyRule(
                    rule.id,
                    safeDesktopNumber(rule.deadlineHours),
                    safeDesktopNumber(rule.deductionAmount),
                    !rule.isActive,
                ) { error = it }
            }) { Text(if (rule.isActive) "Disable" else "Enable") }
        }
    }
}

@Composable
private fun DesktopPenaltiesScreen(state: DesktopAppState) {
    var employeeId by remember { mutableStateOf<String?>(null) }
    var role by remember { mutableStateOf<BakeryRole>(BakeryRole.STORE_KEEPER) }
    var module by remember { mutableStateOf(safeDesktopModule()) }
    var notes by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    BakeryLazyColumn(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Column {
        Text("Penalty review", style = MaterialTheme.typography.titleLarge, color = DesktopPrimary)
        Spacer(Modifier.height(8.dp))
        if (state.employees.isEmpty()) {
            Text("No employees are available for penalty review.", color = DesktopMuted)
        } else {
            DesktopFormCard(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer, contentColor = DesktopPrimary),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            ) {
                Row(modifier = Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(modifier = Modifier.weight(1f)) {
                        DesktopPickerMenu("Employee", state.employees.map { it.id to "${it.employeeCode} - ${it.fullName}" }, employeeId) {
                            employeeId = it.takeIf { value -> value.isNotBlank() }
                        }
                        Spacer(Modifier.height(8.dp))
                        DesktopPickerMenu("Role", ASSIGNABLE_ROLES.map { it.name.lowercase() to it.label() }, role.name.lowercase()) {
                            role = safeDesktopRole(it, role)
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        DesktopPickerMenu("Module", AppModules.PENALTY_MODULES.map { it to it.replace('_', ' ') }, module) {
                            module = it.takeIf { value -> value.isNotBlank() } ?: safeDesktopModule()
                        }
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes (optional)") }, modifier = Modifier.fillMaxWidth())
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        DesktopBakeryButton(onClick = {
                            val selectedId = employeeId
                            val employee = selectedId?.let { id -> state.employees.firstOrNull { it.id == id } }
                            if (employee == null) {
                                error = "Choose an employee."
                            } else {
                                state.evaluatePenalty(employee.id, role, module, notes.takeIf { it.isNotBlank() }) { message ->
                                    error = message
                                    if (message == null) notes = ""
                                }
                            }
                        }) { Text("Record penalty") }
                    }
                }
                DesktopErrorCard(
                    error,
                    onDismiss = { error = null },
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        Text("Recorded penalties (${state.penalties.size})", style = MaterialTheme.typography.titleMedium, color = DesktopPrimary)
            }
        }
        if (state.penalties.isEmpty()) {
            item { Text("No penalties recorded yet.", color = DesktopMuted) }
        } else {
            items(state.penalties.distinctBy { it.id }, key = { it.id }) { penalty ->
                DesktopPenaltyRow(state, penalty)
            }
        }
    }
}

@Composable
private fun DesktopPenaltyRow(state: DesktopAppState, penalty: CompliancePenalty) {
    var amount by remember(penalty.id) { mutableStateOf(safeDesktopNumberText(penalty.deductionAmount)) }
    var runId by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val employeeLabel = state.employees.firstOrNull { it.id == penalty.employeeId }?.fullName
        ?: penalty.employeeId.take(8).ifBlank { "Unknown employee" }
    val draftRuns = state.companyRuns.filter { it.status == "draft" }

    DesktopSurfaceCard(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = DesktopWhite, contentColor = DesktopPrimary),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Row(modifier = Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(modifier = Modifier.weight(1f)) {
                Text("$employeeLabel | ${penalty.module} | ${penalty.status}", style = MaterialTheme.typography.titleMedium, color = DesktopPrimary)
                Text(
                    "Deduction ${money(safeDesktopNumber(penalty.deductionAmount))} | Due ${penalty.dueAt ?: "-"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = DesktopPrimary,
                )
                DesktopErrorCard(error, onDismiss = { error = null })
            }
            if (penalty.status == "pending") {
                OutlinedTextField(value = amount, onValueChange = { amount = it }, label = { Text("Adjust") }, singleLine = true)
                DesktopBakeryButton(onClick = {
                    val value = amount.toDoubleOrNull()
                    if (value == null || !value.isFinite() || value < 0) error = "Enter a non-negative deduction."
                    else state.adjustPenaltyDeduction(penalty.id, value) { error = it }
                }) { Text("Adjust") }
                TextButton(onClick = { state.waivePenalty(penalty.id, "Waived by owner") { error = it } }) { Text("Waive") }
                Column {
                    DesktopPickerMenu("Draft payroll", draftRuns.map { it.id to "${it.periodMonth} (draft)" }, runId) {
                        runId = it.takeIf { value -> value.isNotBlank() }
                    }
                    DesktopBakeryButton(onClick = {
                        val selectedRun = runId
                        if (selectedRun == null || draftRuns.none { it.id == selectedRun }) {
                            error = "Choose a draft payroll run."
                        } else {
                            state.applyPenaltyToPayroll(penalty.id, selectedRun) { error = it }
                        }
                    }) { Text("Apply") }
                }
            }
        }
    }
}
