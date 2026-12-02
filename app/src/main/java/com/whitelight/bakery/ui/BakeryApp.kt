package com.whitelight.bakery.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Inventory
import androidx.compose.material.icons.filled.ManageAccounts
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material.icons.filled.PrecisionManufacturing
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties
import com.whitelight.bakery.shared.AppModules
import com.whitelight.bakery.state.BakeryAppState
import com.whitelight.bakery.theme.AppBackground
import com.whitelight.bakery.theme.BakeryScriptStyle
import com.whitelight.bakery.theme.BrandPrimary
import com.whitelight.bakery.theme.Highlight
import com.whitelight.bakery.theme.MutedText
import com.whitelight.bakery.theme.WhitelightTheme

@Composable
fun BakeryApp() {
    val scope = rememberCoroutineScope()
    val state = remember(scope) { BakeryAppState(scope) }
    WhitelightTheme {
        Surface(modifier = Modifier.fillMaxSize(), color = AppBackground) {
            when {
                !state.isSignedIn -> SignInScreen(state)
                state.isRemoved -> RemovedFromAppScreen(state)
                !state.isApproved -> AwaitingApprovalScreen(state)
                else -> BakeryShell(state)
            }
        }
    }
}

private fun moduleIcon(title: String) = when (title) {
    "Home" -> Icons.Default.Home
    "Staff" -> Icons.Default.People
    "Attendance" -> Icons.Default.EventAvailable
    "Payroll" -> Icons.Default.Payments
    "Stock" -> Icons.Default.Inventory
    "Ledger" -> Icons.Default.ReceiptLong
    "Transfers" -> Icons.Default.SwapHoriz
    "Purchasing" -> Icons.Default.ShoppingCart
    "Production" -> Icons.Default.PrecisionManufacturing
    "Sales" -> Icons.Default.PointOfSale
    "Reports" -> Icons.Default.BarChart
    "Users" -> Icons.Default.ManageAccounts
    "Compliance" -> Icons.Default.Gavel
    else -> Icons.Default.Home
}

@Composable
private fun BakeryShell(state: BakeryAppState) {
    val tabs = buildList {
        if (state.canUseWorkforceTools && state.isModuleAllowed(AppModules.PAYROLL)) {
            addAll(listOf("Staff", "Attendance", "Payroll"))
        }
        if (state.canUseStockTools && state.isModuleAllowed(AppModules.STOCK)) {
            addAll(listOf("Stock", "Ledger", "Transfers"))
        }
        if (state.canUsePurchasing && state.isModuleAllowed(AppModules.PURCHASING)) add("Purchasing")
        if (state.canUseProduction && state.isModuleAllowed(AppModules.PRODUCTION)) add("Production")
        if (state.canUseSales && state.isModuleAllowed(AppModules.SALES)) add("Sales")
        if (state.isModuleAllowed(AppModules.REPORTS)) add("Reports")
        if (state.isOwner) {
            add("Users")
            add("Compliance")
        }
        if (isEmpty()) add("Home")
    }
    var selectedTab by remember { mutableStateOf(0) }
    var menuExpanded by remember { mutableStateOf(false) }
    val safeTab = selectedTab.coerceIn(0, (tabs.size - 1).coerceAtLeast(0))
    val currentModule = tabs.getOrNull(safeTab) ?: "Home"

    Scaffold(
        topBar = {
            Surface(color = Highlight, shadowElevation = 2.dp) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                        .padding(horizontal = 12.dp),
                ) {
                    Row(
                        modifier = Modifier.align(Alignment.Center),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        WhitelightLogo(size = 30.dp, showMonogram = false)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "Whitelight Bakery",
                            style = BakeryScriptStyle(
                                base = MaterialTheme.typography.titleLarge,
                                color = BrandPrimary,
                            ),
                            maxLines = 1,
                        )
                    }
                    Box(modifier = Modifier.align(Alignment.CenterEnd)) {
                        TextButton(onClick = { menuExpanded = true }) {
                            Icon(
                                imageVector = Icons.Default.Menu,
                                contentDescription = "Open module menu",
                                tint = BrandPrimary,
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Menu", color = BrandPrimary, fontWeight = FontWeight.SemiBold)
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                            properties = PopupProperties(focusable = false),
                        ) {
                            Text(
                                text = "MODULES",
                                style = MaterialTheme.typography.labelSmall,
                                color = MutedText,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            )
                            tabs.forEachIndexed { index, title ->
                                val active = index == safeTab
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = title,
                                            color = if (active) BrandPrimary else MaterialTheme.colorScheme.onSurface,
                                            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = moduleIcon(title),
                                            contentDescription = null,
                                            tint = if (active) BrandPrimary else MutedText,
                                        )
                                    },
                                    trailingIcon = {
                                        if (active) {
                                            Icon(
                                                imageVector = Icons.Default.Check,
                                                contentDescription = "Active module",
                                                tint = BrandPrimary,
                                            )
                                        }
                                    },
                                    modifier = Modifier.background(
                                        if (active) Highlight else Color.Transparent,
                                    ),
                                    onClick = {
                                        selectedTab = index
                                        menuExpanded = false
                                    },
                                )
                            }
                            Text(
                                text = "ACCOUNT",
                                style = MaterialTheme.typography.labelSmall,
                                color = MutedText,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            )
                            DropdownMenuItem(
                                text = { Text("Sign out") },
                                onClick = {
                                    menuExpanded = false
                                    state.signOut {}
                                },
                            )
                        }
                    }
                }
            }
        },
        containerColor = AppBackground,
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            SurfaceCard(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Factory scope",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.width(8.dp))
                        StatusPill(
                            text = if (state.selectedFactoryId == null) "All factories"
                            else state.factories.firstOrNull { it.id == state.selectedFactoryId }?.code ?: "Assigned",
                            tone = StatusTone.INFO,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    if (state.isOwner) {
                        FactorySwitcher(
                            factories = state.factories,
                            selectedId = state.selectedFactoryId,
                            isOwner = true,
                            onSelect = { state.selectFactory(it) },
                        )
                    } else {
                        val factory = state.factories.firstOrNull { it.id == state.selectedFactoryId }
                        Text(
                            text = "Factory: ${factory?.code ?: "Not assigned"}",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    ErrorBanner(state.message, onDismiss = { state.clearMessage() })
                }
            }

            if (state.isLoading) {
                LoadingState()
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = moduleIcon(currentModule),
                    contentDescription = null,
                    tint = BrandPrimary,
                )
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        text = "CURRENT MODULE",
                        style = MaterialTheme.typography.labelSmall,
                        color = MutedText,
                    )
                    Text(
                        text = currentModule,
                        style = BakeryScriptStyle(
                            base = MaterialTheme.typography.titleLarge,
                            color = BrandPrimary,
                        ),
                    )
                }
            }

            when (currentModule) {
                "Staff" -> StaffListScreen(state)
                "Attendance" -> AttendanceScreen(state)
                "Payroll" -> PayrollScreen(state)
                "Stock" -> StockScreen(state)
                "Ledger" -> LedgerScreen(state)
                "Transfers" -> TransfersScreen(state)
                "Purchasing" -> PurchasingScreen(state)
                "Production" -> ProductionScreen(state)
                "Sales" -> SalesScreen(state)
                "Reports" -> ReportsScreen(state)
                "Users" -> UsersScreen(state)
                "Compliance" -> ComplianceScreen(state)
                else -> HomeScreen(state)
            }
        }
    }
}
