package com.whitelight.bakery.desktop

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.util.UUID
import com.whitelight.bakery.shared.PackagingSpec
import com.whitelight.bakery.shared.finishedGoodPickerLabel
import com.whitelight.bakery.shared.formatMoney
import com.whitelight.bakery.shared.availableStockText
import com.whitelight.bakery.shared.formatQuantity
import com.whitelight.bakery.shared.formatWholeQuantity
import com.whitelight.bakery.shared.stockUnitLabel
import com.whitelight.bakery.shared.isTransferableRawMaterial
import com.whitelight.bakery.shared.itemPickerLabel
import com.whitelight.bakery.shared.packagingBaseQuantity
import com.whitelight.bakery.shared.packagingBaseUnitCost
import com.whitelight.bakery.shared.packagingNote
import com.whitelight.bakery.shared.packagingSpecFor
import com.whitelight.bakery.shared.packagingTotal
import com.whitelight.bakery.shared.packagingUnitLabel
import com.whitelight.bakery.shared.withPackagingNote
import kotlin.math.floor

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

private val DESKTOP_BAG_SIZE_OPTIONS = listOf(50.0, 100.0)
private val DESKTOP_GALLON_SIZE_OPTIONS = listOf(20.0, 25.0)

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
    var bagSizeKg by remember { mutableStateOf(50.0) }
    var litresPerGallon by remember { mutableStateOf(20.0) }
    var customGallonText by remember { mutableStateOf("") }
    var formError by remember { mutableStateOf<String?>(null) }
    var formSuccess by remember { mutableStateOf<String?>(null) }
    // Idempotency key for post_stock_movement: kept across timeout retries so a
    // movement that already committed on Supabase is not posted twice. Cleared
    // on success or whenever the user edits the form fields.
    var pendingRequestId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(
        warehouseId, itemId, kindIndex, quantityText, unitCostText, notes,
        bagSizeKg, litresPerGallon, customGallonText,
    ) {
        pendingRequestId = null
    }

    val kind = DESKTOP_STOCK_MOVEMENT_KINDS[kindIndex]
    val visibleWarehouses = state.warehouses.filter { warehouse ->
        state.selectedFactoryId == null || warehouse.factoryId == state.selectedFactoryId
    }
    val visibleItems = state.items.filter { it.isActive }
    val selectedWarehouse = visibleWarehouses.firstOrNull { it.id == warehouseId }
    val selectedItem = state.items.firstOrNull { it.id == itemId }
    val stockFactoryId = selectedWarehouse?.factoryId ?: state.selectedFactoryId
    val isRawMaterial = selectedItem?.isTransferableRawMaterial() == true
    val isRawMaterialIssue = isRawMaterial && kind.type == "issue"
    val spec: PackagingSpec? = selectedItem
        ?.takeIf { isRawMaterial }
        ?.let { packagingSpecFor(it, bagSizeKg, litresPerGallon) }
    val count = quantityText.toDoubleOrNull()
    val unitPrice = unitCostText.toDoubleOrNull() ?: 0.0
    val total = if (count != null) packagingTotal(count, unitPrice) else null

    Column(modifier = Modifier.fillMaxWidth()) {
        DesktopBakeryButton(onClick = { expanded = !expanded }) {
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
                                visibleItems.map { item ->
                                    val available = state.availableStock(item.id, stockFactoryId)
                                    item.id to if (item.isTransferableRawMaterial()) {
                                        itemPickerLabel(item, available)
                                    } else {
                                        finishedGoodPickerLabel(item, available)
                                    }
                                },
                                itemId,
                            ) { itemId = it }
                            if (selectedItem != null) {
                                Text(
                                    text = availableStockText(
                                        selectedItem,
                                        state.availableStock(selectedItem.id, stockFactoryId),
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = DesktopMuted,
                                )
                            }
                            if (spec?.supportsBagSize == true) {
                                Spacer(Modifier.height(8.dp))
                                DesktopPickerMenu(
                                    "Bag size",
                                    DESKTOP_BAG_SIZE_OPTIONS.map { it.toString() to "${formatQuantity(it)}kg" },
                                    bagSizeKg.toString(),
                                ) { bagSizeKg = it.toDoubleOrNull() ?: 50.0 }
                            }
                            if (spec?.supportsGallonSize == true) {
                                Spacer(Modifier.height(8.dp))
                                DesktopPickerMenu(
                                    "Litres per gallon",
                                    DESKTOP_GALLON_SIZE_OPTIONS.map { it.toString() to "${formatQuantity(it)}L gallon" } +
                                        ("custom" to "Custom litres per gallon"),
                                    DESKTOP_GALLON_SIZE_OPTIONS.firstOrNull { it == litresPerGallon }?.toString() ?: "custom",
                                ) { value ->
                                    if (value == "custom") {
                                        customGallonText = litresPerGallon.toString()
                                    } else {
                                        litresPerGallon = value.toDoubleOrNull() ?: 20.0
                                    }
                                }
                                if (customGallonText.isNotBlank() ||
                                    DESKTOP_GALLON_SIZE_OPTIONS.none { it == litresPerGallon }
                                ) {
                                    OutlinedTextField(
                                        value = customGallonText,
                                        onValueChange = {
                                            customGallonText = it
                                            it.toDoubleOrNull()?.takeIf { value -> value > 0.0 }?.let { value ->
                                                litresPerGallon = value
                                            }
                                        },
                                        label = { Text("Custom litres per gallon") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            DesktopPickerMenu(
                                "Movement",
                                DESKTOP_STOCK_MOVEMENT_KINDS.mapIndexed { index, value ->
                                    index.toString() to value.label
                                },
                                kindIndex.toString(),
                            ) { kindIndex = it.toIntOrNull() ?: 0 }
                            if (isRawMaterialIssue) {
                                val roleAllowed = state.canIssueProductionMaterials
                                val factoryAllowed =
                                    roleAllowed && state.canIssueProductionMaterialsFor(selectedWarehouse?.factoryId)
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = when {
                                        factoryAllowed -> "Store stock is deducted now. A pending raw-material receipt is created for the " +
                                            "Production Supervisor to approve into production."
                                        roleAllowed -> "Store keepers and factory managers can only issue raw materials for their assigned factory."
                                        else -> "Only the owner, store keeper, or assigned factory manager can issue raw materials to production."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (factoryAllowed) DesktopMuted else MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            OutlinedTextField(
                                value = quantityText,
                                onValueChange = { quantityText = it },
                                label = { Text(spec?.quantityHeader ?: "Quantity") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = unitCostText,
                                onValueChange = { unitCostText = it },
                                label = { Text(spec?.unitPriceLabel ?: "Unit cost (optional)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            if (total != null && total > 0.0) {
                                val unitLabel = spec?.let { packagingUnitLabel(it) }
                                    ?: selectedItem?.let { stockUnitLabel(it) }
                                    ?: "units"
                                Text(
                                    text = "Total: ${formatQuantity(count ?: 0.0)} $unitLabel × " +
                                        "${formatMoney(unitPrice)} = ${formatMoney(total)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = DesktopPrimary,
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = notes,
                                onValueChange = { notes = it },
                                label = { Text("Notes (optional)") },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(8.dp))
                            DesktopSuccessCard(formSuccess, onDismiss = { formSuccess = null })
                            DesktopErrorCard(formError, onDismiss = { formError = null })
                            DesktopBakeryButton(
                                onClick = {
                                    val quantity = quantityText.toDoubleOrNull()
                                    val price = unitCostText.toDoubleOrNull() ?: 0.0
                                    if (selectedWarehouse == null || selectedItem == null ||
                                        quantity == null || quantity <= 0
                                    ) {
                                        formError = "Choose a warehouse and item, then enter a positive quantity."
                                    } else if (isRawMaterialIssue && !state.canIssueProductionMaterials) {
                                        formError = "Only the owner, store keeper, or assigned factory manager can issue raw materials to production."
                                    } else if (isRawMaterialIssue &&
                                        !state.canIssueProductionMaterialsFor(selectedWarehouse.factoryId)
                                    ) {
                                        formError = "Store keepers and factory managers can only issue raw materials for their assigned factory."
                                    } else if (isRawMaterialIssue && quantity != floor(quantity)) {
                                        formError = "Raw material issues must be a whole number of physical units."
                                    } else {
                                        val packaging = spec
                                        val baseQuantity = packaging
                                            ?.let { packagingBaseQuantity(it, quantity) }
                                            ?: quantity
                                        val baseUnitCost = packaging
                                            ?.let { packagingBaseUnitCost(it, price) }
                                            ?: price
                                        val finalNotes = packaging
                                            ?.let { withPackagingNote(notes, packagingNote(it, quantity, price)) }
                                            ?: notes.takeIf { it.isNotBlank() }
                                        val requestId = pendingRequestId
                                            ?: UUID.randomUUID().toString().also { pendingRequestId = it }
                                        state.postStockMovement(
                                            factoryId = selectedWarehouse.factoryId,
                                            warehouseId = selectedWarehouse.id,
                                            itemId = selectedItem.id,
                                            movementType = kind.type,
                                            quantityChange = baseQuantity * kind.sign,
                                            unitCost = baseUnitCost,
                                            notes = finalNotes,
                                            clientRequestId = requestId,
                                        ) { error: String? ->
                                            formError = error
                                            if (error == null) {
                                                pendingRequestId = null
                                                val posted = "${formatWholeQuantity(quantity)} " +
                                                    (packaging?.let { packagingUnitLabel(it) }
                                                        ?: stockUnitLabel(selectedItem))
                                                formSuccess = if (isRawMaterialIssue) {
                                                    "Raw material issue posted: $posted. Store stock was deducted and " +
                                                        "a pending receipt was sent to the Production Supervisor."
                                                } else {
                                                    "Stock movement posted: $posted."
                                                }
                                                quantityText = ""
                                                unitCostText = ""
                                                notes = ""
                                            }
                                        }
                                    }
                                },
                                enabled = !state.isSaving,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(if (state.isSaving) "Saving..." else "Post movement")
                            }
                        }
                    }
                }
            }
        }
    }
}
