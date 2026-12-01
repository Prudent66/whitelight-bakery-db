package com.whitelight.bakery.desktop

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier

/** Owner-only purchasing tab host. */
@Composable
fun DesktopPurchasingScreen(state: DesktopAppState) {
    var tab by remember { mutableStateOf(0) }
    val tabs = listOf("Suppliers", "Orders", "Receipts", "Payments")

    Column(modifier = Modifier.fillMaxSize()) {
        DesktopSubTabRow(selectedTabIndex = tab, tabs = tabs, onSelect = { tab = it })
        when (tabs.getOrNull(tab)) {
            "Suppliers" -> DesktopSuppliersScreen(state)
            "Orders" -> DesktopPurchaseOrdersScreen(state)
            "Receipts" -> DesktopGoodsReceiptsScreen(state)
            "Payments" -> DesktopSupplierPaymentsScreen(state)
        }
    }
}
