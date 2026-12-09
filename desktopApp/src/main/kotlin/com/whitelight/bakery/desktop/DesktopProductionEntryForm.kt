package com.whitelight.bakery.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.whitelight.bakery.shared.WasteLineInput

/**
 * Direct output/waste entry. complete_production_batch posts both in one
 * transaction, so this form lets an owner finish an in-progress batch from the
 * Outputs or Waste tab without going back to the batch list.
 */
@Composable
fun DesktopProductionEntryCard(
    state: DesktopAppState,
    mode: String,
) {
    if (!state.canManageProduction) return

    val requireWaste = mode == "waste"
    var expanded by remember { mutableStateOf(false) }
    var batchId by remember { mutableStateOf<String?>(null) }
    var producedText by remember { mutableStateOf("") }
    var wasteText by remember { mutableStateOf("") }
    var wasteReason by remember { mutableStateOf("") }
    var formError by remember { mutableStateOf<String?>(null) }

    val candidates = state.productionBatches.filter {
        (state.selectedFactoryId == null || it.factoryId == state.selectedFactoryId) &&
            it.status in setOf("planned", "in_progress")
    }
    val selectedBatch = candidates.firstOrNull { it.id == batchId }
    val plannedBatch = selectedBatch?.takeIf { it.status == "planned" }
    val inProgressBatch = selectedBatch?.takeIf { it.status == "in_progress" }
    val outputItemId = selectedBatch?.let { batch ->
        state.productionOutputs.firstOrNull { it.batchId == batch.id }?.itemId
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Button(onClick = { expanded = !expanded }) {
            Text(
                when {
                    expanded && requireWaste -> "Hide waste entry"
                    expanded -> "Hide output entry"
                    requireWaste -> "Record production waste"
                    else -> "Record production output"
                },
            )
        }
        if (expanded) {
            Spacer(Modifier.height(10.dp))
            DesktopFormCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        if (requireWaste) "Complete batch and record waste" else "Complete batch and record output",
                        style = MaterialTheme.typography.titleMedium,
                        color = DesktopPrimary,
                    )
                    Spacer(Modifier.height(8.dp))
                    if (candidates.isEmpty()) {
                        Text(
                            "No planned or in-progress batches. Create a batch in the Batches tab first.",
                            style = MaterialTheme.typography.bodySmall,
                            color = DesktopMuted,
                        )
                    } else {
                        DesktopPickerMenu(
                            "Batch",
                            candidates.map { it.id to "${it.batchNumber} (${it.status.replace('_', ' ')})" },
                            batchId,
                        ) { batchId = it }
                        if (plannedBatch != null) {
                            Spacer(Modifier.height(8.dp))
                            Button(
                                onClick = { state.startProductionBatch(plannedBatch.id) { formError = it } },
                                modifier = Modifier.fillMaxWidth(),
                                enabled = !state.isSaving,
                            ) { Text("Start this batch") }
                        }
                        if (inProgressBatch != null) {
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                OutlinedTextField(
                                    value = producedText,
                                    onValueChange = { producedText = it },
                                    label = { Text("Produced quantity") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                                OutlinedTextField(
                                    value = wasteText,
                                    onValueChange = { wasteText = it },
                                    label = {
                                        Text(if (requireWaste) "Waste quantity" else "Waste quantity (optional)")
                                    },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = wasteReason,
                                onValueChange = { wasteReason = it },
                                label = { Text("Waste reason (optional)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(8.dp))
                            DesktopErrorCard(formError, onDismiss = { formError = null })
                            Button(
                                onClick = {
                                    val produced = producedText.toDoubleOrNull()
                                    val waste = wasteText.toDoubleOrNull()
                                    if (produced == null || produced <= 0) {
                                        formError = "Enter a positive produced quantity."
                                    } else if (requireWaste && (waste == null || waste <= 0)) {
                                        formError = "Enter a positive waste quantity."
                                    } else if (waste != null && waste > 0 && outputItemId == null) {
                                        formError = "The batch output item is not available yet."
                                    } else {
                                        val lines = if (waste != null && waste > 0 && outputItemId != null) {
                                            listOf(
                                                WasteLineInput(
                                                    outputItemId,
                                                    waste,
                                                    wasteReason.takeIf { it.isNotBlank() },
                                                ),
                                            )
                                        } else {
                                            emptyList()
                                        }
                                        state.completeProductionBatch(
                                            batchId = inProgressBatch.id,
                                            producedQuantity = produced,
                                            wasteLines = lines,
                                        ) { error ->
                                            formError = error
                                            if (error == null) {
                                                batchId = null
                                                producedText = ""
                                                wasteText = ""
                                                wasteReason = ""
                                                expanded = false
                                            }
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                                enabled = !state.isSaving,
                            ) { Text(if (state.isSaving) "Saving..." else "Save output & waste") }
                        }
                        DesktopErrorCard(formError, onDismiss = { formError = null })
                    }
                }
            }
        }
    }
}
