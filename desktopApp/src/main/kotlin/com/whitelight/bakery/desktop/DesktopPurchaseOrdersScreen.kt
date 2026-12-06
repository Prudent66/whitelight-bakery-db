package com.whitelight.bakery.desktop

import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.PaddingValues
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
import com.whitelight.bakery.shared.PoItemInput

/** Purchase orders: create, approve/cancel, then receive partially. */
@Composable
fun DesktopPurchaseOrdersScreen(state: DesktopAppState) {
    var supplierId by remember { mutableStateOf<String?>(null) }
    var showQuickSupplier by remember { mutableStateOf(false) }
    var itemId by remember { mutableStateOf<String?>(null) }
    var quantityText by remember { mutableStateOf("") }
    var costText by remember { mutableStateOf("") }
    var orderDate by remember { mutableStateOf(desktopTodayIsoDate()) }
    var expectedDate by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var formError by remember { mutableStateOf<String?>(null) }
    var actionError by remember { mutableStateOf<String?>(null) }
    var orderDateFilter by remember { mutableStateOf("") }
    val visibleOrders = state.purchaseOrders.filter { order ->
        orderDateFilter.isBlank() || order.orderDate == orderDateFilter
    }

    fun supplierLabel(id: String): String =
        state.suppliers.firstOrNull { it.id == id }?.code ?: id.take(8)

    fun itemLabel(id: String): String =
        state.items.firstOrNull { it.id == id }?.let { "${it.code} - ${it.name} (${it.unit})" } ?: id.take(8)

    Column(modifier = Modifier.fillMaxSize().padding(32.dp)) {
        Text("Purchase orders (${visibleOrders.size})", style = MaterialTheme.typography.titleLarge, color = DesktopPrimary)
        Spacer(Modifier.height(8.dp))
        DesktopFormCard(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = DesktopWhite),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        ) {
            Row(modifier = Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    DesktopPickerMenu("Supplier", state.suppliers.filter { it.isActive }.map { it.id to "${it.code} - ${it.name}" }, supplierId) { supplierId = it }
                    TextButton(onClick = { showQuickSupplier = !showQuickSupplier }) {
                        Text(if (showQuickSupplier) "Hide new supplier form" else "+ New supplier")
                    }
                    if (showQuickSupplier) {
                        DesktopSupplierEntryForm(
                            state = state,
                            onCreated = { createdId ->
                                supplierId = createdId
                                showQuickSupplier = false
                            },
                            onCancel = { showQuickSupplier = false },
                            embedded = true,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    DesktopPickerMenu("Item", state.items.filter { it.isActive }.map { it.id to "${it.code} - ${it.name} (${it.unit})" }, itemId) { itemId = it }
                }
                Column(modifier = Modifier.weight(1f)) {
                    OutlinedTextField(value = quantityText, onValueChange = { quantityText = it }, label = { Text("Quantity") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = costText, onValueChange = { costText = it }, label = { Text("Unit cost") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                Column(modifier = Modifier.weight(1f)) {
                    DesktopDatePickerField(
                        value = orderDate,
                        onValueChange = { orderDate = it },
                        label = "Order date",
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    DesktopDatePickerField(
                        value = expectedDate,
                        onValueChange = { expectedDate = it },
                        label = "Expected date (optional)",
                        modifier = Modifier.fillMaxWidth(),
                        allowClear = true,
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes (optional)") }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = {
                        val quantity = quantityText.toDoubleOrNull()
                        val cost = costText.toDoubleOrNull()
                        if (supplierId == null || itemId == null || quantity == null || quantity <= 0 || cost == null || cost < 0) {
                            formError = "Choose supplier and item, then enter a positive quantity and non-negative cost."
                        } else {
                            state.createPurchaseOrder(
                                supplierId!!,
                                orderDate,
                                expectedDate.takeIf { it.length == 10 },
                                notes.takeIf { it.isNotBlank() },
                                listOf(PoItemInput(itemId!!, quantity, cost)),
                            ) { error ->
                                formError = error
                                if (error == null) {
                                    quantityText = ""
                                    costText = ""
                                    orderDate = desktopTodayIsoDate()
                                    expectedDate = ""
                                    notes = ""
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = DesktopPrimary,
                        contentColor = DesktopWhite,
                    ),
                ) {
                    Text("Create order", maxLines = 1, softWrap = false)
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
        DesktopErrorCard(actionError, onDismiss = { actionError = null })
        DesktopDatePickerField(
            value = orderDateFilter,
            onValueChange = { orderDateFilter = it },
            label = "Order date filter",
            modifier = Modifier.fillMaxWidth(),
            allowClear = true,
        )
        Spacer(Modifier.height(12.dp))
        if (visibleOrders.isEmpty()) {
            DesktopEmptyState(
                if (orderDateFilter.isBlank()) "No purchase orders yet."
                else "No purchase orders recorded on $orderDateFilter.",
            )
        }
        BakeryLazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(visibleOrders, key = { it.id }) { order ->
                val lines = state.purchaseOrderItems.filter { it.purchaseOrderId == order.id }
                DesktopSurfaceCard(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = DesktopWhite),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                ) {
                    Row(modifier = Modifier.padding(16.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${order.poNumber}  |  ${order.status}", style = MaterialTheme.typography.titleMedium, color = DesktopPrimary)
                            Text("Supplier ${supplierLabel(order.supplierId)}  |  ${order.orderDate}", style = MaterialTheme.typography.bodySmall, color = DesktopPrimary)
                            lines.forEach { line ->
                                Text("${itemLabel(line.itemId)}: ${line.quantityReceived}/${line.quantityOrdered} @ ${money(line.unitCost)}", style = MaterialTheme.typography.bodySmall, color = DesktopPrimary)
                            }
                        }
                        if (order.status == "draft") {
                            Button(onClick = { state.approvePurchaseOrder(order.id) { actionError = it } }) { Text("Approve") }
                        }
                        if (order.status in setOf("draft", "approved")) {
                            TextButton(onClick = { state.cancelPurchaseOrder(order.id) { actionError = it } }) { Text("Cancel") }
                        }
                    }
                }
            }
        }
    }
}
