package com.whitelight.bakery.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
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
import com.whitelight.bakery.state.BakeryAppState
import com.whitelight.bakery.theme.Warning

/** Item catalogue and per-warehouse balances with weighted-average cost. */
@Composable
fun StockScreen(
    state: BakeryAppState,
    onNavigate: ((String, String?) -> Unit)? = null,
) {
    if (!state.canUseStockModule) {
        Box(modifier = Modifier.fillMaxSize().padding(16.dp)) {
            EmptyState("Stock is available to the owner, factory manager and store keeper.")
        }
        return
    }
    var balanceDateFilter by remember { mutableStateOf("") }
    val visibleBalances = state.balances.filter { balance ->
        balanceDateFilter.isBlank() || balance.updatedAt?.take(10) == balanceDateFilter
    }

    fun itemName(itemId: String): String =
        state.items.firstOrNull { it.id == itemId }?.let { stockItemName(it) } ?: itemId.take(8)

    fun warehouseLabel(warehouseId: String): String =
        state.warehouses.firstOrNull { it.id == warehouseId }?.code ?: warehouseId.take(8)

    BakeryLazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            BakeryDatePickerField(
                value = balanceDateFilter,
                onValueChange = { balanceDateFilter = it },
                label = "Balance updated date",
                modifier = Modifier.fillMaxWidth(),
                allowClear = true,
            )
        }
        item { StockMovementEntryCard(state) }
        if (onNavigate != null) {
            item {
                Text(
                    text = "Need more stock? Record a production batch or post a receipt/opening movement above.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = { onNavigate("Production", null) }) { Text("Open Production") }
            }
        }
        item { SectionTitle("Item catalogue (${state.items.size})") }
        if (state.items.isEmpty()) {
            item { EmptyState("No items configured yet.") }
        }
        items(state.items, key = { "item-${it.id}" }) { item ->
            SurfaceCard(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(text = "${item.code}  -  ${item.name}", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "${if (item.kind == "raw_material") "Raw material" else "Finished product"}  |  Unit: ${stockUnitLabel(item)}" +
                            if (item.isOptional) "  |  Optional" else "",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        text = "Reorder at ${stockBalanceText(item, item.reorderThreshold)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        item { SectionTitle("Stock balances (${visibleBalances.size})") }
        if (visibleBalances.isEmpty()) {
            val message = if (balanceDateFilter.isBlank()) {
                "No stock balances yet. Post an opening or receipt movement to start tracking."
            } else {
                "No stock balances were updated on $balanceDateFilter."
            }
            item { EmptyState(message) }
        }
        items(visibleBalances, key = { "balance-${it.id}" }) { balance ->
            val item = state.items.firstOrNull { it.id == balance.itemId }
            val low = item != null && balance.quantity <= item.reorderThreshold
            SurfaceCard(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            ) {
                Row(modifier = Modifier.padding(16.dp)) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = itemName(balance.itemId),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = "Warehouse ${warehouseLabel(balance.warehouseId)}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        balance.updatedAt?.let { updatedAt ->
                            Text(
                                text = "Updated ${updatedAt.take(10)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (low) {
                            Text(
                                text = "Below reorder level",
                                style = MaterialTheme.typography.bodySmall,
                                color = Warning,
                            )
                        }
                    }
                    Column {
                        Text(
                            text = item?.let { stockBalanceText(it, balance.quantity) } ?: balance.quantity.toString(),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        val displayQuantity = item
                            ?.let { stockDisplayWholeQuantity(it, balance.quantity).toDouble() }
                            ?: balance.quantity
                        val displayUnitCost = item
                            ?.let { packagingDisplayUnitPrice(it, balance.weightedAvgCost) }
                            ?: balance.weightedAvgCost
                        val totalCost = displayQuantity * displayUnitCost
                        Text(
                            text = "Unit Cost = ${formatWholeQuantityGrouped(displayUnitCost)}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            text = "Total Cost = ${formatMoney(totalCost)}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }
    }
}
