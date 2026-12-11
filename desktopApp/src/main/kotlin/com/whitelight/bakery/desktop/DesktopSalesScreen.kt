package com.whitelight.bakery.desktop

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier

/** Owner-only sales tab host. */
@Composable
fun DesktopSalesScreen(
    state: DesktopAppState,
    initialTab: String? = null,
    onNavigate: ((String, String?) -> Unit)? = null,
) {
    val tabs = listOf("Customers", "Orders", "Payments", "Deliveries", "Top Distributors")
    var tab by remember(initialTab) {
        mutableStateOf(tabs.indexOf(initialTab ?: "Customers").takeIf { it >= 0 } ?: 0)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        DesktopSubTabRow(selectedTabIndex = tab, tabs = tabs, onSelect = { tab = it })
        Column(modifier = Modifier.weight(1f)) {
            when (tabs.getOrNull(tab)) {
                "Customers" -> DesktopCustomersScreen(state)
                "Orders" -> DesktopSalesOrdersScreen(state, onNavigate = onNavigate)
                "Payments" -> DesktopSalesPaymentsScreen(state)
                "Deliveries" -> DesktopDeliveriesScreen(state)
                "Top Distributors" -> DesktopTopDistributorsScreen(state)
            }
        }
    }
}
