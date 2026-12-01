package com.whitelight.bakery.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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

/** Owner-only compliance controls: SLA/deduction rules and penalty review. */
@Composable
fun DesktopComplianceScreen(state: DesktopAppState) {
    var tab by remember { mutableStateOf(0) }
    val tabs = listOf("Rules", "Penalties")
    Column(modifier = Modifier.fillMaxSize()) {
        DesktopSubTabRow(selectedTabIndex = tab, tabs = tabs, onSelect = { tab = it })
        if (tab == 0) DesktopPenaltyRulesScreen(state) else DesktopPenaltiesScreen(state)
    }
}

@Composable
private fun DesktopPenaltyRulesScreen(state: DesktopAppState) {
    var factoryId by remember { mutableStateOf<String?>(null) }
    var role by remember { mutableStateOf<BakeryRole>(BakeryRole.STORE_KEEPER) }
    var module by remember { mutableStateOf(AppModules.PENALTY_MODULES.first()) }
    var hours by remember { mutableStateOf("24") }
    var amount by remember { mutableStateOf("0") }
    var error by remember { mutableStateOf<String?>(null) }

    Column(modifier = Modifier.fillMaxSize().padding(32.dp)) {
        Text("Deadline & deduction rules", style = MaterialTheme.typography.titleLarge, color = DesktopPrimary)
        Spacer(Modifier.height(8.dp))
        DesktopSurfaceCard(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = DesktopLightBlue, contentColor = DesktopPrimary),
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
                        role = ASSIGNABLE_ROLES.first { r -> r.name.lowercase() == it }
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    DesktopPickerMenu("Module", AppModules.PENALTY_MODULES.map { it to it }, module) { module = it }
                    Spacer(Modifier.height(8.dp))
                    DesktopDecimalTextField(value = hours, onValueChange = { hours = it }, label = "Deadline (hours)")
                }
                Column(modifier = Modifier.weight(1f)) {
                    DesktopDecimalTextField(value = amount, onValueChange = { amount = it }, label = "Deduction amount")
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = {
                            val h = hours.toDoubleOrNull()
                            val a = amount.toDoubleOrNull()
                            if (h == null || h <= 0 || a == null || a < 0) {
                                error = "Enter a positive deadline and a non-negative deduction."
                            } else {
                                state.createPenaltyRule(factoryId, role, module, h, a, true) { message ->
                                    error = message
                                    if (message == null) { hours = "24"; amount = "0" }
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = DesktopPrimary,
                            contentColor = DesktopWhite,
                        ),
                    ) {
                        Text("Save deadline rule")
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }
            if (error != null) {
                Text(error ?: "", color = DesktopDanger, modifier = Modifier.padding(horizontal = 16.dp))
            }
        }

        Spacer(Modifier.height(12.dp))
        Text("Configured rules (${state.penaltyRules.size})", style = MaterialTheme.typography.titleMedium, color = DesktopPrimary)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(state.penaltyRules, key = { it.id }) { rule ->
                DesktopRuleRow(state, rule)
            }
        }
    }
}

@Composable
private fun DesktopRuleRow(state: DesktopAppState, rule: PenaltyRule) {
    var hours by remember(rule.id) { mutableStateOf(rule.deadlineHours.toString()) }
    var amount by remember(rule.id) { mutableStateOf(rule.deductionAmount.toString()) }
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
                if (error != null) Text(error ?: "", color = DesktopDanger)
            }
            OutlinedTextField(value = hours, onValueChange = { hours = it }, label = { Text("Hours") }, singleLine = true)
            OutlinedTextField(value = amount, onValueChange = { amount = it }, label = { Text("Deduction") }, singleLine = true)
            Button(onClick = {
                val h = hours.toDoubleOrNull()
                val a = amount.toDoubleOrNull()
                if (h == null || h <= 0 || a == null || a < 0) error = "Enter valid values."
                else state.updatePenaltyRule(rule.id, h, a, rule.isActive) { error = it }
            }) { Text("Save") }
            TextButton(onClick = {
                state.updatePenaltyRule(rule.id, rule.deadlineHours, rule.deductionAmount, !rule.isActive) { error = it }
            }) { Text(if (rule.isActive) "Disable" else "Enable") }
        }
    }
}

@Composable
private fun DesktopPenaltiesScreen(state: DesktopAppState) {
    var employeeId by remember { mutableStateOf<String?>(null) }
    var role by remember { mutableStateOf<BakeryRole>(BakeryRole.STORE_KEEPER) }
    var module by remember { mutableStateOf(AppModules.PENALTY_MODULES.first()) }
    var notes by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    Column(modifier = Modifier.fillMaxSize().padding(32.dp)) {
        Text("Penalty review", style = MaterialTheme.typography.titleLarge, color = DesktopPrimary)
        Spacer(Modifier.height(8.dp))
        DesktopSurfaceCard(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = DesktopLightBlue, contentColor = DesktopPrimary),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        ) {
            Row(modifier = Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    DesktopPickerMenu("Employee", state.employees.map { it.id to "${it.employeeCode} - ${it.fullName}" }, employeeId) { employeeId = it }
                    Spacer(Modifier.height(8.dp))
                    DesktopPickerMenu("Role", ASSIGNABLE_ROLES.map { it.name.lowercase() to it.label() }, role.name.lowercase()) {
                        role = ASSIGNABLE_ROLES.first { r -> r.name.lowercase() == it }
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    DesktopPickerMenu("Module", AppModules.PENALTY_MODULES.map { it to it }, module) { module = it }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes (optional)") }, modifier = Modifier.fillMaxWidth())
                }
                Column(modifier = Modifier.weight(1f)) {
                    Button(onClick = {
                        if (employeeId == null) error = "Choose an employee."
                        else state.evaluatePenalty(employeeId!!, role, module, notes.takeIf { it.isNotBlank() }) { message ->
                            error = message
                            if (message == null) notes = ""
                        }
                    }) { Text("Record penalty") }
                }
            }
            if (error != null) Text(error ?: "", color = DesktopDanger, modifier = Modifier.padding(horizontal = 16.dp))
        }

        Spacer(Modifier.height(12.dp))
        Text("Recorded penalties (${state.penalties.size})", style = MaterialTheme.typography.titleMedium, color = DesktopPrimary)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(state.penalties, key = { it.id }) { penalty ->
                DesktopPenaltyRow(state, penalty)
            }
        }
    }
}

@Composable
private fun DesktopPenaltyRow(state: DesktopAppState, penalty: CompliancePenalty) {
    var amount by remember(penalty.id) { mutableStateOf(penalty.deductionAmount.toString()) }
    var runId by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val employee = state.employees.firstOrNull { it.id == penalty.employeeId }
    val draftRuns = state.companyRuns.filter { it.status == "draft" }

    DesktopSurfaceCard(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = DesktopWhite, contentColor = DesktopPrimary),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Row(modifier = Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(modifier = Modifier.weight(1f)) {
                Text("${employee?.fullName ?: penalty.employeeId.take(8)} | ${penalty.module} | ${penalty.status}", style = MaterialTheme.typography.titleMedium, color = DesktopPrimary)
                Text("Deduction ${money(penalty.deductionAmount)} | Due ${penalty.dueAt ?: "-"}", style = MaterialTheme.typography.bodySmall, color = DesktopPrimary)
                if (error != null) Text(error ?: "", color = DesktopDanger)
            }
            if (penalty.status == "pending") {
                OutlinedTextField(value = amount, onValueChange = { amount = it }, label = { Text("Adjust") }, singleLine = true)
                Button(onClick = {
                    val value = amount.toDoubleOrNull()
                    if (value == null || value < 0) error = "Enter a non-negative deduction."
                    else state.adjustPenaltyDeduction(penalty.id, value) { error = it }
                }) { Text("Adjust") }
                TextButton(onClick = { state.waivePenalty(penalty.id, "Waived by owner") { error = it } }) { Text("Waive") }
                Column {
                    DesktopPickerMenu("Draft payroll", draftRuns.map { it.id to "${it.periodMonth} (draft)" }, runId) { runId = it }
                    Button(onClick = {
                        if (runId == null) error = "Choose a draft payroll run."
                        else state.applyPenaltyToPayroll(penalty.id, runId!!) { error = it }
                    }) { Text("Apply") }
                }
            }
        }
    }
}
