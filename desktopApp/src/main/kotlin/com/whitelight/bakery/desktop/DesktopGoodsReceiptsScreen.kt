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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.whitelight.bakery.shared.ReceiptLineInput
import com.whitelight.bakery.shared.formatWholeQuantity
import com.whitelight.bakery.shared.packagingBaseQuantity
import com.whitelight.bakery.shared.packagingBaseUnitCost
import com.whitelight.bakery.shared.packagingDisplayUnitPrice
import com.whitelight.bakery.shared.packagingSpecFor
import com.whitelight.bakery.shared.stockBalanceText
import kotlin.math.floor

/** Partial receipts post stock via Phase 3; SQL rejects over-receiving and duplicates. */
@Composable
fun DesktopGoodsReceiptsScreen(state: DesktopAppState) {
    var orderId by remember { mutableStateOf<String?>(null) }
    var warehouseId by remember { mutableStateOf<String?>(null) }
    var lineId by remember { mutableStateOf<String?>(null) }
    var quantityText by remember { mutableStateOf("") }
    var receiptDate by remember { mutableStateOf(desktopTodayIsoDate()) }
    var notes by remember { mutableStateOf("") }
    var formError by remember { mutableStateOf<String?>(null) }
    var actionError by remember { mutableStateOf<String?>(null) }
    var actionSuccess by remember { mutableStateOf<String?>(null) }
    var editingReceiptId by remember { mutableStateOf<String?>(null) }

    fun itemLabel(id: String): String =
        state.items.firstOrNull { it.id == id }?.name ?: id.take(8)

    fun warehouseLabel(id: String): String =
        state.warehouses.firstOrNull { it.id == id }?.code ?: id.take(8)

    fun orderLabel(id: String): String =
        state.purchaseOrders.firstOrNull { it.id == id }?.poNumber ?: id.take(8)

    fun supplierLabel(id: String): String =
        state.suppliers.firstOrNull { it.id == id }?.code ?: id.take(8)

    val approvedReceivableOrders = state.purchaseOrders.filter {
        it.status == "approved" || it.status == "partially_received"
    }
    val receivableOrders = approvedReceivableOrders.filter { order ->
        state.purchaseOrderItems.any { line ->
            line.purchaseOrderId == order.id && line.quantityReceived < line.quantityOrdered
        }
    }
    val receiptEmptyMessage = if (approvedReceivableOrders.isEmpty()) {
        "No approved purchase orders awaiting receipt."
    } else {
        "All approved purchase orders have already been fully received."
    }
    val openLines = state.purchaseOrderItems.filter {
        it.purchaseOrderId == orderId && it.quantityReceived < it.quantityOrdered
    }
    val selectedLine = openLines.firstOrNull { it.id == lineId }
    val selectedLineItem = selectedLine?.let { line -> state.items.firstOrNull { it.id == line.itemId } }
    val selectedLineSpec = selectedLineItem?.let { packagingSpecFor(it) }

    BakeryLazyColumn(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Column {
        Text("Goods receipts (${state.goodsReceipts.size})", style = MaterialTheme.typography.titleLarge, color = DesktopPrimary)
        Spacer(Modifier.height(8.dp))
        DesktopFormCard(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = DesktopWhite),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        ) {
            Row(modifier = Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    DesktopPickerMenu("Purchase order", receivableOrders.map { it.id to it.poNumber }, orderId) {
                        orderId = it; lineId = null
                    }
                    if (receivableOrders.isEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            receiptEmptyMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = DesktopMuted,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    DesktopPickerMenu("Warehouse", state.warehouses.map { it.id to "${it.code} (${it.name})" }, warehouseId) { warehouseId = it }
                }
                Column(modifier = Modifier.weight(1f)) {
                    DesktopPickerMenu(
                        "Order line",
                        openLines.map { line ->
                            val lineItem = state.items.firstOrNull { it.id == line.itemId }
                            line.id to "${itemLabel(line.itemId)} - " +
                                (lineItem?.let {
                                    stockBalanceText(it, line.quantityOrdered - line.quantityReceived)
                                } ?: "${line.quantityOrdered - line.quantityReceived}") +
                                " left"
                        },
                        lineId,
                    ) { lineId = it }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = quantityText,
                        onValueChange = { quantityText = it },
                        label = { Text(selectedLineSpec?.quantityHeader ?: "Quantity received") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    DesktopDatePickerField(
                        value = receiptDate,
                        onValueChange = { receiptDate = it },
                        label = "Receipt date",
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes (optional)") }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = {
                        val quantity = quantityText.toDoubleOrNull()
                        if (orderId == null || warehouseId == null || lineId == null || quantity == null || quantity <= 0) {
                            formError = "Choose an order, warehouse and line, then enter a positive quantity."
                        } else {
                            val baseQuantity = selectedLineSpec
                                ?.let { packagingBaseQuantity(it, quantity) }
                                ?: quantity
                            state.receiveGoods(
                                orderId!!,
                                warehouseId!!,
                                receiptDate,
                                listOf(ReceiptLineInput(lineId!!, baseQuantity)),
                                notes.takeIf { it.isNotBlank() },
                            ) { error ->
                                formError = error
                                if (error == null) {
                                    quantityText = ""
                                    receiptDate = desktopTodayIsoDate()
                                    notes = ""
                                }
                            }
                        }
                    }) { Text("Post receipt") }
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
            }
        }
        items(state.goodsReceipts, key = { it.id }) { receipt ->
                val line = state.purchaseOrderItems.firstOrNull { it.id == receipt.purchaseOrderItemId }
                val editing = editingReceiptId == receipt.id
                DesktopSurfaceCard(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = DesktopWhite),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.Top) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    receipt.receiptNumber,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = DesktopPrimary,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                                Text(
                                    "Received ${receipt.receiptDate}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = DesktopPrimary,
                                )
                                Text(
                                    "PO ${orderLabel(receipt.purchaseOrderId)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = DesktopPrimary,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                                Text(
                                    "Supplier ${supplierLabel(receipt.supplierId)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = DesktopPrimary,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                                Text(
                                    itemLabel(line?.itemId ?: ""),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = DesktopPrimary,
                                )
                                Text(
                                    "Warehouse ${warehouseLabel(receipt.warehouseId)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = DesktopPrimary,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                            Column {
                                val receiptItem = state.items.firstOrNull { it.id == line?.itemId }
                                val physicalUnitPrice = receiptItem
                                    ?.let { packagingDisplayUnitPrice(it, receipt.unitCost) }
                                    ?: receipt.unitCost
                                val lineTotal = receipt.quantity * receipt.unitCost
                                val quantityLabel = receiptItem
                                    ?.let { stockBalanceText(it, receipt.quantity) }
                                    ?: "${receipt.quantity}"
                                Text(
                                    text = quantityLabel,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = DesktopPrimary,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                                Text(
                                    text = "× ${formatWholeQuantity(physicalUnitPrice)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = DesktopPrimary,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                                Text(
                                    text = "= ${money(lineTotal)}",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = DesktopPrimary,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                        receipt.notes
                            ?.takeIf { it.isNotBlank() }
                            ?.let { receiptNotes ->
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    receiptNotes,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = DesktopMuted,
                                )
                            }
                        if (state.canEditRecord("purchasing")) {
                            TextButton(
                                onClick = { editingReceiptId = if (editing) null else receipt.id },
                            ) {
                                Text(if (editing) "Close edit" else "Edit receipt")
                            }
                        }
                        if (editing) {
                            Spacer(Modifier.height(8.dp))
                            DesktopGoodsReceiptEditForm(
                                state = state,
                                receipt = receipt,
                                item = state.items.firstOrNull { it.id == line?.itemId },
                                onSaved = {
                                    editingReceiptId = null
                                    actionSuccess = "Receipt ${receipt.receiptNumber} updated; " +
                                        "records were refreshed."
                                },
                                onCancel = { editingReceiptId = null },
                            )
                        }
                    }
                }
            }
        }
}

/**
 * Correct a receipt's date, whole physical quantity, unit price and notes.
 * Quantity and price are converted back to base stock units before saving; the
 * SQL RPC reconciles stock movements, supplier balances and the ledger.
 */
@Composable
private fun DesktopGoodsReceiptEditForm(
    state: DesktopAppState,
    receipt: com.whitelight.bakery.shared.GoodsReceipt,
    item: com.whitelight.bakery.shared.Item?,
    onSaved: () -> Unit,
    onCancel: () -> Unit,
) {
    val spec = item?.let { packagingSpecFor(it) }
    val initialPhysicalQty = if (spec != null && spec.unitsPerPack > 0.0) {
        receipt.quantity / spec.unitsPerPack
    } else {
        receipt.quantity
    }
    val initialPhysicalPrice = if (spec != null) {
        spec.unitsPerPack * receipt.unitCost
    } else {
        receipt.unitCost
    }
    var editReceiptDate by remember(receipt.id) { mutableStateOf(receipt.receiptDate) }
    var editQuantity by remember(receipt.id) { mutableStateOf(formatWholeQuantity(initialPhysicalQty)) }
    var editPrice by remember(receipt.id) { mutableStateOf(formatWholeQuantity(initialPhysicalPrice)) }
    var editNotes by remember(receipt.id) { mutableStateOf(receipt.notes ?: "") }
    var editError by remember(receipt.id) { mutableStateOf<String?>(null) }

    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            "Edit ${receipt.receiptNumber}",
            style = MaterialTheme.typography.titleSmall,
            color = DesktopPrimary,
        )
        Spacer(Modifier.height(8.dp))
        DesktopDatePickerField(
            value = editReceiptDate,
            onValueChange = { editReceiptDate = it },
            label = "Receipt date",
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = editQuantity,
            onValueChange = { input ->
                // Whole physical units only: digits, no decimal point.
                if (input.all { it.isDigit() }) editQuantity = input
            },
            label = { Text("Quantity (whole ${spec?.packSizeLabel ?: "units"})") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = editPrice,
            onValueChange = { editPrice = it },
            label = { Text(spec?.unitPriceLabel ?: "Unit price") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = editNotes,
            onValueChange = { editNotes = it },
            label = { Text("Notes (optional)") },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        DesktopErrorCard(editError, onDismiss = { editError = null })
        Button(
            onClick = {
                val physicalCount = editQuantity.toDoubleOrNull()
                val physicalPrice = editPrice.toDoubleOrNull()
                when {
                    editReceiptDate.length != 10 ->
                        editError = "Choose a valid receipt date."
                    physicalCount == null || physicalCount <= 0.0 ||
                        physicalCount != floor(physicalCount) ->
                        editError = "Enter a whole positive number of physical units."
                    physicalPrice == null || physicalPrice <= 0.0 ->
                        editError = "Enter a positive unit price."
                    else -> {
                        val baseQty = spec?.let { packagingBaseQuantity(it, physicalCount) } ?: physicalCount
                        val baseCost = spec?.let { packagingBaseUnitCost(it, physicalPrice) } ?: physicalPrice
                        state.updateGoodsReceiptDetails(
                            goodsReceiptId = receipt.id,
                            receiptDate = editReceiptDate,
                            quantity = baseQty,
                            unitCost = baseCost,
                            notes = editNotes.takeIf { it.isNotBlank() },
                        ) { error ->
                            editError = error
                            if (error == null) onSaved()
                        }
                    }
                }
            },
            enabled = !state.isSaving,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (state.isSaving) "Saving..." else "Update receipt") }
        TextButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) { Text("Cancel") }
    }
}
