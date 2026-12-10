package com.whitelight.bakery.ui

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.whitelight.bakery.shared.formatWholeQuantity
import com.whitelight.bakery.shared.stockBalanceText
import com.whitelight.bakery.shared.stockItemLabel
import com.whitelight.bakery.state.BakeryAppState

/** Waste posted alongside finished output (read-only, ledger-backed). */
@Composable
fun ProductionWasteScreen(state: BakeryAppState) {
    fun itemLabel(id: String): String =
        state.items.firstOrNull { it.id == id }?.let { stockItemLabel(it) } ?: id.take(8)

    fun batchLabel(id: String): String =
        state.productionBatches.firstOrNull { it.id == id }?.batchNumber ?: id.take(8)

    val visibleBatchIds = state.productionBatches
        .filter { state.selectedFactoryId == null || it.factoryId == state.selectedFactoryId }
        .map { it.id }
        .toSet()
    val waste = state.productionWaste.filter { it.batchId in visibleBatchIds }
    val totalWaste = waste.filter { it.status == "posted" }.sumOf { it.quantity }

    BakeryLazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Column {
                Text(
                    text = "Production waste: ${waste.size} line(s), ${formatWholeQuantity(totalWaste)} units",
                    style = MaterialTheme.typography.titleMedium,
                )
                ProductionEntryCard(state, "waste")
            }
        }
        if (waste.isEmpty()) {
            item { EmptyState("No waste recorded yet. Waste is entered when a batch is completed.") }
        } else {
            items(waste, key = { it.id }) { row ->
                    SurfaceCard(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    ) {
                        Row(modifier = Modifier.padding(16.dp)) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(batchLabel(row.batchId), style = MaterialTheme.typography.titleMedium)
                                Text(itemLabel(row.itemId), style = MaterialTheme.typography.bodyMedium)
                                Text(row.reason ?: "No reason given", style = MaterialTheme.typography.bodySmall)
                            }
                            Column {
                                Text(
                                    text = state.items.firstOrNull { it.id == row.itemId }?.let {
                                        stockBalanceText(it, row.quantity)
                                    } ?: "${row.quantity}",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text("unit cost ${money(row.unitCost)}", style = MaterialTheme.typography.bodySmall)
                                Text(row.status, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
        }
    }
}
