package com.whitelight.bakery.ui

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
    val inheritedHeader = LocalPageHeader.current

    CompositionLocalProvider(
        LocalPageHeader provides {
            inheritedHeader?.invoke()
            SubTabRow(selectedTabIndex = tab, tabs = tabs, onSelect = { tab = it }, compact = true)
            Spacer(Modifier.height(4.dp))
        },
    ) {
        when (tabs.getOrNull(tab)) {
            "Customers" -> CustomersScreen(state)
            "Orders" -> SalesOrdersScreen(state, onNavigate = onNavigate)
            "Payments" -> SalesPaymentsScreen(state)
            "Deliveries" -> DeliveriesScreen(state)
            "Top Distributors" -> TopDistributorsScreen(state)
        }
    }
}
