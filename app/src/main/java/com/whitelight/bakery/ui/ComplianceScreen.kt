package com.whitelight.bakery.ui

import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.lazy.stickyHeader
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.whitelight.bakery.shared.AppModules
import com.whitelight.bakery.shared.ASSIGNABLE_ROLES
import com.whitelight.bakery.shared.BakeryRole
import com.whitelight.bakery.shared.CompliancePenalty
import com.whitelight.bakery.shared.PenaltyRule
import com.whitelight.bakery.shared.label
import com.whitelight.bakery.state.BakeryAppState
import com.whitelight.bakery.theme.BrandPrimary
import com.whitelight.bakery.theme.White

private fun safeNumber(value: Double): Double = if (value.isFinite()) value else 0.0
private fun safeNumberText(value: Double): String = safeNumber(value).toString()
private fun safeModule(): String = AppModules.PENALTY_MODULES.firstOrNull() ?: "attendance"

private fun safeRole(id: String, fallback: BakeryRole): BakeryRole =
    ASSIGNABLE_ROLES.firstOrNull { it.name.equals(id, ignoreCase = true) } ?: fallback

/** Owner-only compliance controls: SLA/deduction rules and penalty review. */
@Composable
fun ComplianceScreen(state: BakeryAppState) {
    val tabs = listOf("Rules", "Penalties")
    var tab by remember { mutableStateOf(0) }
    val safeTab = tab.coerceIn(tabs.indices)

    if (safeTab == 0) {
        PenaltyRulesScreen(
            state = state,
            tabs = tabs,
            selectedTab = safeTab,
            onSelectTab = { tab = it.coerceIn(tabs.indices) },
        )
    } else {
        PenaltiesScreen(
            state = state,
            tabs = tabs,
            selectedTab = safeTab,
            onSelectTab = { tab = it.coerceIn(tabs.indices) },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PenaltyRulesScreen(
    state: BakeryAppState,
    tabs: List<String>,
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
) {
    var factoryId by remember { mutableStateOf<String?>(null) }
    var role by remember { mutableStateOf<BakeryRole>(BakeryRole.STORE_KEEPER) }
    var module by remember { mutableStateOf(safeModule()) }
    var hours by rememberSaveable { mutableStateOf("24") }
    var amount by rememberSaveable { mutableStateOf("0") }
    var error by remember { mutableStateOf<String?>(null) }

    // Single outer list for the whole Rules tab; the tab row is a sticky header.
    BakeryLazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        stickyHeader {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.background,
            ) {
                SubTabRow(
                    selectedTabIndex = selectedTab,
                    tabs = tabs,
                    onSelect = onSelectTab,
                )
            }
        }
        item {
            Column {
        BakeryFormCard(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("New deadline rule", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                PickerMenu(
                    label = "Factory",
                    options = listOf(Pair("", "All factories")) +
                        state.factories.filter { it.isActive }.map { it.id to "${it.code} - ${it.name}" },
                    selectedId = factoryId ?: "",
                    onSelect = { factoryId = it.takeIf { value -> value.isNotBlank() } },
                )
                Spacer(Modifier.height(8.dp))
                RolePicker(role) { role = it }
                Spacer(Modifier.height(8.dp))
                PickerMenu(
                    label = "Module",
                    options = AppModules.PENALTY_MODULES.map { it to it.replace('_', ' ') },
                    selectedId = module,
                    onSelect = { module = it.takeIf { value -> value.isNotBlank() } ?: safeModule() },
                )
                Spacer(Modifier.height(8.dp))
                DecimalTextField(value = hours, onValueChange = { hours = it }, label = "Deadline (hours)", modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                DecimalTextField(value = amount, onValueChange = { amount = it }, label = "Deduction amount", modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                ErrorBanner(error, onDismiss = { error = null })
                Button(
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
                        containerColor = BrandPrimary,
                        contentColor = White,
                    ),
                ) {
                    Text(text = "Save deadline rule", maxLines = 1, softWrap = false)
                }
                Spacer(Modifier.height(12.dp))
            }
        }

        Spacer(Modifier.height(12.dp))
        Text("Configured rules (${state.penaltyRules.size})", style = MaterialTheme.typography.titleMedium)
            }
        }
        if (state.penaltyRules.isEmpty()) {
            item { EmptyState("No deadline rules configured yet.") }
        } else {
            items(state.penaltyRules.distinctBy { it.id }, key = { it.id }) { rule ->
                RuleRow(state, rule)
            }
        }
    }
}

@Composable
private fun RuleRow(state: BakeryAppState, rule: PenaltyRule) {
    var hours by rememberSaveable(rule.id) { mutableStateOf(safeNumberText(rule.deadlineHours)) }
    var amount by rememberSaveable(rule.id) { mutableStateOf(safeNumberText(rule.deductionAmount)) }
    var error by remember { mutableStateOf<String?>(null) }
    val factoryLabel = state.factories.firstOrNull { it.id == rule.factoryId }?.code ?: "All factories"

    SurfaceCard(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text("$factoryLabel  |  ${rule.role.label()}  |  ${rule.module}", style = MaterialTheme.typography.titleMedium)
            Row {
                DecimalTextField(value = hours, onValueChange = { hours = it }, label = "Hours", modifier = Modifier.weight(1f))
                Spacer(Modifier.weight(0.2f))
                DecimalTextField(value = amount, onValueChange = { amount = it }, label = "Deduction", modifier = Modifier.weight(1f))
            }
            ErrorBanner(error, onDismiss = { error = null })
            Row {
                Button(onClick = {
                    val h = hours.toDoubleOrNull()
                    val a = amount.toDoubleOrNull()
                    if (h == null || !h.isFinite() || h <= 0 || a == null || !a.isFinite() || a < 0) {
                        error = "Enter a positive deadline and a non-negative deduction."
                    } else {
                        state.updatePenaltyRule(rule.id, h, a, rule.isActive) { error = it }
                    }
                }) { Text("Save") }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = {
                    state.updatePenaltyRule(
                        rule.id,
                        safeNumber(rule.deadlineHours),
                        safeNumber(rule.deductionAmount),
                        !rule.isActive,
                    ) { error = it }
                }) { Text(if (rule.isActive) "Disable" else "Enable") }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PenaltiesScreen(
    state: BakeryAppState,
    tabs: List<String>,
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
) {
    var employeeId by remember { mutableStateOf<String?>(null) }
    var role by remember { mutableStateOf<BakeryRole>(BakeryRole.STORE_KEEPER) }
    var module by remember { mutableStateOf(safeModule()) }
    var notes by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    // Single outer list for the whole Penalties tab; the tab row is sticky.
    BakeryLazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        stickyHeader {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.background,
            ) {
                SubTabRow(
                    selectedTabIndex = selectedTab,
                    tabs = tabs,
                    onSelect = onSelectTab,
                )
            }
        }
        item {
            Column {
        if (state.employees.isEmpty()) {
            EmptyState("No employees are available for penalty review.")
        } else {
            BakeryFormCard(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Record a missed data-entry window", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    PickerMenu(
                        label = "Employee",
                        options = state.employees.map { it.id to "${it.employeeCode} - ${it.fullName}" },
                        selectedId = employeeId,
                        onSelect = { employeeId = it.takeIf { value -> value.isNotBlank() } },
                    )
                    Spacer(Modifier.height(8.dp))
                    RolePicker(role) { role = it }
                    Spacer(Modifier.height(8.dp))
                    PickerMenu(
                        label = "Module",
                        options = AppModules.PENALTY_MODULES.map { it to it.replace('_', ' ') },
                        selectedId = module,
                        onSelect = { module = it.takeIf { value -> value.isNotBlank() } ?: safeModule() },
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes (optional)") }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    ErrorBanner(error, onDismiss = { error = null })
                    Button(onClick = {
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
        }

        Spacer(Modifier.height(12.dp))
        Text("Penalties (${state.penalties.size})", style = MaterialTheme.typography.titleMedium)
            }
        }
        if (state.penalties.isEmpty()) {
            item { EmptyState("No penalties recorded yet.") }
        } else {
            items(state.penalties.distinctBy { it.id }, key = { it.id }) { penalty ->
                PenaltyRow(state, penalty)
            }
        }
    }
}

@Composable
private fun PenaltyRow(state: BakeryAppState, penalty: CompliancePenalty) {
    var amount by remember(penalty.id) { mutableStateOf(safeNumberText(penalty.deductionAmount)) }
    var runId by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val employeeLabel = state.employees.firstOrNull { it.id == penalty.employeeId }?.fullName
        ?: penalty.employeeId.take(8).ifBlank { "Unknown employee" }
    val draftRuns = state.payrollRuns.filter { it.status == "draft" }

    SurfaceCard(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text("$employeeLabel  |  ${penalty.module}  |  ${penalty.status}", style = MaterialTheme.typography.titleMedium)
            Text("Deduction ${money(safeNumber(penalty.deductionAmount))}  |  Due ${penalty.dueAt ?: "-"}", style = MaterialTheme.typography.bodySmall)
            if (penalty.status == "pending") {
                DecimalTextField(value = amount, onValueChange = { amount = it }, label = "Adjust deduction", modifier = Modifier.fillMaxWidth())
                ErrorBanner(error, onDismiss = { error = null })
                Row {
                    Button(onClick = {
                        val value = amount.toDoubleOrNull()
                        if (value == null || !value.isFinite() || value < 0) error = "Enter a non-negative deduction."
                        else state.adjustPenaltyDeduction(penalty.id, value) { error = it }
                    }) { Text("Adjust") }
                    TextButton(onClick = { state.waivePenalty(penalty.id, "Waived by owner") { error = it } }) { Text("Waive") }
                }
                PickerMenu(
                    label = "Draft payroll",
                    options = draftRuns.map { it.id to "${it.periodMonth} (draft)" },
                    selectedId = runId,
                    onSelect = { runId = it.takeIf { value -> value.isNotBlank() } },
                )
                Button(onClick = {
                    val selectedRun = runId
                    if (selectedRun == null || draftRuns.none { it.id == selectedRun }) {
                        error = "Choose a draft payroll run."
                    } else {
                        state.applyPenaltyToPayroll(penalty.id, selectedRun) { error = it }
                    }
                }) { Text("Apply to payroll") }
            }
        }
    }
}

@Composable
private fun RolePicker(role: BakeryRole, onSelect: (BakeryRole) -> Unit) {
    PickerMenu(
        label = "Role",
        options = ASSIGNABLE_ROLES.map { it.name.lowercase() to it.label() },
        selectedId = role.name.lowercase(),
        onSelect = { id -> onSelect(safeRole(id, role)) },
    )
}
