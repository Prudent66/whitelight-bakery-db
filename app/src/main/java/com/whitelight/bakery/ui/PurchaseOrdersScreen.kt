package com.whitelight.bakery.ui

import com.whitelight.bakery.theme.White
import com.whitelight.bakery.theme.BrandPrimary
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
import com.whitelight.bakery.state.BakeryAppState

/** Purchase orders: raise with one line, approve/cancel, then receive partially. */
@Composable
fun PurchaseOrdersScreen(state: BakeryAppState) {
    var showForm by remember { mutableStateOf(false) }
    var showQuickSupplier by remember { mutableStateOf(false) }
    var supplierId by remember { mutableStateOf<String?>(null) }
    var itemId by remember { mutableStateOf<String?>(null) }
    var quantityText by remember { mutableStateOf("") }
    var costText by remember { mutableStateOf("") }
    var orderDate by remember { mutableStateOf(todayIsoDate()) }
    var expectedDate by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var formError by remember { mutableStateOf<String?>(null) }
    var actionError by remember { mutableStateOf<String?>(null) }
    var orderDateFilter by remember { mutableStateOf("") }
    val visibleOrders = state.purchaseOrders.filter { order ->
        orderDateFilter.isBlank() || order.orderDate == orderDateFilter
    }

    fun supplierLabel(id: String?): String =
        state.suppliers.firstOrNull { it.id == id }?.let { "${it.code} - ${it.name}" } ?: "Select supplier"

    fun itemLabel(id: String?): String =
        state.items.firstOrNull { it.id == id }?.let { "${it.code} - ${it.name} (${it.unit})" } ?: "Select item"

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        if (state.canCreatePurchaseOrders) {
            Button(onClick = { showForm = !showForm }) {
                Text(if (showForm) "Hide order form" else "New purchase order")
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
                        label = "Supplier",
                        options = state.suppliers.filter { it.isActive }.map { it.id to "${it.code} - ${it.name}" },
                        selectedId = supplierId,
                        onSelect = { supplierId = it },
                    )
                    if (state.canCreatePurchaseOrders) {
                        TextButton(onClick = { showQuickSupplier = !showQuickSupplier }) {
                            Text(if (showQuickSupplier) "Hide new supplier form" else "+ New supplier")
                        }
                        if (showQuickSupplier) {
                            SupplierEntryForm(
                                state = state,
                                onCreated = { createdId ->
                                    supplierId = createdId
                                    showQuickSupplier = false
                                },
                                onCancel = { showQuickSupplier = false },
                                embedded = true,
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    PickerMenu(
                        label = "Item",
                        options = state.items.filter { it.isActive }.map { it.id to "${it.code} - ${it.name} (${it.unit})" },
                        selectedId = itemId,
                        onSelect = { itemId = it },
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
                        value = costText,
                        onValueChange = { costText = it },
                        label = "Unit cost",
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    BakeryDatePickerField(
                        value = orderDate,
                        onValueChange = { orderDate = it },
                        label = "Order date",
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    BakeryDatePickerField(
                        value = expectedDate,
                        onValueChange = { expectedDate = it },
                        label = "Expected date (optional)",
                        modifier = Modifier.fillMaxWidth(),
                        allowClear = true,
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
                            val cost = costText.toDoubleOrNull()
                            if (supplierId == null || itemId == null || quantity == null ||
                                quantity <= 0 || cost == null || cost < 0
                            ) {
                                formError = "Choose supplier and item, then enter a positive quantity and non-negative cost."
                            } else {
                                state.createPurchaseOrder(
                                    supplierId = supplierId!!,
                                    orderDate = orderDate,
                                    expectedDate = expectedDate.takeIf { it.length == 10 },
                                    notes = notes.takeIf { it.isNotBlank() },
                                    items = listOf(PoItemInput(itemId!!, quantity, cost)),
                                ) { error ->
                                    formError = error
                                    if (error == null) {
                                        showForm = false
                                        quantityText = ""
                                        costText = ""
                                        orderDate = todayIsoDate()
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
                            containerColor = BrandPrimary,
                            contentColor = White,
                        ),
                    ) {
                        Text("Create order", maxLines = 1, softWrap = false)
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        ErrorBanner(actionError, onDismiss = { actionError = null })
        BakeryDatePickerField(
            value = orderDateFilter,
            onValueChange = { orderDateFilter = it },
            label = "Order date filter",
            modifier = Modifier.fillMaxWidth(),
            allowClear = true,
        )
        Spacer(Modifier.height(8.dp))
        Text("Purchase orders (${visibleOrders.size})", style = MaterialTheme.typography.titleMedium)
        if (visibleOrders.isEmpty()) {
            EmptyState(
                if (orderDateFilter.isBlank()) "No purchase orders yet."
                else "No purchase orders recorded on $orderDateFilter.",
            )
        } else {
            BakeryLazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(visibleOrders, key = { it.id }) { order ->
                    val lines = state.purchaseOrderItems.filter { it.purchaseOrderId == order.id }
                    SurfaceCard(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = "${order.poNumber}  |  ${order.status}",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(supplierLabel(order.supplierId), style = MaterialTheme.typography.bodyMedium)
                            lines.forEach { line ->
                                Text(
                                    text = "${itemLabel(line.itemId)}: ${line.quantityReceived}/${line.quantityOrdered} @ ${money(line.unitCost)}",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            Row {
                                if (state.canApprovePurchaseOrders && order.status == "draft") {
                                    Button(onClick = { state.approvePurchaseOrder(order.id) { actionError = it } }) {
                                        Text("Approve")
                                    }
                                }
                                if (state.canApprovePurchaseOrders && order.status in setOf("draft", "approved")) {
                                    TextButton(onClick = { state.cancelPurchaseOrder(order.id) { actionError = it } }) {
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
}
