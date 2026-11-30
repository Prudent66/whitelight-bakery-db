package com.whitelight.bakery.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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

/** Item catalogue and per-warehouse weighted-average balances for the owner. */
@Composable
fun DesktopStockScreen(state: DesktopAppState) {
    fun itemName(id: String): String =
        state.items.firstOrNull { it.id == id }?.name ?: id.take(8)

    fun warehouseLabel(id: String): String =
        state.warehouses.firstOrNull { it.id == id }?.code ?: id.take(8)

    Row(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        horizontalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text("Items (${state.items.size})", style = MaterialTheme.typography.titleLarge, color = DesktopPrimary)
            Spacer(Modifier.height(8.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(state.items, key = { "item-${it.id}" }) { item ->
                    DesktopSurfaceCard(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = DesktopWhite),
                        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text("${item.code} - ${item.name}", style = MaterialTheme.typography.titleMedium, color = DesktopPrimary)
                            Text(
                                text = "${if (item.kind == "raw_material") "Raw material" else "Finished product"}  |  ${item.unit}" +
                                    if (item.isOptional) "  |  optional ingredient" else "",
                                style = MaterialTheme.typography.bodyMedium,
                                color = DesktopPrimary,
                            )
                            Text("Reorder at ${item.reorderThreshold}", style = MaterialTheme.typography.bodySmall, color = DesktopPrimary)
                        }
                    }
                }
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Text("Stock balances (${state.balances.size})", style = MaterialTheme.typography.titleLarge, color = DesktopPrimary)
            Spacer(Modifier.height(8.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(state.balances, key = { "balance-${it.id}" }) { balance ->
                    DesktopSurfaceCard(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = DesktopWhite),
                        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    ) {
                        Row(modifier = Modifier.padding(16.dp)) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(itemName(balance.itemId), style = MaterialTheme.typography.titleMedium, color = DesktopPrimary)
                                Text("Warehouse ${warehouseLabel(balance.warehouseId)}", style = MaterialTheme.typography.bodySmall, color = DesktopPrimary)
                            }
                            Column {
                                Text("${balance.quantity}", style = MaterialTheme.typography.titleMedium, color = DesktopPrimary)
                                Text("Avg cost ${money(balance.weightedAvgCost)}", style = MaterialTheme.typography.bodySmall, color = DesktopPrimary)
                            }
                        }
                    }
                }
            }
        }
    }
}
