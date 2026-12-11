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

/** Host for Suppliers / Purchase Orders / Goods Receipts / Supplier Payments. */
@Composable
fun PurchasingScreen(state: BakeryAppState, initialTab: String? = null) {
    val tabs = listOf("Suppliers", "Orders", "Receipts", "Payments")
    var tab by remember(initialTab) {
        mutableStateOf(tabs.indexOf(initialTab ?: "Suppliers").takeIf { it >= 0 } ?: 0)
    }
    val inheritedHeader = LocalPageHeader.current

    // The tab pills flow into the child screen's single page scroll instead of
    // sitting in a pinned second container above it.
    CompositionLocalProvider(
        LocalPageHeader provides {
            inheritedHeader?.invoke()
            SubTabRow(selectedTabIndex = tab, tabs = tabs, onSelect = { tab = it })
            Spacer(Modifier.height(4.dp))
        },
    ) {
        when (tabs.getOrNull(tab)) {
            "Suppliers" -> SuppliersScreen(state)
            "Orders" -> PurchaseOrdersScreen(state)
            "Receipts" -> GoodsReceiptsScreen(state)
            "Payments" -> SupplierPaymentsScreen(state)
        }
    }
}
