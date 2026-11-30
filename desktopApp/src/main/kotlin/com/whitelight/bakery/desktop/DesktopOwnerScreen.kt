package com.whitelight.bakery.desktop

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier

/** Owner-only tab host: overview plus Phase 3 stock and transfer screens. */
@Composable
fun DesktopOwnerScreen(state: DesktopAppState) {
    var tab by remember { mutableStateOf(0) }
    val tabs = listOf("Overview", "Stock", "Ledger", "Transfers", "Purchasing", "Production", "Sales", "Reports", "Users", "Compliance")

    Column(modifier = Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = tab) {
            tabs.forEachIndexed { index, title ->
                Tab(
                    selected = tab == index,
                    onClick = { tab = index },
                    text = { Text(title) },
                )
            }
        }
        when (tab) {
            0 -> OwnerDashboardScreen(state)
            1 -> DesktopStockScreen(state)
            2 -> DesktopLedgerScreen(state)
            3 -> DesktopTransferScreen(state)
            4 -> DesktopPurchasingScreen(state)
            5 -> DesktopProductionScreen(state)
            6 -> DesktopSalesScreen(state)
            7 -> DesktopReportsScreen(state)
            8 -> DesktopUsersScreen(state)
            9 -> DesktopComplianceScreen(state)
        }
    }
}
