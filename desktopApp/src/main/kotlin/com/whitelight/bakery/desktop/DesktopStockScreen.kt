package com.whitelight.bakery.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.whitelight.bakery.shared.formatMoney
import com.whitelight.bakery.shared.formatWholeQuantityGrouped
import com.whitelight.bakery.shared.packagingDisplayUnitPrice
import com.whitelight.bakery.shared.stockBalanceText
import com.whitelight.bakery.shared.stockDisplayWholeQuantity
import com.whitelight.bakery.shared.stockItemName
import com.whitelight.bakery.shared.stockUnitLabel

/** Item catalogue and per-warehouse weighted-average balances for the owner. */
@Composable
fun DesktopStockScreen(
    state: DesktopAppState,
    onNavigate: ((String, String?) -> Unit)? = null,
) {
    if (!state.canUseStockModule) {
        BakeryScrollableColumn(modifier = Modifier.fillMaxSize().padding(32.dp)) {
            DesktopEmptyState("Stock is available to the owner, factory manager and store keeper.")
        }
        return
    }
    var balanceDateFilter by remember { mutableStateOf("") }
    val visibleBalances = state.balances.filter { balance ->
        balanceDateFilter.isBlank() || balance.updatedAt?.take(10) == balanceDateFilter
    }

    fun itemName(id: String): String =
        state.items.firstOrNull { it.id == id }?.let { stockItemName(it) } ?: id.take(8)

    fun warehouseLabel(id: String): String =
        state.warehouses.firstOrNull { it.id == id }?.code ?: id.take(8)

    BakeryScrollableColumn(modifier = Modifier.fillMaxSize().padding(32.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
        ) {
        Column(modifier = Modifier.weight(1f)) {
            DesktopStockMovementEntryCard(state)
            if (onNavigate != null) {
                Text(
                    text = "Need more stock? Record a production batch or post a receipt/opening movement above.",
                    style = MaterialTheme.typography.bodySmall,
                    color = DesktopPrimary,
                )
                TextButton(onClick = { onNavigate("Production", null) }) { Text("Open Production") }
            }
            Spacer(Modifier.height(12.dp))
            Text("Items (${state.items.size})", style = MaterialTheme.typography.titleLarge, color = DesktopPrimary)
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                state.items.forEach { item ->
                    DesktopSurfaceCard(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = DesktopWhite),
                        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text("${item.code} - ${item.name}", style = MaterialTheme.typography.titleMedium, color = DesktopPrimary)
                            Text(
                                text = "${if (item.kind == "raw_material") "Raw material" else "Finished product"}  |  ${stockUnitLabel(item)}" +
                                    if (item.isOptional) "  |  optional ingredient" else "",
                                style = MaterialTheme.typography.bodyMedium,
                                color = DesktopPrimary,
                            )
                            Text(
                                "Reorder at ${stockBalanceText(item, item.reorderThreshold)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = DesktopPrimary,
                            )
                        }
                    }
                }
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Text("Stock balances (${visibleBalances.size})", style = MaterialTheme.typography.titleLarge, color = DesktopPrimary)
            Spacer(Modifier.height(8.dp))
            DesktopDatePickerField(
                value = balanceDateFilter,
                onValueChange = { balanceDateFilter = it },
                label = "Balance updated date",
                modifier = Modifier.fillMaxWidth(),
                allowClear = true,
            )
            Spacer(Modifier.height(8.dp))
            if (visibleBalances.isEmpty()) {
                DesktopEmptyState(
                    if (balanceDateFilter.isBlank()) "No stock balances yet."
                    else "No stock balances were updated on $balanceDateFilter.",
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                visibleBalances.forEach { balance ->
                    DesktopSurfaceCard(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = DesktopWhite),
                        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    ) {
                        Row(modifier = Modifier.padding(16.dp)) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(itemName(balance.itemId), style = MaterialTheme.typography.titleMedium, color = DesktopPrimary)
                                Text("Warehouse ${warehouseLabel(balance.warehouseId)}", style = MaterialTheme.typography.bodySmall, color = DesktopPrimary)
                                balance.updatedAt?.let {
                                    Text("Updated ${it.take(10)}", style = MaterialTheme.typography.bodySmall, color = DesktopMuted)
                                }
                            }
                            Column {
                                val item = state.items.firstOrNull { it.id == balance.itemId }
                                Text(
                                    item?.let { stockBalanceText(it, balance.quantity) }
                                        ?: balance.quantity.toString(),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = DesktopPrimary,
                                )
                                val displayQuantity = item
                                    ?.let { stockDisplayWholeQuantity(it, balance.quantity).toDouble() }
                                    ?: balance.quantity
                                val displayUnitCost = item
                                    ?.let { packagingDisplayUnitPrice(it, balance.weightedAvgCost) }
                                    ?: balance.weightedAvgCost
                                val totalCost = displayQuantity * displayUnitCost
                                Text("Unit Cost = ${formatWholeQuantityGrouped(displayUnitCost)}", style = MaterialTheme.typography.bodySmall, color = DesktopPrimary)
                                Text("Total Cost = ${formatMoney(totalCost)}", style = MaterialTheme.typography.bodySmall, color = DesktopPrimary)
                            }
                        }
                    }
                }
            }
        }
    }
}
}
