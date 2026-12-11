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

/** Owner-only purchasing tab host. */
@Composable
fun DesktopPurchasingScreen(state: DesktopAppState, initialTab: String? = null) {
    val tabs = listOf("Suppliers", "Orders", "Receipts", "Payments")
    var tab by remember(initialTab) {
        mutableStateOf(tabs.indexOf(initialTab ?: "Suppliers").takeIf { it >= 0 } ?: 0)
    }
    val inheritedHeader = LocalDesktopPageHeader.current

    CompositionLocalProvider(
        LocalDesktopPageHeader provides {
            inheritedHeader?.invoke()
            DesktopSubTabRow(selectedTabIndex = tab, tabs = tabs, onSelect = { tab = it })
            Spacer(Modifier.height(8.dp))
        },
    ) {
        when (tabs.getOrNull(tab)) {
            "Suppliers" -> DesktopSuppliersScreen(state)
            "Orders" -> DesktopPurchaseOrdersScreen(state)
            "Receipts" -> DesktopGoodsReceiptsScreen(state)
            "Payments" -> DesktopSupplierPaymentsScreen(state)
        }
    }
}
