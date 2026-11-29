package com.whitelight.bakery.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.whitelight.bakery.shared.FactorySnapshot
import com.whitelight.bakery.state.BakeryAppState

/** Blue-on-white summary cards; sections follow the signed-in role. */
@Composable
fun ReportsOverviewScreen(state: BakeryAppState) {
    val scopeLabel = if (state.selectedFactoryId == null) {
        "All Factories"
    } else {
        state.factories.firstOrNull { it.id == state.selectedFactoryId }?.code ?: "My Factory"
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Text(
                "Reporting scope: $scopeLabel",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(vertical = 8.dp),
            )
            val company = state.companySnapshot
            if (state.isOwner && company != null) {
                InfoCard(
                    title = "Company-wide",
                    value = "${company.factoryCount} factories",
                    subtitle = "Stock ${money(company.stockValue)}  |  Sales ${money(company.salesRevenue)}  |  Spend ${money(company.purchasingSpend)}",
                )
            }
        }
        items(state.factorySnapshots, key = { it.factoryId }) { snapshot ->
            FactoryReportCard(state, snapshot)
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
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                "${snapshot.factoryCode} - ${snapshot.factoryName}",
                style = MaterialTheme.typography.titleMedium,
            )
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
