package com.whitelight.bakery.desktop

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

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
    val inheritedHeader = LocalDesktopPageHeader.current

    CompositionLocalProvider(
        LocalDesktopPageHeader provides {
            inheritedHeader?.invoke()
            DesktopSubTabRow(selectedTabIndex = tab, tabs = tabs, onSelect = { tab = it }, compact = true)
            Spacer(Modifier.height(8.dp))
        },
    ) {
        when (tabs.getOrNull(tab)) {
            "Customers" -> DesktopCustomersScreen(state)
            "Orders" -> DesktopSalesOrdersScreen(state, onNavigate = onNavigate)
            "Payments" -> DesktopSalesPaymentsScreen(state)
            "Deliveries" -> DesktopDeliveriesScreen(state)
            "Top Distributors" -> DesktopTopDistributorsScreen(state)
        }
    }
}
