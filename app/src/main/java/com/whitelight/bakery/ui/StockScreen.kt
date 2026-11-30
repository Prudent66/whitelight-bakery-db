package com.whitelight.bakery.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.whitelight.bakery.state.BakeryAppState
import com.whitelight.bakery.theme.Warning

/** Item catalogue and per-warehouse balances with weighted-average cost. */
@Composable
fun StockScreen(state: BakeryAppState) {
    fun itemName(itemId: String): String =
        state.items.firstOrNull { it.id == itemId }?.name ?: itemId.take(8)

    fun warehouseLabel(warehouseId: String): String =
        state.warehouses.firstOrNull { it.id == warehouseId }?.code ?: warehouseId.take(8)

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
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
                        text = "${if (item.kind == "raw_material") "Raw material" else "Finished product"}  |  Unit: ${item.unit}" +
                            if (item.isOptional) "  |  Optional" else "",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        text = "Reorder at ${item.reorderThreshold} ${item.unit}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        item { SectionTitle("Stock balances (${state.balances.size})") }
        if (state.balances.isEmpty()) {
            item { EmptyState("No stock balances yet. Post an opening or receipt movement to start tracking.") }
        }
        items(state.balances, key = { "balance-${it.id}" }) { balance ->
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
                        if (low) {
                            Text(
                                text = "Below reorder level",
                                style = MaterialTheme.typography.bodySmall,
                                color = Warning,
                            )
                        }
                    }
                    Column {
                        Text(text = "${balance.quantity}", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Avg cost ${balance.weightedAvgCost}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }
    }
}
