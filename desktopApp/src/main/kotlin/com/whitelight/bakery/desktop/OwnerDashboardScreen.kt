package com.whitelight.bakery.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties
import java.text.NumberFormat
import java.util.Locale

/** Reached only through OwnerAccessGate for a signed-in owner. */
@Composable
fun OwnerDashboardScreen(
    state: DesktopAppState,
    onOpenModule: (String, String?) -> Unit = { _, _ -> },
    onSignOut: () -> Unit,
    revealToken: Int = 0,
    counterToken: Int = 0,
) {
    var expanded by remember { mutableStateOf(false) }
    val selected = state.factories.firstOrNull { it.id == state.selectedFactoryId }
    val scopeLabel = if (state.selectedFactoryId == null) {
        "All Factories"
    } else {
        "${selected?.code ?: ""} - ${selected?.name ?: "Unknown"}"
    }
    val selectedRuns = state.companyRuns.filter { it.periodMonth.take(7) == state.payrollMonth }
    val latestPeriod = selectedRuns.maxByOrNull { it.periodMonth }?.periodMonth?.take(7) ?: "no runs yet"
    val selectedRunIds = selectedRuns.map { it.id }.toSet()
    val activeStaff = state.companyEmployees.count { it.status == "active" }
    val companyNet = state.companyItems.filter { it.payrollRunId in selectedRunIds }.sumOf { it.netPay }
    val factoriesCount = rememberAnimatedCount(state.factories.size, counterToken)
    val staffCount = rememberAnimatedCount(state.companyEmployees.size, counterToken)
    val attendanceCount = rememberAnimatedCount(state.attendance.size, counterToken)
    val pendingMaterialsCount = rememberAnimatedCount(
        state.productionMaterialIssues.count { it.status == "pending_approval" },
        counterToken,
    )
    val pendingOutputCount = rememberAnimatedCount(
        state.productionToSalesIssues.count { it.status == "pending" },
        counterToken,
    )
    val outputBalanceLines = rememberAnimatedCount(state.productionToSalesBalances.size, counterToken)

    BakeryLazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
            DesktopPageHeader(
                eyebrow = "Overview",
                title = "Owner Dashboard",
                subtitle = "Company-wide view. Choose a factory to focus the operational screens.",
                action = {
                    Row(
                        modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "Signed in as ${state.email}",
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium,
                            color = DesktopMuted,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.width(8.dp))
                        TextButton(onClick = onSignOut) { Text("Sign out") }
                    }
                },
            )
        }

        item {
            Box {
                OutlinedButton(onClick = { expanded = true }) { Text("Scope: $scopeLabel") }
                DropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false },
                    properties = PopupProperties(focusable = false),
                ) {
                    DropdownMenuItem(
                        text = { Text("All Factories") },
                        onClick = { state.selectFactory(null); expanded = false },
                    )
                    state.factories.forEach { factory ->
                        DropdownMenuItem(
                            text = { Text("${factory.code} - ${factory.name}") },
                            onClick = { state.selectFactory(factory.id); expanded = false },
                        )
                    }
                }
            }
        }

        item {
            DesktopErrorCard(state.message, onDismiss = { state.clearMessage() })
        }

        if (state.isLoading) {
            item {
                Spacer(Modifier.height(8.dp))
                DesktopLoadingState("Refreshing scoped bakery data...")
            }
        }

        item {
            Spacer(Modifier.height(20.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                DesktopDatePickerField(
                    value = state.attendanceDate,
                    onValueChange = { state.updateAttendanceDate(it) },
                    label = "Attendance date",
                    modifier = Modifier.weight(1f),
                )
                DesktopMonthPickerField(
                    value = state.payrollMonth,
                    onValueChange = { state.updatePayrollMonth(it) },
                    label = "Payroll period",
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(16.dp))
            DesktopSectionTitle("Company-wide summary")
            val summaryCards: List<@Composable () -> Unit> = listOf(
                {
                    StaggeredReveal(index = 0, trigger = revealToken, modifier = Modifier.fillMaxWidth()) {
                        DesktopInfoCard("Factories", "$factoriesCount", "frozen sites")
                    }
                },
                {
                    StaggeredReveal(index = 1, trigger = revealToken, modifier = Modifier.fillMaxWidth()) {
                        DesktopInfoCard("Staff", "$staffCount", "$activeStaff active")
                    }
                },
                {
                    StaggeredReveal(index = 2, trigger = revealToken, modifier = Modifier.fillMaxWidth()) {
                        DesktopInfoCard("Latest payroll", money(companyNet), latestPeriod)
                    }
                },
                {
                    StaggeredReveal(index = 3, trigger = revealToken, modifier = Modifier.fillMaxWidth()) {
                        DesktopInfoCard("Attendance", "$attendanceCount", state.attendanceDate)
                    }
                },
                {
                    StaggeredReveal(index = 4, trigger = revealToken, modifier = Modifier.fillMaxWidth()) {
                        DesktopInfoCard(
                            "Pending raw materials",
                            "$pendingMaterialsCount",
                            "store -> production",
                        )
                    }
                },
                {
                    StaggeredReveal(index = 5, trigger = revealToken, modifier = Modifier.fillMaxWidth()) {
                        DesktopInfoCard(
                            "Pending output receipts",
                            "$pendingOutputCount",
                            "production -> sales",
                        )
                    }
                },
                {
                    StaggeredReveal(index = 6, trigger = revealToken, modifier = Modifier.fillMaxWidth()) {
                        DesktopInfoCard(
                            "Available output",
                            "$outputBalanceLines",
                            "approved production lines",
                        )
                    }
                },
            )
            DesktopResponsiveCardRow(cards = summaryCards)
            Spacer(Modifier.height(24.dp))
            DesktopSectionTitle("Quick entry")
            val quickEntries = listOf(
                Triple("New customer", "Sales", "Customers"),
                Triple("New sales order", "Sales", "Orders"),
                Triple("Record sales payment", "Sales", "Payments"),
                Triple("New purchase order", "Purchasing", "Orders"),
                Triple("Receive purchase goods", "Purchasing", "Receipts"),
                Triple("New transfer", "Transfers", null),
                Triple("New production batch", "Production", "Batches"),
                Triple("Raw materials", "Production", "Raw Materials"),
                Triple("Send output to sales", "Production", "Sales Handoff"),
                Triple("Record output / waste", "Production", "Outputs"),
                Triple("Production output", "Sales", "Production Output"),
                Triple("Output receipts", "Sales", "Receipts"),
                Triple("Create payroll run", "Payroll", null),
                Triple("Record attendance", "Attendance", null),
                Triple("Post stock movement", "Stock", null),
                Triple("Open stock ledger", "Ledger", null),
            ).filter { (_, module, _) -> state.canAccessDestination(module) }
            quickEntries.chunked(3).forEach { rowEntries ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    rowEntries.forEach { (label, module, subTab) ->
                        OutlinedButton(
                            onClick = { onOpenModule(module, subTab) },
                            modifier = Modifier.weight(1f),
                        ) { Text(label, maxLines = 2) }
                    }
                    repeat(3 - rowEntries.size) { Spacer(Modifier.weight(1f)) }
                }
                Spacer(Modifier.height(8.dp))
            }
            Spacer(Modifier.height(16.dp))
            DesktopSectionTitle("Factories (${state.factories.size})")
        }

        items(state.factories, key = { it.id }) { factory ->
            DesktopSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${factory.code} - ${factory.name}",
                            style = MaterialTheme.typography.titleMedium,
                            color = DesktopPrimary,
                        )
                        Text(
                            text = "${state.companyEmployees.count { it.factoryId == factory.id }} staff",
                            style = MaterialTheme.typography.bodySmall,
                            color = DesktopMuted,
                        )
                    }
                    DesktopStatusPill(
                        if (factory.isActive) "Active" else "Inactive",
                        if (factory.isActive) DesktopStatusTone.POSITIVE else DesktopStatusTone.NEUTRAL,
                    )
                    TextButton(onClick = { state.selectFactory(factory.id) }) { Text("View") }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

internal fun money(value: Double): String {
    val format = NumberFormat.getNumberInstance(Locale.US)
    format.minimumFractionDigits = 2
    format.maximumFractionDigits = 2
    return format.format(value)
}
