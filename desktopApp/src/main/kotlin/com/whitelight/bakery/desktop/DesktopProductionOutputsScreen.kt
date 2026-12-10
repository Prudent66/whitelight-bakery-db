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

/** Finished goods posted by production batches (read-only). */
@Composable
fun DesktopProductionOutputsScreen(state: DesktopAppState) {
    fun itemLabel(id: String): String =
        state.items.firstOrNull { it.id == id }?.let { stockItemLabel(it) } ?: id.take(8)

    fun batchLabel(id: String): String =
        state.productionBatches.firstOrNull { it.id == id }?.batchNumber ?: id.take(8)

    val visibleBatchIds = state.productionBatches
        .filter { state.selectedFactoryId == null || it.factoryId == state.selectedFactoryId }
        .map { it.id }
        .toSet()
    val outputs = state.productionOutputs.filter { it.batchId in visibleBatchIds }
    val totalProduced = outputs.filter { it.status == "posted" }.sumOf { it.producedQuantity }

    BakeryLazyColumn(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Column {
                Text(
                    "Finished output (${outputs.size}) - ${formatWholeQuantity(totalProduced)} produced",
                    style = MaterialTheme.typography.titleLarge,
                    color = DesktopPrimary,
                )
                Spacer(Modifier.height(12.dp))
                DesktopProductionEntryCard(state, "output")
                Spacer(Modifier.height(12.dp))
            }
        }
        items(outputs, key = { it.id }) { output ->
                DesktopSurfaceCard(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = DesktopWhite),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                ) {
                    Row(modifier = Modifier.padding(16.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(batchLabel(output.batchId), style = MaterialTheme.typography.titleMedium, color = DesktopPrimary)
                            Text(itemLabel(output.itemId), style = MaterialTheme.typography.bodyMedium, color = DesktopPrimary)
                            Text(
                                text = state.items.firstOrNull { it.id == output.itemId }?.let {
                                    "Planned ${stockBalanceText(it, output.plannedQuantity)}"
                                } ?: "Planned ${output.plannedQuantity}",
                                style = MaterialTheme.typography.bodySmall,
                                color = DesktopPrimary,
                            )
                        }
                        Column {
                            Text(
                                text = state.items.firstOrNull { it.id == output.itemId }?.let {
                                    stockBalanceText(it, output.producedQuantity)
                                } ?: "${output.producedQuantity}",
                                style = MaterialTheme.typography.titleMedium,
                                color = DesktopPrimary,
                            )
                            Text("unit cost ${money(output.unitCost)}", style = MaterialTheme.typography.bodySmall, color = DesktopPrimary)
                            Text(output.status, style = MaterialTheme.typography.labelSmall, color = DesktopPrimary)
                        }
                    }
                }
        }
    }
}
