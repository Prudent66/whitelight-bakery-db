package com.whitelight.bakery.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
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
import com.whitelight.bakery.shared.ReceiptLineInput
import com.whitelight.bakery.shared.formatWholeQuantity
import com.whitelight.bakery.shared.packagingBaseQuantity
import com.whitelight.bakery.shared.packagingDisplayUnitPrice
import com.whitelight.bakery.shared.packagingSpecFor
import com.whitelight.bakery.shared.stockBalanceText
import com.whitelight.bakery.state.BakeryAppState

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
        "No approved purchase orders are awaiting receipt. Approve a purchase order first."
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
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp).imePadding(),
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
        Text("Goods receipts (${state.goodsReceipts.size})", style = MaterialTheme.typography.titleMedium)
            }
        }
        if (state.goodsReceipts.isEmpty()) {
            item { EmptyState("No goods receipts posted yet.") }
        } else {
            items(state.goodsReceipts, key = { it.id }) { receipt ->
                    val line = state.purchaseOrderItems.firstOrNull { it.id == receipt.purchaseOrderItemId }
                    SurfaceCard(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    ) {
                        Row(modifier = Modifier.padding(16.dp)) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${receipt.receiptNumber}  |  ${receipt.receiptDate}", style = MaterialTheme.typography.titleMedium)
                                Text("${orderLabel(receipt.purchaseOrderId)}  |  ${supplierLabel(receipt.supplierId)}", style = MaterialTheme.typography.bodyMedium)
                                Text(itemLabel(line?.itemId ?: ""), style = MaterialTheme.typography.bodySmall)
                                Text("Warehouse ${warehouseLabel(receipt.warehouseId)}", style = MaterialTheme.typography.bodySmall)
                            }
                            Column {
                                val receiptItem = state.items.firstOrNull { it.id == line?.itemId }
                                val physicalUnitPrice = receiptItem
                                    ?.let { packagingDisplayUnitPrice(it, receipt.unitCost) }
                                    ?: receipt.unitCost
                                val lineTotal = receipt.quantity * receipt.unitCost
                                val quantityText = receiptItem
                                    ?.let { stockBalanceText(it, receipt.quantity) }
                                    ?: "${receipt.quantity}"
                                Text(
                                    text = "$quantityText × ${formatWholeQuantity(physicalUnitPrice)} = ${money(lineTotal)}",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                            }
                        }
                    }
                }
        }
    }
}
