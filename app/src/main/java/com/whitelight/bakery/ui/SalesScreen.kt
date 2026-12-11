package com.whitelight.bakery.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.whitelight.bakery.state.BakeryAppState

/** Host for Customers/Distributors, Sales Orders, Payments, Deliveries and Top Distributors. */
@Composable
fun SalesScreen(
    state: BakeryAppState,
    initialTab: String? = null,
    onNavigate: ((String, String?) -> Unit)? = null,
) {
    val tabs = listOf("Customers", "Orders", "Payments", "Deliveries", "Top Distributors")
    var tab by remember(initialTab) {
        mutableStateOf(tabs.indexOf(initialTab ?: "Customers").takeIf { it >= 0 } ?: 0)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        SubTabRow(selectedTabIndex = tab, tabs = tabs, onSelect = { tab = it })
        Column(modifier = Modifier.weight(1f)) {
            when (tabs.getOrNull(tab)) {
                "Customers" -> CustomersScreen(state)
                "Orders" -> SalesOrdersScreen(state, onNavigate = onNavigate)
                "Payments" -> SalesPaymentsScreen(state)
                "Deliveries" -> DeliveriesScreen(state)
                "Top Distributors" -> TopDistributorsScreen(state)
            }
        }
    }
}
