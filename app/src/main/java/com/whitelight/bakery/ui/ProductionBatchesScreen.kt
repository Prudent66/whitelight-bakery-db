package com.whitelight.bakery.ui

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
import com.whitelight.bakery.shared.ProductionBatch
import com.whitelight.bakery.shared.WasteLineInput
import com.whitelight.bakery.shared.formatWholeQuantity
import com.whitelight.bakery.shared.stockUnitLabel
import com.whitelight.bakery.state.BakeryAppState

/** Batches start with a stock check, consume materials on start and finish atomically. */
@Composable
fun ProductionBatchesScreen(state: BakeryAppState) {
    var showForm by remember { mutableStateOf(false) }
    var recipeId by remember { mutableStateOf<String?>(null) }
    var inputWarehouseId by remember { mutableStateOf<String?>(null) }
    var outputWarehouseId by remember { mutableStateOf<String?>(null) }
    var multiplier by remember { mutableStateOf("1") }
    var plannedDate by remember { mutableStateOf(todayIsoDate()) }
    var notes by remember { mutableStateOf("") }
    var formError by remember { mutableStateOf<String?>(null) }
    var actionError by remember { mutableStateOf<String?>(null) }
    var batchDateFilter by remember { mutableStateOf("") }

    fun recipeLabel(id: String?): String =
        state.recipes.firstOrNull { it.id == id }?.let { "${it.code} - ${it.name}" } ?: "Select recipe"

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
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Column {
        if (state.canManageProduction) {
            Button(onClick = { showForm = !showForm }) {
                Text(if (showForm) "Hide batch form" else "New production batch")
            }
        }
        if (showForm && state.canManageProduction) {
            Spacer(Modifier.height(8.dp))
            BakeryFormCard(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    PickerMenu(
                        label = "Recipe",
                        options = visibleRecipes.map { it.id to "${it.code} - ${it.name}" },
                        selectedId = recipeId,
                        onSelect = { recipeId = it; inputWarehouseId = null; outputWarehouseId = null },
                    )
                    Spacer(Modifier.height(8.dp))
                    PickerMenu(
                        label = "Input warehouse",
                        options = factoryWarehouses.map { it.id to "${it.code} (${it.name})" },
                        selectedId = inputWarehouseId,
                        onSelect = { inputWarehouseId = it },
                    )
                    Spacer(Modifier.height(8.dp))
                    PickerMenu(
                        label = "Output warehouse",
                        options = factoryWarehouses.map { it.id to "${it.code} (${it.name})" },
                        selectedId = outputWarehouseId,
                        onSelect = { outputWarehouseId = it },
                    )
                    Spacer(Modifier.height(8.dp))
                    DecimalTextField(value = multiplier, onValueChange = { multiplier = it }, label = "Batch multiplier", modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    BakeryDatePickerField(
                        value = plannedDate,
                        onValueChange = { plannedDate = it },
                        label = "Planned date",
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes (optional)") }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    ErrorBanner(formError, onDismiss = { formError = null })
                    Button(
                        onClick = {
                            val factor = multiplier.toDoubleOrNull()
                            if (recipeId == null || inputWarehouseId == null || outputWarehouseId == null || factor == null || factor <= 0) {
                                formError = "Choose a recipe and both warehouses, then enter a positive multiplier."
                            } else {
                                state.createProductionBatch(
                                    recipeId = recipeId!!,
                                    inputWarehouseId = inputWarehouseId!!,
                                    outputWarehouseId = outputWarehouseId!!,
                                    plannedDate = plannedDate,
                                    multiplier = factor,
                                    notes = notes.takeIf { it.isNotBlank() },
                                ) { error ->
                                    formError = error
                                    if (error == null) {
                                        showForm = false
                                        multiplier = "1"
                                        plannedDate = todayIsoDate()
                                        notes = ""
                                    }
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Create batch") }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        ErrorBanner(actionError, onDismiss = { actionError = null })
        BakeryDatePickerField(
            value = batchDateFilter,
            onValueChange = { batchDateFilter = it },
            label = "Planned date filter",
            modifier = Modifier.fillMaxWidth(),
            allowClear = true,
        )
        Spacer(Modifier.height(8.dp))
        Text("Production batches (${visibleBatches.size})", style = MaterialTheme.typography.titleMedium)
            }
        }
        if (visibleBatches.isEmpty()) {
            item {
                EmptyState(
                    if (batchDateFilter.isBlank()) "No production batches yet."
                    else "No production batches planned for $batchDateFilter.",
                )
            }
        } else {
            items(visibleBatches, key = { it.id }) { batch ->
                    val summary = state.batchSummaries.firstOrNull { it.batchId == batch.id }
                    val outputItemId = state.productionOutputs.firstOrNull { it.batchId == batch.id }?.itemId
                    BatchRow(state, batch, recipeLabel(batch.recipeId), warehouseLabel(batch.inputWarehouseId), warehouseLabel(batch.outputWarehouseId), summary?.yieldPct, summary?.consumedCost, outputItemId) { error ->
                        actionError = error
                    }
                }
        }
    }
}

@Composable
private fun BatchRow(
    state: BakeryAppState,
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

    SurfaceCard(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text("${batch.batchNumber}  |  ${batch.status}", style = MaterialTheme.typography.titleMedium)
            Text(recipeLabel, style = MaterialTheme.typography.bodyMedium)
            val outputUnit = state.items.firstOrNull { it.id == outputItemId }
                ?.let { stockUnitLabel(it) }
                ?: "units"
            Text(
                "$inputWarehouse -> $outputWarehouse  |  planned " +
                    "${formatWholeQuantity(batch.plannedOutputQuantity)} $outputUnit x${batch.multiplier}",
                style = MaterialTheme.typography.bodySmall,
            )
            if (yieldPct != null || consumedCost != null) {
                Text(
                    text = "Yield ${formatWholeQuantity(yieldPct ?: 0.0)}%  |  Material cost ${money(consumedCost ?: 0.0)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (state.canManageProduction && batch.status == "planned") {
                Row {
                    Button(onClick = { state.startProductionBatch(batch.id, onError) }) { Text("Start") }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { state.cancelProductionBatch(batch.id, onError) }) { Text("Cancel") }
                }
            }
            if (state.canManageProduction && batch.status == "in_progress") {
                DecimalTextField(value = producedText, onValueChange = { producedText = it }, label = "Produced quantity", modifier = Modifier.fillMaxWidth())
                DecimalTextField(value = wasteQty, onValueChange = { wasteQty = it }, label = "Waste quantity (optional)", modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = wasteReason, onValueChange = { wasteReason = it }, label = { Text("Waste reason (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Button(
                    onClick = {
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
                                if (error == null) {
                                    producedText = ""
                                    wasteQty = ""
                                    wasteReason = ""
                                }
                            }
                        }
                    },
                ) { Text("Complete batch") }
            }
        }
    }
}
