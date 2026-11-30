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

/** Read-only view of the append-only stock movement ledger. */
@Composable
fun LedgerScreen(state: BakeryAppState) {
    fun itemName(itemId: String): String =
        state.items.firstOrNull { it.id == itemId }?.name ?: itemId.take(8)

    fun warehouseLabel(warehouseId: String): String =
        state.warehouses.firstOrNull { it.id == warehouseId }?.code ?: warehouseId.take(8)

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Text(
            text = "Last ${state.ledger.size} movements (append-only)",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 8.dp),
        )
        if (state.ledger.isEmpty()) {
            EmptyState("No stock movements recorded yet.")
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(state.ledger, key = { it.id }) { entry ->
                    SurfaceCard(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    ) {
                        Row(modifier = Modifier.padding(16.dp)) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(text = itemName(entry.itemId), style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "${entry.movementType}  |  ${warehouseLabel(entry.warehouseId)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Text(
                                    text = entry.createdAt?.take(10) ?: "",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Column {
                                Text(
                                    text = if (entry.quantityChange > 0) "+${entry.quantityChange}" else "${entry.quantityChange}",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    text = "Balance ${entry.balanceAfter}",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
