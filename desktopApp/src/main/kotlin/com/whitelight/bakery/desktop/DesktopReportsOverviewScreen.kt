package com.whitelight.bakery.desktop

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.whitelight.bakery.shared.FactorySnapshot

/** Company-wide cards plus one summary card per accessible factory. */
@Composable
fun DesktopReportsOverviewScreen(state: DesktopAppState) {
    val scopeLabel = if (state.selectedFactoryId == null) {
        "All Factories"
    } else {
        state.factories.firstOrNull { it.id == state.selectedFactoryId }?.code ?: "Factory"
    }
    val company = state.companySnapshot
    val factories = if (state.selectedFactoryId == null) {
        state.factorySnapshots
    } else {
        state.factorySnapshots.filter { it.factoryId == state.selectedFactoryId }
    }

    BakeryLazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
            DesktopPageHeader(
                eyebrow = "Reporting",
                title = "Reports - $scopeLabel",
                subtitle = "Read-only figures derived from factory-scoped Supabase RPCs.",
                action = { DesktopStatusPill(scopeLabel, DesktopStatusTone.INFO) },
            )
        }

        if (company != null) {
            item {
                val companyCards: List<@Composable () -> Unit> = listOf(
                    { DesktopInfoCard("Factories", "${company.factoryCount}", "live sites") },
                    { DesktopInfoCard("Stock value", money(company.stockValue), "${company.lowStockItems} low-stock lines") },
                    { DesktopInfoCard("Sales revenue", money(company.salesRevenue), "receivables ${money(company.customerReceivables)}") },
                    { DesktopInfoCard("Purchasing", money(company.purchasingSpend), "payables ${money(company.supplierPayables)}") },
                    { DesktopInfoCard("Production", "${company.productionOutput}", "waste ${company.productionWaste}") },
                    { DesktopInfoCard("Payroll net", money(company.payrollNet), "${company.activeStaff} active staff") },
                    { DesktopInfoCard("Attendance today", "${company.attendanceToday}", "present or late") },
                )
                DesktopResponsiveCardRow(cards = companyCards)
                Spacer(Modifier.height(20.dp))
            }
        }

        item {
            DesktopSectionTitle("Per-factory summaries (${factories.size})")
        }
        if (factories.isEmpty()) {
            item { DesktopEmptyState("No factory summaries are available for this account yet.") }
        } else {
            items(factories, key = { it.factoryId }) { snapshot ->
                FactoryReportCard(snapshot)
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun FactoryReportCard(snapshot: FactorySnapshot) {
    DesktopSurfaceCard {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${snapshot.factoryCode} - ${snapshot.factoryName}",
                    style = MaterialTheme.typography.titleMedium,
                    color = DesktopPrimary,
                    modifier = Modifier.weight(1f),
                )
                DesktopStatusPill("Scoped", DesktopStatusTone.POSITIVE)
            }
            Spacer(Modifier.height(8.dp))
            Text("Stock ${money(snapshot.stockValue)}  |  Low stock ${snapshot.lowStockItems}", color = DesktopMuted)
            Text("Spend ${money(snapshot.purchasingSpend)}  |  Payables ${money(snapshot.supplierPayables)}", color = DesktopMuted)
            Text("Revenue ${money(snapshot.salesRevenue)}  |  Receivables ${money(snapshot.customerReceivables)}", color = DesktopMuted)
            Text("Output ${snapshot.productionOutput}  |  Waste ${snapshot.productionWaste}", color = DesktopMuted)
            Text(
                "Payroll ${money(snapshot.payrollNet)}  |  Attendance ${snapshot.attendanceToday}  |  Staff ${snapshot.activeStaff}",
                color = DesktopMuted,
            )
        }
    }
}
