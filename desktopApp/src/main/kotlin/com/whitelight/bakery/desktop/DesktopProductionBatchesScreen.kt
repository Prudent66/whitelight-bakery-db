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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.whitelight.bakery.shared.formatWholeQuantity
import com.whitelight.bakery.shared.stockUnitLabel
import com.whitelight.bakery.shared.ProductionBatch
import com.whitelight.bakery.shared.WasteLineInput

/** Batch start validates stock; start/complete post through Phase 3 atomically. */
@Composable
fun DesktopProductionBatchesScreen(state: DesktopAppState) {
    var recipeId by remember { mutableStateOf<String?>(null) }
    var inputWarehouseId by remember { mutableStateOf<String?>(null) }
    var outputWarehouseId by remember { mutableStateOf<String?>(null) }
    var multiplier by remember { mutableStateOf("1") }
    var plannedDate by remember { mutableStateOf(desktopTodayIsoDate()) }
    var notes by remember { mutableStateOf("") }
    var formError by remember { mutableStateOf<String?>(null) }
    var actionError by remember { mutableStateOf<String?>(null) }
    var batchDateFilter by remember { mutableStateOf("") }

    fun warehouseLabel(id: String?): String =
        state.warehouses.firstOrNull { it.id == id }?.code ?: "Select warehouse"

    val visibleRecipes = if (state.selectedFactoryId == null) {
        state.recipes.filter { it.isActive }
    } else {
        state.recipes.filter { it.isActive && it.factoryId == state.selectedFactoryId }
    }
    val recipeFactoryId = state.recipes.firstOrNull { it.id == recipeId }?.factoryId
    val factoryWarehouses = if (recipeFactoryId == null) {
        emptyList()
    } else {
        state.warehouses.filter { it.factoryId == recipeFactoryId }
    }
    val scopedBatches = if (state.selectedFactoryId == null) {
        state.productionBatches
    } else {
        state.productionBatches.filter { it.factoryId == state.selectedFactoryId }
    }
    val visibleBatches = scopedBatches.filter { batch ->
        batchDateFilter.isBlank() || batch.plannedDate == batchDateFilter
    }

    BakeryLazyColumn(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Column {
        Text("Production batches (${visibleBatches.size})", style = MaterialTheme.typography.titleLarge, color = DesktopPrimary)
        Spacer(Modifier.height(8.dp))
        DesktopFormCard(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = DesktopWhite),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        ) {
            Row(modifier = Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    DesktopPickerMenu("Recipe", visibleRecipes.map { it.id to "${it.code} - ${it.name}" }, recipeId) {
                        recipeId = it; inputWarehouseId = null; outputWarehouseId = null
                    }
                    Spacer(Modifier.height(8.dp))
                    DesktopPickerMenu("Input warehouse", factoryWarehouses.map { it.id to "${it.code} (${it.name})" }, inputWarehouseId) { inputWarehouseId = it }
                }
                Column(modifier = Modifier.weight(1f)) {
                    DesktopPickerMenu("Output warehouse", factoryWarehouses.map { it.id to "${it.code} (${it.name})" }, outputWarehouseId) { outputWarehouseId = it }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = multiplier, onValueChange = { multiplier = it }, label = { Text("Batch multiplier") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                Column(modifier = Modifier.weight(1f)) {
                    DesktopDatePickerField(
                        value = plannedDate,
                        onValueChange = { plannedDate = it },
                        label = "Planned date",
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes (optional)") }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = {
                        val factor = multiplier.toDoubleOrNull()
                        if (recipeId == null || inputWarehouseId == null || outputWarehouseId == null || factor == null || factor <= 0) {
                            formError = "Choose a recipe and both warehouses, then enter a positive multiplier."
                        } else {
                            state.createProductionBatch(
                                recipeId!!, inputWarehouseId!!, outputWarehouseId!!,
                                plannedDate, factor,
                                notes.takeIf { it.isNotBlank() },
                            ) { error ->
                                formError = error
                                if (error == null) {
                                    multiplier = "1"
                                    plannedDate = desktopTodayIsoDate()
                                    notes = ""
                                }
                            }
                        }
                    }) { Text("Create batch") }
                }
            }
            DesktopErrorCard(
                formError,
                onDismiss = { formError = null },
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }

        Spacer(Modifier.height(12.dp))
        DesktopErrorCard(actionError, onDismiss = { actionError = null })
        DesktopDatePickerField(
            value = batchDateFilter,
            onValueChange = { batchDateFilter = it },
            label = "Planned date filter",
            modifier = Modifier.fillMaxWidth(),
            allowClear = true,
        )
        Spacer(Modifier.height(12.dp))
            }
        }
        if (visibleBatches.isEmpty()) {
            item {
                DesktopEmptyState(
                    if (batchDateFilter.isBlank()) "No production batches yet."
                    else "No production batches planned for $batchDateFilter.",
                )
            }
        }
        items(visibleBatches, key = { it.id }) { batch ->
                val summary = state.batchSummaries.firstOrNull { it.batchId == batch.id }
                val recipe = state.recipes.firstOrNull { it.id == batch.recipeId }
                val outputItemId = state.productionOutputs.firstOrNull { it.batchId == batch.id }?.itemId
                BatchRow(
                    state, batch,
                    "${recipe?.code ?: ""} - ${recipe?.name ?: ""}",
                    warehouseLabel(batch.inputWarehouseId),
                    warehouseLabel(batch.outputWarehouseId),
                    summary?.yieldPct,
                    summary?.consumedCost,
                    outputItemId,
                ) { error -> actionError = error }
            }
        }
}

@Composable
private fun BatchRow(
    state: DesktopAppState,
    batch: ProductionBatch,
    recipeLabel: String,
    inputWarehouse: String,
    outputWarehouse: String,
    yieldPct: Double?,
    consumedCost: Double?,
    outputItemId: String?,
    onError: (String?) -> Unit,
) {
    var producedText by remember { mutableStateOf("") }
    var wasteQty by remember { mutableStateOf("") }
    var wasteReason by remember { mutableStateOf("") }

    DesktopSurfaceCard(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = DesktopWhite),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Row(modifier = Modifier.padding(16.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("${batch.batchNumber} | ${batch.status}", style = MaterialTheme.typography.titleMedium, color = DesktopPrimary)
                Text(recipeLabel, style = MaterialTheme.typography.bodyMedium, color = DesktopPrimary)
                val outputUnit = state.items.firstOrNull { it.id == outputItemId }
                    ?.let { stockUnitLabel(it) }
                    ?: "units"
                Text(
                    "$inputWarehouse -> $outputWarehouse | planned " +
                        "${formatWholeQuantity(batch.plannedOutputQuantity)} $outputUnit x${batch.multiplier}",
                    style = MaterialTheme.typography.bodySmall,
                    color = DesktopPrimary,
                )
                Text("Yield ${yieldPct ?: 0.0}% | Material cost ${money(consumedCost ?: 0.0)}", style = MaterialTheme.typography.bodySmall, color = DesktopPrimary)
            }
            Column {
                if (batch.status == "planned") {
                    Button(onClick = { state.startProductionBatch(batch.id, onError) }) { Text("Start") }
                    TextButton(onClick = { state.cancelProductionBatch(batch.id, onError) }) { Text("Cancel") }
                }
                if (batch.status == "in_progress") {
                    OutlinedTextField(value = producedText, onValueChange = { producedText = it }, label = { Text("Produced") }, singleLine = true)
                    OutlinedTextField(value = wasteQty, onValueChange = { wasteQty = it }, label = { Text("Waste qty") }, singleLine = true)
                    OutlinedTextField(value = wasteReason, onValueChange = { wasteReason = it }, label = { Text("Waste reason") }, singleLine = true)
                    Button(onClick = {
                        val produced = producedText.toDoubleOrNull()
                        val waste = wasteQty.toDoubleOrNull()
                        if (produced == null || produced <= 0) {
                            onError("Enter a positive produced quantity.")
                        } else {
                            val lines = if (waste != null && waste > 0 && outputItemId != null) {
                                listOf(WasteLineInput(outputItemId, waste, wasteReason.takeIf { it.isNotBlank() }))
                            } else {
                                emptyList()
                            }
                            state.completeProductionBatch(batch.id, produced, lines) { error ->
                                onError(error)
                                if (error == null) { producedText = ""; wasteQty = ""; wasteReason = "" }
                            }
                        }
                    }) { Text("Complete") }
                }
            }
        }
    }
}
