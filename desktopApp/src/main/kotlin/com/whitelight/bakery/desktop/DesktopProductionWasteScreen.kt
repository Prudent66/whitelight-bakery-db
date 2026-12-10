package com.whitelight.bakery.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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

/** Waste posted alongside finished output (read-only). */
@Composable
fun DesktopProductionWasteScreen(state: DesktopAppState) {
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
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Column {
                Text(
                    "Production waste (${waste.size}) - ${formatWholeQuantity(totalWaste)} units",
                    style = MaterialTheme.typography.titleLarge,
                    color = DesktopPrimary,
                )
                Spacer(Modifier.height(12.dp))
                DesktopProductionEntryCard(state, "waste")
                Spacer(Modifier.height(12.dp))
            }
        }
        items(waste, key = { it.id }) { row ->
                DesktopSurfaceCard(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = DesktopWhite),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                ) {
                    Row(modifier = Modifier.padding(16.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(batchLabel(row.batchId), style = MaterialTheme.typography.titleMedium, color = DesktopPrimary)
                            Text(itemLabel(row.itemId), style = MaterialTheme.typography.bodyMedium, color = DesktopPrimary)
                            Text(row.reason ?: "No reason given", style = MaterialTheme.typography.bodySmall, color = DesktopPrimary)
                        }
                        Column {
                            Text(
                                text = state.items.firstOrNull { it.id == row.itemId }?.let {
                                    stockBalanceText(it, row.quantity)
                                } ?: "${row.quantity}",
                                style = MaterialTheme.typography.titleMedium,
                                color = DesktopPrimary,
                            )
                            Text("unit cost ${money(row.unitCost)}", style = MaterialTheme.typography.bodySmall, color = DesktopPrimary)
                            Text(row.status, style = MaterialTheme.typography.labelSmall, color = DesktopPrimary)
                        }
                    }
                }
        }
    }
}
