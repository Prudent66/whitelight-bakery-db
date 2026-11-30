package com.whitelight.bakery.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.whitelight.bakery.shared.FactorySnapshot
import com.whitelight.bakery.state.BakeryAppState
import com.whitelight.bakery.theme.BrandPrimary

/** Blue-on-white summary cards; sections follow the signed-in role. */
@Composable
fun ReportsOverviewScreen(state: BakeryAppState) {
    val scopeLabel = if (state.selectedFactoryId == null) {
        "All Factories"
    } else {
        state.factories.firstOrNull { it.id == state.selectedFactoryId }?.code ?: "My Factory"
    }
    val company = state.companySnapshot

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
    ) {
        item {
            PageHeader(
                eyebrow = "Reporting",
                title = "Factory overview",
                subtitle = "Read-only figures derived from scoped Supabase RPCs.",
                action = { StatusPill(scopeLabel, StatusTone.INFO) },
            )
        }
        if (state.isOwner && company != null) {
            item {
                val companyCards: List<@Composable () -> Unit> = listOf(
                    { InfoCard("Factories", "${company.factoryCount}", "live sites") },
                    { InfoCard("Stock value", money(company.stockValue), "${company.lowStockItems} low-stock lines") },
                    { InfoCard("Sales revenue", money(company.salesRevenue), "receivables ${money(company.customerReceivables)}") },
                    { InfoCard("Purchasing", money(company.purchasingSpend), "payables ${money(company.supplierPayables)}") },
                )
                ResponsiveCardRow(cards = companyCards)
                Spacer(Modifier.height(12.dp))
            }
        }
        item { SectionTitle("Factory summaries (${state.factorySnapshots.size})") }
        items(state.factorySnapshots, key = { it.factoryId }) { snapshot ->
            FactoryReportCard(state, snapshot)
            Spacer(Modifier.height(8.dp))
        }
        item {
            if (state.factorySnapshots.isEmpty()) {
                EmptyState("No factory summaries available for this role yet.")
            }
        }
    }
}

@Composable
private fun FactoryReportCard(state: BakeryAppState, snapshot: FactorySnapshot) {
    SurfaceCard(
        colors = androidx.compose.material3.CardDefaults.cardColors(
            containerColor = com.whitelight.bakery.theme.Highlight,
            contentColor = BrandPrimary,
        ),
        elevation = androidx.compose.material3.CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text(
                    text = "${snapshot.factoryCode} - ${snapshot.factoryName}",
                    style = MaterialTheme.typography.titleMedium,
                    color = BrandPrimary,
                    modifier = Modifier.weight(1f),
                )
                StatusPill("Active", StatusTone.POSITIVE)
            }
            Spacer(Modifier.height(8.dp))
            if (state.canUseStockTools) {
                Text("Stock value ${money(snapshot.stockValue)}  |  Low stock ${snapshot.lowStockItems} item(s)")
            }
            if (state.canUsePurchasing) {
                Text("Purchasing spend ${money(snapshot.purchasingSpend)}  |  Payables ${money(snapshot.supplierPayables)}")
            }
            if (state.canUseSales) {
                Text("Sales revenue ${money(snapshot.salesRevenue)}  |  Receivables ${money(snapshot.customerReceivables)}")
            }
            if (state.canUseProduction) {
                Text("Production output ${snapshot.productionOutput}  |  Waste ${snapshot.productionWaste}")
            }
            if (state.canUseWorkforceTools) {
                Text(
                    "Payroll net ${money(snapshot.payrollNet)}  |  Attendance today ${snapshot.attendanceToday}" +
                        "  |  Active staff ${snapshot.activeStaff}",
                )
            }
        }
    }
}
