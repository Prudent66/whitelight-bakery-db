package com.whitelight.bakery.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.whitelight.bakery.shared.AppModules
import com.whitelight.bakery.state.BakeryAppState
import com.whitelight.bakery.theme.AppBackground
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

@OptIn(ExperimentalMaterial3Api::class)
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

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Whitelight Bakery") },
                actions = { TextButton(onClick = { state.signOut {} }) { Text("Sign out") } },
            )
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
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
                        style = MaterialTheme.typography.titleSmall,
                    )
                }
                ErrorBanner(state.message, onDismiss = { state.clearMessage() })
            }

            if (state.isLoading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            TabRow(selectedTabIndex = selectedTab) {
                tabs.forEachIndexed { index, title ->
                    Tab(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        text = { Text(title) },
                    )
                }
            }

            when (tabs.getOrNull(selectedTab)) {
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
