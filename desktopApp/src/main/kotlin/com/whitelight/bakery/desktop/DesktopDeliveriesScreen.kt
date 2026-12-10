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
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.whitelight.bakery.shared.Delivery
import com.whitelight.bakery.shared.DeliveryLineInput

/** Scheduling checks stock; assigning a driver only dispatches; completion issues stock. */
@Composable
fun DesktopDeliveriesScreen(state: DesktopAppState) {
    var orderId by remember { mutableStateOf<String?>(null) }
    var warehouseId by remember { mutableStateOf<String?>(null) }
    var lineId by remember { mutableStateOf<String?>(null) }
    var quantityText by remember { mutableStateOf("") }
    var deliveryDate by remember { mutableStateOf(desktopTodayIsoDate()) }
    var notes by remember { mutableStateOf("") }
    var formError by remember { mutableStateOf<String?>(null) }
    var actionError by remember { mutableStateOf<String?>(null) }

    fun itemLabel(id: String): String =
        state.items.firstOrNull { it.id == id }?.let { com.whitelight.bakery.shared.stockItemName(it) }
            ?: id.take(8)

    fun warehouseLabel(id: String): String =
        state.warehouses.firstOrNull { it.id == id }?.code ?: id.take(8)

    val deliverableOrders = state.salesOrders.filter {
        it.status == "confirmed" || it.status == "partially_delivered"
    }
    val openLines = state.salesOrderItems.filter {
        it.salesOrderId == orderId && it.quantityDelivered < it.quantityOrdered
    }

    BakeryLazyColumn(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Column {
        Text("Deliveries (${state.deliveries.size})", style = MaterialTheme.typography.titleLarge, color = DesktopPrimary)
        Spacer(Modifier.height(8.dp))
        DesktopFormCard(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = DesktopWhite),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        ) {
            Row(modifier = Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    DesktopPickerMenu("Sales order", deliverableOrders.map { it.id to it.soNumber }, orderId) {
                        orderId = it; lineId = null
                    }
                    Spacer(Modifier.height(8.dp))
                    DesktopPickerMenu("Warehouse", state.warehouses.map { it.id to "${it.code} (${it.name})" }, warehouseId) { warehouseId = it }
                }
                Column(modifier = Modifier.weight(1f)) {
                    DesktopPickerMenu(
                        "Order line",
                        openLines.map { line ->
                            line.id to "${itemLabel(line.itemId)} - " +
                                (state.items.firstOrNull { it.id == line.itemId }?.let {
                                    com.whitelight.bakery.shared.stockBalanceText(
                                        it,
                                        line.quantityOrdered - line.quantityDelivered,
                                    )
                                } ?: "${line.quantityOrdered - line.quantityDelivered}") +
                                " left"
                        },
                        lineId,
                    ) { lineId = it }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = quantityText, onValueChange = { quantityText = it }, label = { Text("Quantity") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                Column(modifier = Modifier.weight(1f)) {
                    DesktopDatePickerField(
                        value = deliveryDate,
                        onValueChange = { deliveryDate = it },
                        label = "Delivery date",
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
                            state.createDelivery(
                                orderId!!,
                                warehouseId!!,
                                deliveryDate,
                                listOf(DeliveryLineInput(lineId!!, quantity)),
                                notes.takeIf { it.isNotBlank() },
                            ) { error ->
                                formError = error
                                if (error == null) {
                                    quantityText = ""
                                    deliveryDate = desktopTodayIsoDate()
                                    notes = ""
                                }
                            }
                        }
                    }) { Text("Schedule delivery") }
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
            }
        }
        items(state.deliveries, key = { it.id }) { delivery ->
            DeliveryRow(state, delivery, ::itemLabel, ::warehouseLabel) { error -> actionError = error }
        }
    }
}

@Composable
private fun DeliveryRow(
    state: DesktopAppState,
    delivery: Delivery,
    itemLabel: (String) -> String,
    warehouseLabel: (String) -> String,
    onError: (String?) -> Unit,
) {
    var driverName by remember { mutableStateOf("") }
    val line = state.salesOrderItems.firstOrNull { it.id == delivery.salesOrderItemId }
    val order = state.salesOrders.firstOrNull { it.id == delivery.salesOrderId }
    val resolvedItem = line?.let { itemLabel(it.itemId) } ?: ""

    DesktopSurfaceCard(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = DesktopWhite),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Row(modifier = Modifier.padding(16.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("${delivery.deliveryNumber}  |  ${delivery.status}", style = MaterialTheme.typography.titleMedium, color = DesktopPrimary)
                Text(
                    "${order?.soNumber ?: ""}  |  $resolvedItem  |  ${warehouseLabel(delivery.warehouseId)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = DesktopPrimary,
                )
                val deliveryItem = line?.let { state.items.firstOrNull { item -> item.id == it.itemId } }
                Text(
                    (deliveryItem?.let { com.whitelight.bakery.shared.stockBalanceText(it, delivery.quantity) }
                        ?: "${delivery.quantity}") +
                        " @ ${money(delivery.unitPrice)}" +
                        (delivery.driverName?.let { "  |  Driver: $it" } ?: ""),
                    style = MaterialTheme.typography.bodySmall,
                    color = DesktopPrimary,
                )
            }
            Column {
                if (delivery.status == "scheduled") {
                    OutlinedTextField(value = driverName, onValueChange = { driverName = it }, label = { Text("Driver") }, singleLine = true)
                    Button(onClick = { state.dispatchDelivery(delivery.id, driverName) { onError(it) } }) { Text("Dispatch") }
                }
                if (delivery.status == "dispatched") {
                    Button(onClick = { state.completeDelivery(delivery.id) { onError(it) } }) { Text("Complete") }
                }
                if (delivery.status in setOf("scheduled", "dispatched")) {
                    TextButton(onClick = { state.cancelDelivery(delivery.id) { onError(it) } }) { Text("Cancel") }
                }
            }
        }
    }
}
