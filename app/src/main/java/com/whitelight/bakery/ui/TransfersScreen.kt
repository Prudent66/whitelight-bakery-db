package com.whitelight.bakery.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.window.PopupProperties
import com.whitelight.bakery.shared.AppModules
import com.whitelight.bakery.shared.isTransferableRawMaterial
import com.whitelight.bakery.shared.itemPickerLabel
import com.whitelight.bakery.shared.packagingBaseQuantity
import com.whitelight.bakery.shared.packagingSpecFor
import com.whitelight.bakery.shared.stockBalanceText
import com.whitelight.bakery.shared.stockItemLabel
import com.whitelight.bakery.state.BakeryAppState
import com.whitelight.bakery.theme.BrandPrimary
import com.whitelight.bakery.theme.White

/** Owner/store keeper transfer requests; only the owner can approve, dispatch and receive. */
@Composable
fun TransfersScreen(
    state: BakeryAppState,
    onNavigate: ((String, String?) -> Unit)? = null,
) {
    if (!state.canAccessModule(AppModules.STOCK, state.canUseTransfers)) {
        Box(modifier = Modifier.fillMaxSize().padding(16.dp)) {
            EmptyState("Transfers are available to the owner and store keeper.")
        }
        return
    }
    var showForm by remember { mutableStateOf(false) }
    var itemId by remember { mutableStateOf<String?>(null) }
    var sourceWarehouseId by remember { mutableStateOf<String?>(null) }
    var destinationWarehouseId by remember { mutableStateOf<String?>(null) }
    var quantityText by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var requestDateFilter by remember { mutableStateOf("") }
    var formError by remember { mutableStateOf<String?>(null) }
    var actionError by remember { mutableStateOf<String?>(null) }
    var actionSuccess by remember { mutableStateOf<String?>(null) }
    val visibleTransfers = state.transfers.filter { transfer ->
        requestDateFilter.isBlank() || transfer.createdAt?.take(10) == requestDateFilter
    }
    val transferableItems = state.items.filter { it.isActive && it.isTransferableRawMaterial() }
    val sourceOptions = state.warehouses.filter { warehouse ->
        state.isOwner && state.selectedFactoryId == null ||
            warehouse.factoryId == state.selectedFactoryId
    }
    val sourceWarehouse = state.warehouses.firstOrNull { it.id == sourceWarehouseId }
    val destinationOptions = state.warehouses.filter { warehouse ->
        sourceWarehouse == null || warehouse.factoryId != sourceWarehouse.factoryId
    }

    fun itemLabel(id: String?): String =
        state.items.firstOrNull { it.id == id }?.let { stockItemLabel(it) } ?: "Select item"

    val selectedTransferItem = state.items.firstOrNull { it.id == itemId }
    val transferSpec = selectedTransferItem?.takeIf { it.isTransferableRawMaterial() }
        ?.let { packagingSpecFor(it) }

    fun warehouseLabel(id: String?): String =
        state.warehouses.firstOrNull { it.id == id }?.let { "${it.code} (${it.name})" } ?: "Select warehouse"

    fun factoryLabel(id: String): String =
        state.factories.firstOrNull { it.id == id }?.code ?: id.take(8)

    BakeryLazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Button(onClick = { showForm = !showForm }) {
                Text(if (showForm) "Hide request form" else "New transfer request")
            }
        }

        if (showForm) {
            item {
                SurfaceCard(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        SelectionMenu(
                            label = "Item",
                            options = transferableItems.map { item ->
                                item.id to itemPickerLabel(
                                    item,
                                    state.availableStock(item.id, sourceWarehouse?.factoryId ?: state.selectedFactoryId),
                                )
                            },
                            selectedId = itemId,
                            onSelect = { itemId = it },
                        )
                        Text(
                            text = "Only raw materials can be transferred between factory warehouses.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        itemId?.let { selected ->
                            state.items.firstOrNull { it.id == selected }?.let { item ->
                                Text(
                                    text = "Available at source: " +
                                        stockBalanceText(
                                            item,
                                            state.availableStock(
                                                item.id,
                                                sourceWarehouse?.factoryId ?: state.selectedFactoryId,
                                            ),
                                        ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        SelectionMenu(
                            label = "Source warehouse",
                            options = sourceOptions.map { it.id to "${it.code} (${it.name})" },
                            selectedId = sourceWarehouseId,
                            onSelect = {
                                sourceWarehouseId = it
                                val destination = state.warehouses.firstOrNull { candidate -> candidate.id == destinationWarehouseId }
                                if (destination != null && destination.factoryId == state.warehouses.firstOrNull { w -> w.id == it }?.factoryId) {
                                    destinationWarehouseId = null
                                }
                            },
                        )
                        Spacer(Modifier.height(8.dp))
                        SelectionMenu(
                            label = "Destination warehouse",
                            options = destinationOptions.map { it.id to "${it.code} (${it.name})" },
                            selectedId = destinationWarehouseId,
                            onSelect = { destinationWarehouseId = it },
                        )
                        if (state.warehouses.size < 2) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "Only one warehouse is available in your scope. A transfer needs a " +
                                    "source and a different destination factory warehouse; ask the owner " +
                                    "to add one or check your warehouse access.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else if (sourceWarehouse != null && destinationOptions.isEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "No other factory warehouse is available as a destination. " +
                                    "Choose a different source factory or ask the owner to add a warehouse.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (onNavigate != null) {
                            TextButton(onClick = { onNavigate("Stock", null) }) {
                                Text("Open Stock Entry")
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        DecimalTextField(
                            value = quantityText,
                            onValueChange = { quantityText = it },
                            label = transferSpec?.quantityHeader ?: "Quantity",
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
                                val sourceFactory = state.warehouses.firstOrNull { it.id == sourceWarehouseId }?.factoryId
                                val destinationFactory = state.warehouses.firstOrNull { it.id == destinationWarehouseId }?.factoryId
                                if (itemId == null || sourceWarehouseId == null || destinationWarehouseId == null ||
                                    quantity == null || quantity <= 0
                                ) {
                                    formError = "Choose an item, both warehouses and a positive quantity."
                                } else if (sourceFactory == destinationFactory) {
                                    formError = "Choose a destination warehouse in a different factory."
                                } else {
                                    val baseQuantity = transferSpec
                                        ?.let { packagingBaseQuantity(it, quantity) }
                                        ?: quantity
                                    state.createTransfer(
                                        itemId = itemId!!,
                                        quantity = baseQuantity,
                                        sourceWarehouseId = sourceWarehouseId!!,
                                        destinationWarehouseId = destinationWarehouseId!!,
                                        notes = notes.takeIf { it.isNotBlank() },
                                    ) { error ->
                                        formError = error
                                        if (error == null) {
                                            showForm = false
                                            quantityText = ""
                                            notes = ""
                                            actionSuccess = "Transfer request created successfully."
                                        }
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth().height(52.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                            shape = RoundedCornerShape(12.dp),
                            enabled = !state.isSaving,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = BrandPrimary,
                                contentColor = White,
                            ),
                        ) {
                            Text(if (state.isSaving) "Saving..." else "Create request", maxLines = 1, softWrap = false)
                        }
                        Spacer(Modifier.height(16.dp))
                    }
                }
            }
        }

        item {
            BakeryDatePickerField(
                value = requestDateFilter,
                onValueChange = { requestDateFilter = it },
                label = "Request date filter",
                modifier = Modifier.fillMaxWidth(),
                allowClear = true,
            )
        }
        item {
            SuccessBanner(actionSuccess, onDismiss = { actionSuccess = null })
        }
        item {
            ErrorBanner(actionError, onDismiss = { actionError = null })
        }
        item {
            Text(
                text = "Transfers (${visibleTransfers.size})",
                style = MaterialTheme.typography.titleMedium,
            )
        }
        if (visibleTransfers.isEmpty()) {
            item { EmptyState("No inter-factory transfers match this request date.") }
        } else {
            items(visibleTransfers, key = { it.id }) { transfer ->
                val item = state.items.firstOrNull { it.id == transfer.itemId }
                SurfaceCard(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "${transfer.referenceCode}  |  ${transfer.status}",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = "${itemLabel(transfer.itemId)}  -  " +
                                (item?.let { stockBalanceText(it, transfer.quantity) } ?: "${transfer.quantity}"),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            text = "${factoryLabel(transfer.sourceFactoryId)}/${warehouseLabel(transfer.sourceWarehouseId)}" +
                                " -> ${factoryLabel(transfer.destinationFactoryId)}/${warehouseLabel(transfer.destinationWarehouseId)}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        transfer.createdAt?.let { createdAt ->
                            Text(
                                text = "Requested $createdAt",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Row {
                            if (state.canApproveTransfers && transfer.status == "pending") {
                                Button(
                                    onClick = {
                                        state.approveTransfer(transfer.id) { error ->
                                            actionError = error
                                            if (error == null) actionSuccess = "Transfer ${transfer.referenceCode} approved."
                                        }
                                    },
                                    enabled = !state.isSaving,
                                ) {
                                    Text("Approve")
                                }
                            }
                            if (state.canApproveTransfers && transfer.status == "approved") {
                                Button(
                                    onClick = {
                                        state.dispatchTransfer(transfer.id) { error ->
                                            actionError = error
                                            if (error == null) actionSuccess = "Transfer ${transfer.referenceCode} dispatched."
                                        }
                                    },
                                    enabled = !state.isSaving,
                                ) {
                                    Text("Dispatch")
                                }
                            }
                            if (state.canApproveTransfers && transfer.status == "dispatched") {
                                Button(
                                    onClick = {
                                        state.receiveTransfer(transfer.id) { error ->
                                            actionError = error
                                            if (error == null) actionSuccess = "Transfer ${transfer.referenceCode} received."
                                        }
                                    },
                                    enabled = !state.isSaving,
                                ) {
                                    Text("Receive")
                                }
                            }
                            if (transfer.status in setOf("pending", "approved")) {
                                TextButton(
                                    onClick = {
                                        state.cancelTransfer(transfer.id) { error ->
                                            actionError = error
                                            if (error == null) actionSuccess = "Transfer ${transfer.referenceCode} cancelled."
                                        }
                                    },
                                    enabled = !state.isSaving,
                                ) {
                                    Text("Cancel")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectionMenu(
    label: String,
    options: List<Pair<String, String>>,
    selectedId: String?,
    onSelect: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val labelText = options.firstOrNull { it.first == selectedId }?.second ?: "Select $label"
    Box(modifier = Modifier.fillMaxWidth()) {
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
            Text(labelText)
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.fillMaxWidth(),
            properties = PopupProperties(focusable = false),
        ) {
            if (options.isEmpty()) {
                DropdownMenuItem(
                    text = { Text(pickerEmptyMessage(label)) },
                    enabled = false,
                    onClick = {},
                )
            } else {
                options.forEach { (id, text) ->
                    DropdownMenuItem(
                        text = { Text(text) },
                        onClick = {
                            onSelect(id)
                            expanded = false
                        },
                    )
                }
            }
        }
    }
}
