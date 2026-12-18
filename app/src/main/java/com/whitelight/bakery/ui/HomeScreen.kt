package com.whitelight.bakery.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.whitelight.bakery.shared.AppModules
import com.whitelight.bakery.shared.BakeryRole
import com.whitelight.bakery.state.BakeryAppState
import com.whitelight.bakery.theme.BrandPrimary

/** Landing view: identity, role and a quick, role-aware view of live counts. */
@Composable
fun HomeScreen(
    state: BakeryAppState,
    onOpenModule: (String, String?) -> Unit = { _, _ -> },
) {
    val roleLabel = (state.role ?: BakeryRole.STORE_KEEPER).name
        .lowercase()
        .replace('_', ' ')
        .replaceFirstChar { it.uppercase() }
    val factoryLabel = if (state.selectedFactoryId == null) {
        "All factories"
    } else {
        state.factories.firstOrNull { it.id == state.selectedFactoryId }?.let { "${it.code} - ${it.name}" }
            ?: "Assigned factory"
    }

    BakeryScrollableColumn(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
        // Home is already highlighted in the bottom navigation bar, so the
        // redundant "Whitelight Bakery / Welcome" header is omitted here.
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
            Text(
                text = "Your bakery workspace is ready.",
                style = MaterialTheme.typography.titleMedium,
                color = BrandPrimary,
            )
            Spacer(Modifier.height(10.dp))
            StatusPill(roleLabel, StatusTone.INFO)
        }

        InfoCard(
            title = "Signed in as",
            value = state.email ?: "unknown",
            subtitle = "Scope: $factoryLabel",
        )

        Spacer(Modifier.height(12.dp))
        SectionTitle("At a glance")

        val transferCard: List<@Composable () -> Unit> =
            if (state.canUseTransfersModule) {
                listOf<@Composable () -> Unit>(
                    { InfoCard("Transfers", "${state.transfers.size}", "inter-factory movements") },
                )
            } else {
                emptyList()
            }
        val overviewCards: List<@Composable () -> Unit> =
            listOf<@Composable () -> Unit>(
                { InfoCard("Staff", "${state.employees.size}", "employees in scope") },
                { InfoCard("Items", "${state.items.size}", "catalogue entries") },
            ) + transferCard + listOf<@Composable () -> Unit>(
                { InfoCard("Sales orders", "${state.salesOrders.size}", "orders in scope") },
            )
        ResponsiveCardRow(cards = overviewCards)

        val quickActions = homeQuickActions(state.role)
            .filter { it.permission == null || state.isModuleAllowed(it.permission) }
            .filter { action ->
                when (action.module) {
                    "Stock", "Ledger" -> state.canUseStockModule
                    "Transfers" -> state.canUseTransfersModule
                    else -> true
                }
            }
        if (quickActions.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            SectionTitle("Quick entry")
            quickActions.chunked(2).forEach { rowActions ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    rowActions.forEach { action ->
                        Button(
                            onClick = { onOpenModule(action.module, action.subTab) },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(action.label, maxLines = 2)
                        }
                    }
                    if (rowActions.size == 1) Spacer(Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
            }
        }

        Spacer(Modifier.height(12.dp))
        SurfaceCard {
            Column(modifier = Modifier.padding(16.dp)) {
                StatusPill("Access", StatusTone.POSITIVE)
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Staff, attendance and payroll tools are available to owner, factory manager " +
                        "and accounts/payroll officer accounts. Your role ($roleLabel) " +
                        "can use the rest of the Whitelight Bakery Android app.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = BrandPrimary,
                )
            }
        }
    }
}

private data class HomeQuickAction(
    val label: String,
    val module: String,
    val subTab: String? = null,
    val permission: String? = null,
)

private fun homeQuickActions(role: BakeryRole?): List<HomeQuickAction> = when (role) {
    BakeryRole.OWNER -> listOf(
        HomeQuickAction("New transfer", "Transfers", permission = AppModules.STOCK),
        HomeQuickAction("New purchase order", "Purchasing", "Orders", AppModules.PURCHASING),
        HomeQuickAction("Production batch", "Production", "Batches", AppModules.PRODUCTION),
        HomeQuickAction("New sales order", "Sales", "Orders", AppModules.SALES),
        HomeQuickAction("Raw materials", "Production", "Raw Materials", AppModules.PRODUCTION),
        HomeQuickAction("Record attendance", "Attendance", permission = AppModules.PAYROLL),
        HomeQuickAction("Create payroll run", "Payroll", permission = AppModules.PAYROLL),
    )
    BakeryRole.FACTORY_MANAGER -> listOf(
        HomeQuickAction("New purchase order", "Purchasing", "Orders", AppModules.PURCHASING),
        HomeQuickAction("New production batch", "Production", "Batches", AppModules.PRODUCTION),
        HomeQuickAction("New sales order", "Sales", "Orders", AppModules.SALES),
        HomeQuickAction("Record staff attendance", "Attendance", permission = AppModules.PAYROLL),
        HomeQuickAction("Payroll oversight", "Payroll", permission = AppModules.PAYROLL),
    )
    BakeryRole.SALES_DELIVERY_OFFICER -> listOf(
        HomeQuickAction("New customer", "Sales", "Customers", AppModules.SALES),
        HomeQuickAction("New sales order", "Sales", "Orders", AppModules.SALES),
        HomeQuickAction("Record customer payment", "Sales", "Payments", AppModules.SALES),
        HomeQuickAction("Schedule delivery", "Sales", "Deliveries", AppModules.SALES),
    )
    BakeryRole.STORE_KEEPER -> listOf(
        HomeQuickAction("Stock entry / opening stock", "Stock", permission = AppModules.STOCK),
        HomeQuickAction("Stock ledger", "Ledger", permission = AppModules.STOCK),
        HomeQuickAction("Receive purchase goods", "Purchasing", "Receipts", AppModules.PURCHASING),
        HomeQuickAction("Issue raw materials", "Production", "Raw Materials", AppModules.PRODUCTION),
    )
    BakeryRole.PRODUCTION_SUPERVISOR -> listOf(
        HomeQuickAction("New recipe", "Production", "Recipes", AppModules.PRODUCTION),
        HomeQuickAction("New production batch", "Production", "Batches", AppModules.PRODUCTION),
        HomeQuickAction("Record output", "Production", "Outputs", AppModules.PRODUCTION),
        HomeQuickAction("Record waste", "Production", "Waste", AppModules.PRODUCTION),
        HomeQuickAction("Approve raw materials", "Production", "Raw Materials", AppModules.PRODUCTION),
    )
    BakeryRole.ACCOUNTS_PAYROLL_OFFICER -> listOf(
        HomeQuickAction("Create payroll run", "Payroll", permission = AppModules.PAYROLL),
        HomeQuickAction("Record supplier payment", "Purchasing", "Payments", AppModules.PURCHASING),
        HomeQuickAction("Record customer payment", "Sales", "Payments", AppModules.SALES),
        HomeQuickAction("Payroll register", "Payroll", permission = AppModules.PAYROLL),
    )
    else -> emptyList()
}
