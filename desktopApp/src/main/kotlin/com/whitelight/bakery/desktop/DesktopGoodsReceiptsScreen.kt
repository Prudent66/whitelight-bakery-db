package com.whitelight.bakery.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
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

    fun itemLabel(id: String): String =
        state.items.firstOrNull { it.id == id }?.name ?: id.take(8)

    fun warehouseLabel(id: String): String =
        state.warehouses.firstOrNull { it.id == id }?.code ?: id.take(8)

    fun orderLabel(id: String): String =
        state.purchaseOrders.firstOrNull { it.id == id }?.poNumber ?: id.take(8)

    val receivableOrders = state.purchaseOrders.filter {
        it.status == "approved" || it.status == "partially_received"
    }
    val openLines = state.purchaseOrderItems.filter {
        it.purchaseOrderId == orderId && it.quantityReceived < it.quantityOrdered
    }

    Column(modifier = Modifier.fillMaxSize().padding(32.dp)) {
        Text("Goods receipts (${state.goodsReceipts.size})", style = MaterialTheme.typography.titleLarge, color = DesktopPrimary)
        Spacer(Modifier.height(8.dp))
        DesktopSurfaceCard(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = DesktopWhite),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        ) {
            Row(modifier = Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    DesktopPickerMenu("Purchase order", receivableOrders.map { it.id to it.poNumber }, orderId) {
                        orderId = it; lineId = null
                    }
                    Spacer(Modifier.height(8.dp))
                    DesktopPickerMenu("Warehouse", state.warehouses.map { it.id to "${it.code} (${it.name})" }, warehouseId) { warehouseId = it }
                }
                Column(modifier = Modifier.weight(1f)) {
                    DesktopPickerMenu(
                        "Order line",
                        openLines.map { line -> line.id to "${itemLabel(line.itemId)} (${line.quantityOrdered - line.quantityReceived} left)" },
                        lineId,
                    ) { lineId = it }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = quantityText, onValueChange = { quantityText = it }, label = { Text("Quantity received") }, singleLine = true, modifier = Modifier.fillMaxWidth())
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
                            state.receiveGoods(
                                orderId!!,
                                warehouseId!!,
                                receiptDate,
                                listOf(ReceiptLineInput(lineId!!, quantity)),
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
            if (formError != null) {
                Text(formError ?: "", color = DesktopDanger, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 16.dp))
            }
        }

        Spacer(Modifier.height(12.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(state.goodsReceipts, key = { it.id }) { receipt ->
                val line = state.purchaseOrderItems.firstOrNull { it.id == receipt.purchaseOrderItemId }
                DesktopSurfaceCard(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = DesktopWhite),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                ) {
                    Row(modifier = Modifier.padding(16.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${receipt.receiptNumber}  |  ${receipt.receiptDate}", style = MaterialTheme.typography.titleMedium, color = DesktopPrimary)
                            Text("${orderLabel(receipt.purchaseOrderId)}  |  ${itemLabel(line?.itemId ?: "")}", style = MaterialTheme.typography.bodySmall, color = DesktopPrimary)
                            Text("Warehouse ${warehouseLabel(receipt.warehouseId)}", style = MaterialTheme.typography.bodySmall, color = DesktopPrimary)
                        }
                        Text("${receipt.quantity} @ ${money(receipt.unitCost)}", style = MaterialTheme.typography.titleMedium, color = DesktopPrimary)
                    }
                }
            }
        }
    }
}
