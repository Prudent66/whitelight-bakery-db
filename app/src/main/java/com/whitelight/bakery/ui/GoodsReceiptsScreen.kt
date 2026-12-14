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
import com.whitelight.bakery.shared.ReceiptLineInput
import com.whitelight.bakery.shared.formatWholeQuantity
import com.whitelight.bakery.shared.packagingBaseQuantity
import com.whitelight.bakery.shared.packagingBaseUnitCost
import com.whitelight.bakery.shared.packagingDisplayUnitPrice
import com.whitelight.bakery.shared.packagingSpecFor
import com.whitelight.bakery.shared.stockBalanceText
import com.whitelight.bakery.state.BakeryAppState
import kotlin.math.floor

/** Partial deliveries post stock via the Phase 3 ledger; over-receiving is rejected by SQL. */
@Composable
fun GoodsReceiptsScreen(state: BakeryAppState) {
    var showForm by remember { mutableStateOf(false) }
    var orderId by remember { mutableStateOf<String?>(null) }
    var warehouseId by remember { mutableStateOf<String?>(null) }
    var lineId by remember { mutableStateOf<String?>(null) }
    var quantityText by remember { mutableStateOf("") }
    var receiptDate by remember { mutableStateOf(todayIsoDate()) }
    var notes by remember { mutableStateOf("") }
    var formError by remember { mutableStateOf<String?>(null) }
    var actionError by remember { mutableStateOf<String?>(null) }
    var actionSuccess by remember { mutableStateOf<String?>(null) }
    var editingReceiptId by remember { mutableStateOf<String?>(null) }

    fun supplierLabel(id: String): String =
        state.suppliers.firstOrNull { it.id == id }?.code ?: id.take(8)

    fun itemLabel(id: String): String =
        state.items.firstOrNull { it.id == id }?.name ?: id.take(8)

    fun warehouseLabel(id: String): String =
        state.warehouses.firstOrNull { it.id == id }?.code ?: id.take(8)

    fun orderLabel(id: String): String =
        state.purchaseOrders.firstOrNull { it.id == id }?.poNumber ?: id.take(8)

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
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Column {
        if (state.canCreatePurchaseOrders) {
            Button(onClick = { showForm = !showForm }) {
                Text(if (showForm) "Hide receipt form" else "Post goods receipt")
            }
        }
        if (showForm && state.canCreatePurchaseOrders) {
            Spacer(Modifier.height(8.dp))
            BakeryFormCard(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    PickerMenu(
                        label = "Purchase order",
                        options = receivableOrders.map { it.id to "${it.poNumber} (${supplierLabel(it.supplierId)})" },
                        selectedId = orderId,
                        onSelect = { orderId = it; lineId = null },
                    )
                    if (receivableOrders.isEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = receiptEmptyMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    PickerMenu(
                        label = "Warehouse",
                        options = state.warehouses.map { it.id to "${it.code} (${it.name})" },
                        selectedId = warehouseId,
                        onSelect = { warehouseId = it },
                    )
                    Spacer(Modifier.height(8.dp))
                    PickerMenu(
                        label = "Order line",
                        options = openLines.map { line ->
                            val lineItem = state.items.firstOrNull { it.id == line.itemId }
                            line.id to "${itemLabel(line.itemId)} - " +
                                (lineItem?.let {
                                    stockBalanceText(it, line.quantityOrdered - line.quantityReceived)
                                } ?: "${line.quantityOrdered - line.quantityReceived}") +
                                " left"
                        },
                        selectedId = lineId,
                        onSelect = { lineId = it },
                    )
                    Spacer(Modifier.height(8.dp))
                    DecimalTextField(
                        value = quantityText,
                        onValueChange = { quantityText = it },
                        label = selectedLineSpec?.quantityHeader ?: "Quantity received",
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    BakeryDatePickerField(
                        value = receiptDate,
                        onValueChange = { receiptDate = it },
                        label = "Receipt date",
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
                            if (orderId == null || warehouseId == null || lineId == null ||
                                quantity == null || quantity <= 0
                            ) {
                                formError = "Choose an order, warehouse and line, then enter a positive quantity."
                            } else {
                                val baseQuantity = selectedLineSpec
                                    ?.let { packagingBaseQuantity(it, quantity) }
                                    ?: quantity
                                state.receiveGoods(
                                    purchaseOrderId = orderId!!,
                                    warehouseId = warehouseId!!,
                                    receiptDate = receiptDate,
                                    lines = listOf(ReceiptLineInput(lineId!!, baseQuantity)),
                                    notes = notes.takeIf { it.isNotBlank() },
                                ) { error ->
                                    formError = error
                                    if (error == null) {
                                        quantityText = ""
                                        receiptDate = todayIsoDate()
                                        notes = ""
                                    }
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Post receipt") }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        SuccessBanner(actionSuccess, onDismiss = { actionSuccess = null })
        ErrorBanner(actionError, onDismiss = { actionError = null })
        Text("Goods receipts (${state.goodsReceipts.size})", style = MaterialTheme.typography.titleMedium)
            }
        }
        if (state.goodsReceipts.isEmpty()) {
            item { EmptyState("No goods receipts posted yet.") }
        } else {
            items(state.goodsReceipts, key = { it.id }) { receipt ->
                    val line = state.purchaseOrderItems.firstOrNull { it.id == receipt.purchaseOrderItemId }
                    val editing = editingReceiptId == receipt.id
                    SurfaceCard(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = receipt.receiptNumber,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                    Text(
                                        text = "Received ${receipt.receiptDate}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        text = "PO ${orderLabel(receipt.purchaseOrderId)}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                    Text(
                                        text = "Supplier ${supplierLabel(receipt.supplierId)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                    Text(
                                        text = itemLabel(line?.itemId ?: ""),
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                    Text(
                                        text = "Warehouse ${warehouseLabel(receipt.warehouseId)}",
                                        style = MaterialTheme.typography.bodySmall,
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
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                    Text(
                                        text = "× ${formatWholeQuantity(physicalUnitPrice)}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                    Text(
                                        text = "= ${money(lineTotal)}",
                                        style = MaterialTheme.typography.titleMedium,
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
                                        text = receiptNotes,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            if (state.canEditRecord("purchasing")) {
                                TextButton(
                                    onClick = {
                                        editingReceiptId = if (editing) null else receipt.id
                                    },
                                ) {
                                    Text(if (editing) "Close edit" else "Edit receipt")
                                }
                            }
                            if (editing) {
                                Spacer(Modifier.height(8.dp))
                                GoodsReceiptEditForm(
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
}

/**
 * Correct a receipt's date, whole physical quantity, unit price and notes.
 * Quantity and price are converted back to base stock units before saving; the
 * SQL RPC reconciles stock movements, supplier balances and the ledger.
 */
@Composable
private fun GoodsReceiptEditForm(
    state: BakeryAppState,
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
            text = "Edit ${receipt.receiptNumber}",
            style = MaterialTheme.typography.titleSmall,
        )
        Spacer(Modifier.height(8.dp))
        BakeryDatePickerField(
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
        ErrorBanner(editError, onDismiss = { editError = null })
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
                            if (error == null) {
                                onSaved()
                            }
                        }
                    }
                }
            },
            enabled = !state.isSaving,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (state.isSaving) "Saving..." else "Update receipt") }
        TextButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) {
            Text("Cancel")
        }
    }
}
