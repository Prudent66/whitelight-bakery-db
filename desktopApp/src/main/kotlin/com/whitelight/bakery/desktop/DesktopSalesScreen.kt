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

/** Owner-only sales tab host. */
@Composable
fun DesktopSalesScreen(state: DesktopAppState) {
    var tab by remember { mutableStateOf(0) }
    val tabs = listOf("Customers", "Orders", "Payments", "Deliveries", "Top Distributors")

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
        when (tabs.getOrNull(tab)) {
            "Customers" -> DesktopCustomersScreen(state)
            "Orders" -> DesktopSalesOrdersScreen(state)
            "Payments" -> DesktopSalesPaymentsScreen(state)
            "Deliveries" -> DesktopDeliveriesScreen(state)
            "Top Distributors" -> DesktopTopDistributorsScreen(state)
        }
    }
}
