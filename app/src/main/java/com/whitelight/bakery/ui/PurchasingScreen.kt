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

/** Host for Suppliers / Purchase Orders / Goods Receipts / Supplier Payments. */
@Composable
fun PurchasingScreen(state: BakeryAppState, initialTab: String? = null) {
    val tabs = listOf("Suppliers", "Orders", "Receipts", "Payments")
    var tab by remember(initialTab) {
        mutableStateOf(tabs.indexOf(initialTab ?: "Suppliers").takeIf { it >= 0 } ?: 0)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        SubTabRow(selectedTabIndex = tab, tabs = tabs, onSelect = { tab = it })
        Column(modifier = Modifier.weight(1f)) {
            when (tabs.getOrNull(tab)) {
                "Suppliers" -> SuppliersScreen(state)
                "Orders" -> PurchaseOrdersScreen(state)
                "Receipts" -> GoodsReceiptsScreen(state)
                "Payments" -> SupplierPaymentsScreen(state)
            }
        }
    }
}
