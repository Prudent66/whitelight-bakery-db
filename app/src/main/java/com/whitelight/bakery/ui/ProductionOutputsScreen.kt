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
import com.whitelight.bakery.state.BakeryAppState

/** Finished goods posted by production batches (read-only, ledger-backed). */
@Composable
fun ProductionOutputsScreen(state: BakeryAppState) {
    fun itemLabel(id: String): String =
        state.items.firstOrNull { it.id == id }?.let { "${it.code} - ${it.name} - ${it.unit}" } ?: id.take(8)

    fun batchLabel(id: String): String =
        state.productionBatches.firstOrNull { it.id == id }?.batchNumber ?: id.take(8)

    val visibleBatchIds = state.productionBatches
        .filter { state.selectedFactoryId == null || it.factoryId == state.selectedFactoryId }
        .map { it.id }
        .toSet()
    val outputs = state.productionOutputs.filter { it.batchId in visibleBatchIds }
    val totalProduced = outputs.filter { it.status == "posted" }.sumOf { it.producedQuantity }

    BakeryLazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Column {
                Text(
                    text = "Finished output: ${outputs.size} line(s), $totalProduced produced",
                    style = MaterialTheme.typography.titleMedium,
                )
                ProductionEntryCard(state, "output")
            }
        }
        if (outputs.isEmpty()) {
            item { EmptyState("No finished output recorded yet. Complete a production batch first.") }
        } else {
            items(outputs, key = { it.id }) { output ->
                    SurfaceCard(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    ) {
                        Row(modifier = Modifier.padding(16.dp)) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(batchLabel(output.batchId), style = MaterialTheme.typography.titleMedium)
                                Text(itemLabel(output.itemId), style = MaterialTheme.typography.bodyMedium)
                                Text("Planned ${output.plannedQuantity}", style = MaterialTheme.typography.bodySmall)
                            }
                            Column {
                                Text("${output.producedQuantity}", style = MaterialTheme.typography.titleMedium)
                                Text("unit cost ${money(output.unitCost)}", style = MaterialTheme.typography.bodySmall)
                                Text(output.status, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
        }
    }
}
