package com.whitelight.bakery.ui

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
import com.whitelight.bakery.state.BakeryAppState

/** Host for Suppliers / Purchase Orders / Goods Receipts / Supplier Payments. */
@Composable
fun PurchasingScreen(state: BakeryAppState) {
    var tab by remember { mutableStateOf(0) }
    val tabs = listOf("Suppliers", "Orders", "Receipts", "Payments")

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
            "Suppliers" -> SuppliersScreen(state)
            "Orders" -> PurchaseOrdersScreen(state)
            "Receipts" -> GoodsReceiptsScreen(state)
            "Payments" -> SupplierPaymentsScreen(state)
        }
    }
}
