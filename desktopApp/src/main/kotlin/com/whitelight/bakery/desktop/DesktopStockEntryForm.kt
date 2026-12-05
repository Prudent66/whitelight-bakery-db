package com.whitelight.bakery.desktop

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

private data class DesktopStockMovementKind(
    val type: String,
    val label: String,
    val sign: Int,
)

private val DESKTOP_STOCK_MOVEMENT_KINDS = listOf(
    DesktopStockMovementKind("opening", "Opening stock", 1),
    DesktopStockMovementKind("receipt", "Receipt / stock in", 1),
    DesktopStockMovementKind("adjustment", "Adjustment increase", 1),
    DesktopStockMovementKind("adjustment", "Adjustment decrease", -1),
    DesktopStockMovementKind("issue", "Issue / stock out", -1),
    DesktopStockMovementKind("waste", "Waste / spoilage", -1),
)

/** Direct stock entry shared by the Stock and Ledger modules. */
@Composable
fun DesktopStockMovementEntryCard(state: DesktopAppState) {
    if (!state.canUseStockTools) return

    var expanded by remember { mutableStateOf(false) }
    var warehouseId by remember { mutableStateOf<String?>(null) }
    var itemId by remember { mutableStateOf<String?>(null) }
    var kindIndex by remember { mutableStateOf(0) }
    var quantityText by remember { mutableStateOf("") }
    var unitCostText by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var formError by remember { mutableStateOf<String?>(null) }

    val kind = DESKTOP_STOCK_MOVEMENT_KINDS[kindIndex]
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
            Spacer(Modifier.height(10.dp))
            DesktopFormCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Stock entry", style = MaterialTheme.typography.titleMedium, color = DesktopPrimary)
                    if (visibleWarehouses.size <= 1) {
                        Text(
                            "Only one warehouse is available for this factory. Post the entry here; " +
                                "ask the owner to add another warehouse for transfers.",
                            style = MaterialTheme.typography.bodySmall,
                            color = DesktopMuted,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)) {
                        Column(modifier = Modifier.weight(1f)) {
                            DesktopPickerMenu(
                                "Warehouse",
                                visibleWarehouses.map { it.id to "${it.code} (${it.name})" },
                                warehouseId,
                            ) { warehouseId = it }
                            Spacer(Modifier.height(8.dp))
                            DesktopPickerMenu(
                                "Item",
                                visibleItems.map { it.id to "${it.code} - ${it.name} (${it.unit})" },
                                itemId,
                            ) { itemId = it }
                            Spacer(Modifier.height(8.dp))
                            DesktopPickerMenu(
                                "Movement",
                                DESKTOP_STOCK_MOVEMENT_KINDS.mapIndexed { index, value ->
                                    index.toString() to value.label
                                },
                                kindIndex.toString(),
                            ) { kindIndex = it.toIntOrNull() ?: 0 }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            OutlinedTextField(
                                value = quantityText,
                                onValueChange = { quantityText = it },
                                label = { Text("Quantity") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = unitCostText,
                                onValueChange = { unitCostText = it },
                                label = { Text("Unit cost (optional)") },
                                singleLine = true,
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
                            DesktopErrorCard(formError, onDismiss = { formError = null })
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
    }
}
