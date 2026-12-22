package com.whitelight.bakery.desktop

import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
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
import com.whitelight.bakery.shared.isTransferableRawMaterial
import com.whitelight.bakery.shared.itemPickerLabel
import com.whitelight.bakery.shared.packagingBaseQuantity
import com.whitelight.bakery.shared.packagingSpecFor
import com.whitelight.bakery.shared.stockBalanceText
import com.whitelight.bakery.shared.stockItemLabel

/** Owner view of inter-factory transfers with the approve/dispatch/receive workflow. */
@Composable
fun DesktopTransferScreen(
    state: DesktopAppState,
    onNavigate: ((String, String?) -> Unit)? = null,
) {
    if (!state.canUseTransfersModule) {
        BakeryScrollableColumn(modifier = Modifier.fillMaxSize().padding(32.dp)) {
            DesktopEmptyState("Transfers are available to the owner and store keeper.")
        }
        return
    }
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
        state.selectedFactoryId == null || warehouse.factoryId == state.selectedFactoryId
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
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Column {
        Text("Inter-factory transfers (${visibleTransfers.size})", style = MaterialTheme.typography.titleLarge, color = DesktopPrimary)
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Owner-only approval: pending -> approved -> dispatched -> received. Cancellation is allowed while pending or approved.",
            style = MaterialTheme.typography.bodyMedium,
            color = DesktopPrimary,
        )
        Spacer(Modifier.height(12.dp))
        DesktopDatePickerField(
            value = requestDateFilter,
            onValueChange = { requestDateFilter = it },
            label = "Request date filter",
            modifier = Modifier.fillMaxWidth(),
            allowClear = true,
        )
        Spacer(Modifier.height(12.dp))

        DesktopFormCard(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = DesktopWhite),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        ) {
            Row(modifier = Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    SelectionMenu(
                        "Item",
                        transferableItems.map { item ->
                            item.id to itemPickerLabel(
                                item,
                                state.availableStock(item.id, sourceWarehouse?.factoryId ?: state.selectedFactoryId),
                            )
                        },
                        itemId,
                    ) { itemId = it }
                    Text(
                        "Only raw materials can be transferred between factory warehouses.",
                        style = MaterialTheme.typography.bodySmall,
                        color = DesktopMuted,
                    )
                    itemId?.let { selected ->
                        state.items.firstOrNull { it.id == selected }?.let { item ->
                            Text(
                                "Available at source: " +
                                    stockBalanceText(
                                        item,
                                        state.availableStock(
                                            item.id,
                                            sourceWarehouse?.factoryId ?: state.selectedFactoryId,
                                        ),
                                    ),
                                style = MaterialTheme.typography.bodySmall,
                                color = DesktopMuted,
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    SelectionMenu(
                        "Source warehouse",
                        sourceOptions.map { it.id to "${it.code} (${it.name})" },
                        sourceWarehouseId,
                    ) { selectedId ->
                        sourceWarehouseId = selectedId
                        val destination = state.warehouses.firstOrNull { it.id == destinationWarehouseId }
                        val selectedFactory = state.warehouses.firstOrNull { it.id == selectedId }?.factoryId
                        if (destination != null && destination.factoryId == selectedFactory) {
                            destinationWarehouseId = null
                        }
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    SelectionMenu(
                        "Destination warehouse",
                        destinationOptions.map { it.id to "${it.code} (${it.name})" },
                        destinationWarehouseId,
                    ) { destinationWarehouseId = it }
                    if (state.warehouses.size < 2) {
                        Text(
                            "Only one warehouse is available in your scope. A transfer needs a source " +
                                "and a different destination factory warehouse; ask the owner to add one " +
                                "or check your warehouse access.",
                            style = MaterialTheme.typography.bodySmall,
                            color = DesktopMuted,
                        )
                    } else if (sourceWarehouse != null && destinationOptions.isEmpty()) {
                        Text(
                            "No other factory warehouse is available as a destination. Choose a different " +
                                "source factory or add another warehouse.",
                            style = MaterialTheme.typography.bodySmall,
                            color = DesktopMuted,
                        )
                    }
                    if (onNavigate != null) {
                        TextButton(onClick = { onNavigate("Stock", null) }) { Text("Open Stock Entry") }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = quantityText,
                        onValueChange = { quantityText = it },
                        label = { Text(transferSpec?.quantityHeader ?: "Quantity") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text("Notes (optional)") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    DesktopBakeryButton(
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
                                    itemId!!, baseQuantity, sourceWarehouseId!!, destinationWarehouseId!!,
                                    notes.takeIf { it.isNotBlank() },
                                ) { error ->
                                    formError = error
                                    if (error == null) {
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
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            ) {
                Text(if (state.isSaving) "Saving..." else "Create request", maxLines = 1, softWrap = false)
            }
            Spacer(Modifier.height(12.dp))
                }
            }
            DesktopErrorCard(
                formError,
                onDismiss = { formError = null },
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }

        Spacer(Modifier.height(12.dp))
        DesktopSuccessCard(actionSuccess, onDismiss = { actionSuccess = null })
        DesktopErrorCard(actionError, onDismiss = { actionError = null })
        Spacer(Modifier.height(8.dp))
            }
        }

        if (visibleTransfers.isEmpty()) {
            item {
                DesktopEmptyState(
                    if (requestDateFilter.isBlank()) "No inter-factory transfers yet."
                    else "No inter-factory transfers match this request date.",
                )
            }
        }
        items(visibleTransfers, key = { it.id }) { transfer ->
                DesktopSurfaceCard(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = DesktopWhite),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                ) {
                    Row(modifier = Modifier.padding(16.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${transfer.referenceCode}  |  ${transfer.status}", style = MaterialTheme.typography.titleMedium, color = DesktopPrimary)
                            val transferItem = state.items.firstOrNull { it.id == transfer.itemId }
                            Text(itemLabel(transfer.itemId), style = MaterialTheme.typography.bodyMedium, color = DesktopPrimary)
                            Text(
                                text = (transferItem?.let { stockBalanceText(it, transfer.quantity) } ?: "${transfer.quantity}") +
                                    "  |  ${factoryLabel(transfer.sourceFactoryId)}/${warehouseLabel(transfer.sourceWarehouseId)}" +
                                    " -> ${factoryLabel(transfer.destinationFactoryId)}/${warehouseLabel(transfer.destinationWarehouseId)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = DesktopPrimary,
                            )
                            transfer.createdAt?.let {
                                Text("Requested $it", style = MaterialTheme.typography.bodySmall, color = DesktopMuted)
                            }
                        }
                        when (transfer.status) {
                            "pending" -> DesktopBakeryButton(
                                onClick = {
                                    state.approveTransfer(transfer.id) { error ->
                                        actionError = error
                                        if (error == null) actionSuccess = "Transfer ${transfer.referenceCode} approved."
                                    }
                                },
                                enabled = !state.isSaving,
                            ) { Text("Approve") }
                            "approved" -> DesktopBakeryButton(
                                onClick = {
                                    state.dispatchTransfer(transfer.id) { error ->
                                        actionError = error
                                        if (error == null) actionSuccess = "Transfer ${transfer.referenceCode} dispatched."
                                    }
                                },
                                enabled = !state.isSaving,
                            ) { Text("Dispatch") }
                            "dispatched" -> DesktopBakeryButton(
                                onClick = {
                                    state.receiveTransfer(transfer.id) { error ->
                                        actionError = error
                                        if (error == null) actionSuccess = "Transfer ${transfer.referenceCode} received."
                                    }
                                },
                                enabled = !state.isSaving,
                            ) { Text("Receive") }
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
                            ) { Text("Cancel") }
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
    Box {
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.width(240.dp)) { Text(labelText) }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            properties = PopupProperties(focusable = false),
        ) {
            if (options.isEmpty()) {
                DropdownMenuItem(
                    text = { Text(desktopPickerEmptyMessage(label)) },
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
