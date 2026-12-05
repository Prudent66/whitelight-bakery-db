package com.whitelight.bakery.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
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
import com.whitelight.bakery.state.BakeryAppState

private data class StockMovementKind(
    val type: String,
    val label: String,
    val sign: Int,
)

private val STOCK_MOVEMENT_KINDS = listOf(
    StockMovementKind("opening", "Opening stock", 1),
    StockMovementKind("receipt", "Receipt / stock in", 1),
    StockMovementKind("adjustment", "Adjustment increase", 1),
    StockMovementKind("adjustment", "Adjustment decrease", -1),
    StockMovementKind("issue", "Issue / stock out", -1),
    StockMovementKind("waste", "Waste / spoilage", -1),
)

/** Direct stock entry shared by the Stock and Ledger tabs. */
@Composable
fun StockMovementEntryCard(state: BakeryAppState) {
    if (!state.canUseStockTools) return

    var expanded by remember { mutableStateOf(false) }
    var warehouseId by remember { mutableStateOf<String?>(null) }
    var itemId by remember { mutableStateOf<String?>(null) }
    var kindIndex by remember { mutableStateOf(0) }
    var quantityText by remember { mutableStateOf("") }
    var unitCostText by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var formError by remember { mutableStateOf<String?>(null) }

    val kind = STOCK_MOVEMENT_KINDS[kindIndex]
    val visibleWarehouses = state.warehouses.filter { warehouse ->
        state.selectedFactoryId == null || warehouse.factoryId == state.selectedFactoryId
    }
    val visibleItems = state.items.filter { it.isActive }
    val selectedWarehouse = visibleWarehouses.firstOrNull { it.id == warehouseId }

    Column(modifier = Modifier.fillMaxWidth()) {
        Button(onClick = { expanded = !expanded }) {
            Text(if (expanded) "Hide stock entry" else "Record stock movement")
        }
        if (expanded) {
            Spacer(Modifier.height(8.dp))
            BakeryFormCard(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Stock entry", style = MaterialTheme.typography.titleMedium)
                    if (visibleWarehouses.size <= 1) {
                        Text(
                            "Only one warehouse is available for this factory. Post the entry here; " +
                                "ask the owner to add another warehouse for transfers.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    PickerMenu(
                        label = "Warehouse",
                        options = visibleWarehouses.map { it.id to "${it.code} (${it.name})" },
                        selectedId = warehouseId,
                        onSelect = { warehouseId = it },
                    )
                    Spacer(Modifier.height(8.dp))
                    PickerMenu(
                        label = "Item",
                        options = visibleItems.map { it.id to "${it.code} - ${it.name} (${it.unit})" },
                        selectedId = itemId,
                        onSelect = { itemId = it },
                    )
                    Spacer(Modifier.height(8.dp))
                    PickerMenu(
                        label = "Movement",
                        options = STOCK_MOVEMENT_KINDS.mapIndexed { index, value -> index.toString() to value.label },
                        selectedId = kindIndex.toString(),
                        onSelect = { kindIndex = it.toIntOrNull() ?: 0 },
                    )
                    Spacer(Modifier.height(8.dp))
                    DecimalTextField(
                        value = quantityText,
                        onValueChange = { quantityText = it },
                        label = "Quantity",
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    DecimalTextField(
                        value = unitCostText,
                        onValueChange = { unitCostText = it },
                        label = "Unit cost (optional)",
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text("Notes (optional)") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    ErrorBanner(formError, onDismiss = { formError = null })
                    Button(
                        onClick = {
                            val quantity = quantityText.toDoubleOrNull()
                            val unitCost = unitCostText.toDoubleOrNull() ?: 0.0
                            if (selectedWarehouse == null || itemId == null || quantity == null || quantity <= 0) {
                                formError = "Choose a warehouse and item, then enter a positive quantity."
                            } else {
                                state.postStockMovement(
                                    factoryId = selectedWarehouse.factoryId,
                                    warehouseId = selectedWarehouse.id,
                                    itemId = itemId!!,
                                    movementType = kind.type,
                                    quantityChange = quantity * kind.sign,
                                    unitCost = unitCost,
                                    notes = notes.takeIf { it.isNotBlank() },
                                ) { error: String? ->
                                    formError = error
                                    if (error == null) {
                                        quantityText = ""
                                        unitCostText = ""
                                        notes = ""
                                    }
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Post movement") }
                }
            }
        }
    }
}
