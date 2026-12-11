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
fun DesktopPurchasingScreen(state: DesktopAppState, initialTab: String? = null) {
    val tabs = listOf("Suppliers", "Orders", "Receipts", "Payments")
    var tab by remember(initialTab) {
        mutableStateOf(tabs.indexOf(initialTab ?: "Suppliers").takeIf { it >= 0 } ?: 0)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        DesktopSubTabRow(selectedTabIndex = tab, tabs = tabs, onSelect = { tab = it })
        Column(modifier = Modifier.weight(1f)) {
            when (tabs.getOrNull(tab)) {
                "Suppliers" -> DesktopSuppliersScreen(state)
                "Orders" -> DesktopPurchaseOrdersScreen(state)
                "Receipts" -> DesktopGoodsReceiptsScreen(state)
                "Payments" -> DesktopSupplierPaymentsScreen(state)
            }
        }
    }
}
