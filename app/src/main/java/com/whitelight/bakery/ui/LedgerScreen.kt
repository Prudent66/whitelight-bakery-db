package com.whitelight.bakery.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.whitelight.bakery.shared.receiptActorLabel
import com.whitelight.bakery.shared.signedStockQuantityText
import com.whitelight.bakery.shared.stockBalanceText
import com.whitelight.bakery.shared.stockItemName
import com.whitelight.bakery.state.BakeryAppState
import kotlin.math.abs

/** Read-only view of the append-only stock movement ledger. */
@Composable
fun LedgerScreen(state: BakeryAppState) {
    if (!state.canUseStockModule) {
        Box(modifier = Modifier.fillMaxSize().padding(16.dp)) {
            EmptyState("The stock ledger is available to the owner, factory manager and store keeper.")
        }
        return
    }
    var movementDateFilter by remember { mutableStateOf("") }
    val visibleEntries = state.ledger.filter { entry ->
        movementDateFilter.isBlank() || entry.createdAt?.take(10) == movementDateFilter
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
            Column {
                BakeryDatePickerField(
                    value = movementDateFilter,
                    onValueChange = { movementDateFilter = it },
                    label = "Movement date filter",
                    modifier = Modifier.fillMaxWidth(),
                    allowClear = true,
                )
                Spacer(Modifier.height(8.dp))
                StockMovementEntryCard(state)
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Last ${visibleEntries.size} movements (append-only)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            }
        }
        if (visibleEntries.isEmpty()) {
            item {
                EmptyState(
                    if (movementDateFilter.isBlank()) "No stock movements recorded yet."
                    else "No stock movements recorded on $movementDateFilter.",
                )
            }
        } else {
            items(visibleEntries, key = { it.id }) { entry ->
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
                                if (entry.createdByName != null || entry.createdByRole != null) {
                                    Text(
                                        text = "By ${receiptActorLabel(entry.createdByName, entry.createdByRole)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Column {
                                Text(
                                    text = state.items.firstOrNull { it.id == entry.itemId }
                                        ?.let { signedStockQuantityText(it, entry.quantityChange) }
                                        ?: "${entry.quantityChange}",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    text = state.items.firstOrNull { it.id == entry.itemId }
                                        ?.let { "Balance ${stockBalanceText(it, entry.balanceAfter)}" }
                                        ?: "Balance ${entry.balanceAfter}",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                if (entry.unitCost > 0.0) {
                                    Text(
                                        text = "Total cost ${money(abs(entry.quantityChange) * entry.unitCost)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.secondary,
                                    )
                                }
                            }
                        }
                    }
                }
        }
    }
}
