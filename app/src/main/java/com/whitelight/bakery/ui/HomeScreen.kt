package com.whitelight.bakery.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.whitelight.bakery.shared.AppModules
import com.whitelight.bakery.shared.BakeryRole
import com.whitelight.bakery.shared.isSalesManagerRole
import com.whitelight.bakery.state.BakeryAppState
import com.whitelight.bakery.theme.BrandPrimary

/** Landing view: identity, role and a quick, role-aware view of live counts. */
@Composable
fun HomeScreen(
    state: BakeryAppState,
    onOpenModule: (String, String?) -> Unit = { _, _ -> },
    revealToken: Int = 0,
    counterToken: Int = 0,
) {
    val staffCount = rememberAnimatedCount(state.employees.size, counterToken)
    val itemsCount = rememberAnimatedCount(state.items.size, counterToken)
    val transferCount = rememberAnimatedCount(state.transfers.size, counterToken)
    val salesOrderCount = rememberAnimatedCount(state.salesOrders.size, counterToken)
    val pendingMaterialIssues = state.productionMaterialIssues.count { it.status == "pending_approval" }
    val pendingMaterialsCount = rememberAnimatedCount(pendingMaterialIssues, counterToken)
    val pendingOutputIssues = state.productionToSalesIssues.count { it.status == "pending" }
    val pendingOutputCount = rememberAnimatedCount(pendingOutputIssues, counterToken)
    val outputBalanceLines = rememberAnimatedCount(state.productionToSalesBalances.size, counterToken)
    val salesManagerScope = isSalesManagerRole(state.role)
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
        StaggeredReveal(
            index = 0,
            trigger = revealToken,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                Text(
                    text = "Your bakery workspace is ready.",
                    style = MaterialTheme.typography.titleMedium,
                    color = BrandPrimary,
                )
                Spacer(Modifier.height(10.dp))
                StatusPill(roleLabel, StatusTone.INFO)
            }
        }

        StaggeredReveal(
            index = 1,
            trigger = revealToken,
            modifier = Modifier.fillMaxWidth(),
        ) {
            InfoCard(
                title = "Signed in as",
                value = state.email ?: "unknown",
                subtitle = "Scope: $factoryLabel",
                valueMaxLines = 1,
            )
        }

        Spacer(Modifier.height(12.dp))
        SectionTitle("At a glance")

        val transferCard: List<@Composable () -> Unit> =
            if (state.canUseTransfersModule) {
                listOf<@Composable () -> Unit>(
                    {
                        StaggeredReveal(
                            index = 5,
                            trigger = revealToken,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            InfoCard(
                                "Transfers",
                                "$transferCount",
                                "inter-factory movements",
                            )
                        }
                    },
                )
            } else {
                emptyList()
            }
        val pendingMaterialsCard: List<@Composable () -> Unit> =
            if (state.canApproveProductionMaterials || state.canIssueProductionMaterials) {
                listOf<@Composable () -> Unit>(
                    {
                        StaggeredReveal(
                            index = 7,
                            trigger = revealToken,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            InfoCard(
                                title = if (state.canApproveProductionMaterials) {
                                    "Pending raw materials"
                                } else {
                                    "Sent to production"
                                },
                                value = "$pendingMaterialsCount",
                                subtitle = if (state.canApproveProductionMaterials) {
                                    "awaiting your acceptance"
                                } else {
                                    "awaiting supervisor acceptance"
                                },
                            )
                        }
                    },
                )
            } else {
                emptyList()
            }
        val outputBalanceCard: List<@Composable () -> Unit> =
            if (state.canViewProductionToSales && state.canApproveProductionOutputToSales) {
                listOf<@Composable () -> Unit>(
                    {
                        StaggeredReveal(
                            index = 8,
                            trigger = revealToken,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            InfoCard(
                                title = "Available output",
                                value = "$outputBalanceLines",
                                subtitle = "approved production lines",
                            )
                        }
                    },
                )
            } else {
                emptyList()
            }
        val pendingOutputCard: List<@Composable () -> Unit> =
            if (state.canViewProductionToSales) {
                listOf<@Composable () -> Unit>(
                    {
                        StaggeredReveal(
                            index = 9,
                            trigger = revealToken,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            InfoCard(
                                title = if (state.canApproveProductionOutputToSales) {
                                    "Pending output receipts"
                                } else {
                                    "Sent to sales"
                                },
                                value = "$pendingOutputCount",
                                subtitle = if (state.canApproveProductionOutputToSales) {
                                    "awaiting your approval"
                                } else {
                                    "awaiting sales approval"
                                },
                            )
                        }
                    },
                )
            } else {
                emptyList()
            }
        val productionSalesCards = outputBalanceCard + pendingOutputCard
        val staggeredOverview: List<@Composable () -> Unit> =
            (if (salesManagerScope) {
                emptyList<@Composable () -> Unit>()
            } else {
                listOf<@Composable () -> Unit>(
                    {
                        StaggeredReveal(
                            index = 3,
                            trigger = revealToken,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            InfoCard("Staff", "$staffCount", "employees in scope")
                        }
                    },
                    {
                        StaggeredReveal(
                            index = 4,
                            trigger = revealToken,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            InfoCard("Items", "$itemsCount", "catalogue entries")
                        }
                    },
                )
            }) + transferCard + pendingMaterialsCard + productionSalesCards + listOf<@Composable () -> Unit>(
                {
                    StaggeredReveal(
                        index = 6,
                        trigger = revealToken,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        InfoCard("Sales orders", "$salesOrderCount", "orders in scope")
                    }
                },
            )
        ResponsiveCardRow(cards = staggeredOverview)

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
                        BakeryButton(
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
        HomeQuickAction("Sales handoff", "Production", "Sales Handoff", AppModules.PRODUCTION),
        HomeQuickAction("New sales order", "Sales", "Orders", AppModules.SALES),
        HomeQuickAction("Output receipts", "Sales", "Receipts", AppModules.SALES),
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
        HomeQuickAction("Production output", "Sales", "Production Output", AppModules.SALES),
        HomeQuickAction("Output receipts", "Sales", "Receipts", AppModules.SALES),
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
        HomeQuickAction("Send output to sales", "Production", "Sales Handoff", AppModules.PRODUCTION),
    )
    BakeryRole.ACCOUNTS_PAYROLL_OFFICER -> listOf(
        HomeQuickAction("Create payroll run", "Payroll", permission = AppModules.PAYROLL),
        HomeQuickAction("Record supplier payment", "Purchasing", "Payments", AppModules.PURCHASING),
        HomeQuickAction("Record customer payment", "Sales", "Payments", AppModules.SALES),
        HomeQuickAction("Payroll register", "Payroll", permission = AppModules.PAYROLL),
    )
    else -> emptyList()
}
