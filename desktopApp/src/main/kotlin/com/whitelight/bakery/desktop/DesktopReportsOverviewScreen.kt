package com.whitelight.bakery.desktop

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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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

    Column(modifier = Modifier.fillMaxSize().padding(32.dp)) {
        Text("Reports - $scopeLabel", style = MaterialTheme.typography.titleLarge, color = DesktopPrimary)
        Spacer(Modifier.height(8.dp))
        Text(
            "Blue cards use the brand palette; figures are derived from scoped, read-only RPCs.",
            style = MaterialTheme.typography.bodyMedium,
            color = DesktopPrimary,
        )
        Spacer(Modifier.height(12.dp))

        if (company != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ReportMetricCard("Factories", "${company.factoryCount}", "live sites", Modifier.weight(1f))
                ReportMetricCard("Stock value", money(company.stockValue), "${company.lowStockItems} low-stock lines", Modifier.weight(1f))
                ReportMetricCard("Sales revenue", money(company.salesRevenue), "receivables ${money(company.customerReceivables)}", Modifier.weight(1f))
                ReportMetricCard("Purchasing", money(company.purchasingSpend), "payables ${money(company.supplierPayables)}", Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ReportMetricCard("Production", "${company.productionOutput}", "waste ${company.productionWaste}", Modifier.weight(1f))
                ReportMetricCard("Payroll net", money(company.payrollNet), "${company.activeStaff} active staff", Modifier.weight(1f))
                ReportMetricCard("Attendance today", "${company.attendanceToday}", "present or late", Modifier.weight(1f))
            }
            Spacer(Modifier.height(20.dp))
        }

        Text("Per-factory summaries (${factories.size})", style = MaterialTheme.typography.titleLarge, color = DesktopPrimary)
        Spacer(Modifier.height(8.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(factories, key = { it.factoryId }) { snapshot ->
                FactoryReportCard(snapshot)
            }
        }
    }
}

@Composable
private fun ReportMetricCard(title: String, value: String, subtitle: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(
            containerColor = DesktopLightBlue,
            contentColor = DesktopPrimary,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge, color = DesktopPrimary)
            Text(value, style = MaterialTheme.typography.headlineSmall, color = DesktopPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = DesktopPrimary)
        }
    }
}

@Composable
private fun FactoryReportCard(snapshot: FactorySnapshot) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = DesktopWhite, contentColor = DesktopPrimary),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                "${snapshot.factoryCode} - ${snapshot.factoryName}",
                style = MaterialTheme.typography.titleMedium,
                color = DesktopPrimary,
            )
            Text("Stock ${money(snapshot.stockValue)}  |  Low stock ${snapshot.lowStockItems}", color = DesktopPrimary)
            Text("Spend ${money(snapshot.purchasingSpend)}  |  Payables ${money(snapshot.supplierPayables)}", color = DesktopPrimary)
            Text("Revenue ${money(snapshot.salesRevenue)}  |  Receivables ${money(snapshot.customerReceivables)}", color = DesktopPrimary)
            Text("Output ${snapshot.productionOutput}  |  Waste ${snapshot.productionWaste}", color = DesktopPrimary)
            Text("Payroll ${money(snapshot.payrollNet)}  |  Attendance ${snapshot.attendanceToday}  |  Staff ${snapshot.activeStaff}", color = DesktopPrimary)
        }
    }
}
