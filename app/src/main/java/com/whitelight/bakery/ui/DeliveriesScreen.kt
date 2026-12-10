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
import com.whitelight.bakery.shared.Delivery
import com.whitelight.bakery.shared.DeliveryLineInput
import com.whitelight.bakery.state.BakeryAppState

/** Scheduling checks stock; a driver only dispatches; completion issues stock. */
@Composable
fun DeliveriesScreen(state: BakeryAppState) {
    var showForm by remember { mutableStateOf(false) }
    var orderId by remember { mutableStateOf<String?>(null) }
    var warehouseId by remember { mutableStateOf<String?>(null) }
    var lineId by remember { mutableStateOf<String?>(null) }
    var quantityText by remember { mutableStateOf("") }
    var deliveryDate by remember { mutableStateOf(todayIsoDate()) }
    var notes by remember { mutableStateOf("") }
    var formError by remember { mutableStateOf<String?>(null) }
    var actionError by remember { mutableStateOf<String?>(null) }

    fun itemLabel(id: String?): String =
        state.items.firstOrNull { it.id == id }?.let { com.whitelight.bakery.shared.stockItemName(it) }
            ?: id?.take(8).orEmpty()

    fun orderLabel(id: String?): String =
        state.salesOrders.firstOrNull { it.id == id }?.soNumber ?: id?.take(8).orEmpty()

    fun warehouseLabel(id: String): String =
        state.warehouses.firstOrNull { it.id == id }?.code ?: id.take(8)

    val deliverableOrders = state.salesOrders.filter {
        it.status == "confirmed" || it.status == "partially_delivered"
    }
    val openLines = state.salesOrderItems.filter {
        it.salesOrderId == orderId && it.quantityDelivered < it.quantityOrdered
    }

    BakeryLazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Column {
        if (state.canCreateSalesOrders) {
            Button(onClick = { showForm = !showForm }) {
                Text(if (showForm) "Hide delivery form" else "Schedule delivery")
            }
        }
        if (showForm && state.canCreateSalesOrders) {
            Spacer(Modifier.height(8.dp))
            BakeryFormCard(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    PickerMenu(
                        label = "Sales order",
                        options = deliverableOrders.map { it.id to it.soNumber },
                        selectedId = orderId,
                        onSelect = { orderId = it; lineId = null },
                    )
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
                            line.id to "${itemLabel(line.itemId)} - " +
                                (state.items.firstOrNull { it.id == line.itemId }?.let {
                                    com.whitelight.bakery.shared.stockBalanceText(
                                        it,
                                        line.quantityOrdered - line.quantityDelivered,
                                    )
                                } ?: "${line.quantityOrdered - line.quantityDelivered}") +
                                " left"
                        },
                        selectedId = lineId,
                        onSelect = { lineId = it },
                    )
                    Spacer(Modifier.height(8.dp))
                    DecimalTextField(value = quantityText, onValueChange = { quantityText = it }, label = "Quantity", modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    BakeryDatePickerField(
                        value = deliveryDate,
                        onValueChange = { deliveryDate = it },
                        label = "Delivery date",
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes (optional)") }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    ErrorBanner(formError, onDismiss = { formError = null })
                    Button(
                        onClick = {
                            val quantity = quantityText.toDoubleOrNull()
                            if (orderId == null || warehouseId == null || lineId == null || quantity == null || quantity <= 0) {
                                formError = "Choose an order, warehouse and line, then enter a positive quantity."
                            } else {
                                state.createDelivery(
                                    salesOrderId = orderId!!,
                                    warehouseId = warehouseId!!,
                                    deliveryDate = deliveryDate,
                                    lines = listOf(DeliveryLineInput(lineId!!, quantity)),
                                    notes = notes.takeIf { it.isNotBlank() },
                                ) { error ->
                                    formError = error
                                    if (error == null) {
                                        quantityText = ""
                                        deliveryDate = todayIsoDate()
                                        notes = ""
                                    }
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Schedule delivery") }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        ErrorBanner(actionError, onDismiss = { actionError = null })
        Text("Deliveries (${state.deliveries.size})", style = MaterialTheme.typography.titleMedium)
            }
        }
        if (state.deliveries.isEmpty()) {
            item { EmptyState("No deliveries scheduled yet.") }
        } else {
            items(state.deliveries, key = { it.id }) { delivery ->
                DeliveryRow(state, delivery, itemLabel(null), orderLabel(delivery.salesOrderId), warehouseLabel(delivery.warehouseId)) { error ->
                    actionError = error
                }
            }
        }
    }
}

@Composable
private fun DeliveryRow(
    state: BakeryAppState,
    delivery: Delivery,
    itemName: String,
    orderName: String,
    warehouseName: String,
    onError: (String?) -> Unit,
) {
    var driverName by remember { mutableStateOf("") }
    val line = state.salesOrderItems.firstOrNull { it.id == delivery.salesOrderItemId }
    val resolvedItem = line?.let { state.items.firstOrNull { item -> item.id == it.itemId }?.name }
        ?: itemName

    SurfaceCard(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text("${delivery.deliveryNumber}  |  ${delivery.status}", style = MaterialTheme.typography.titleMedium)
            Text("$orderName  |  $resolvedItem  |  $warehouseName", style = MaterialTheme.typography.bodySmall)
            val deliveryItem = line?.let { state.items.firstOrNull { item -> item.id == it.itemId } }
            Text(
                text = (deliveryItem?.let { com.whitelight.bakery.shared.stockBalanceText(it, delivery.quantity) }
                    ?: "${delivery.quantity}") +
                    " @ ${money(delivery.unitPrice)}" +
                    (delivery.driverName?.let { "  |  Driver: $it" } ?: ""),
                style = MaterialTheme.typography.bodySmall,
            )
            if (state.canCreateSalesOrders && delivery.status == "scheduled") {
                OutlinedTextField(
                    value = driverName,
                    onValueChange = { driverName = it },
                    label = { Text("Driver name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(onClick = { state.dispatchDelivery(delivery.id, driverName) { onError(it) } }) {
                    Text("Assign driver / Dispatch")
                }
            }
            if (state.canCreateSalesOrders && delivery.status == "dispatched") {
                Button(onClick = { state.completeDelivery(delivery.id) { onError(it) } }) {
                    Text("Complete delivery")
                }
            }
            if (delivery.status in setOf("scheduled", "dispatched")) {
                TextButton(onClick = { state.cancelDelivery(delivery.id) { onError(it) } }) {
                    Text("Cancel")
                }
            }
        }
    }
}
