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
import com.whitelight.bakery.shared.SalesOrderItemInput
import com.whitelight.bakery.shared.availableStockText
import com.whitelight.bakery.shared.finishedGoodPickerLabel
import com.whitelight.bakery.shared.formatWholeQuantity
import com.whitelight.bakery.shared.stockUnitLabel
import com.whitelight.bakery.shared.isSellableFinishedProduct
import com.whitelight.bakery.shared.stockBalanceText
import com.whitelight.bakery.shared.stockItemLabel
import com.whitelight.bakery.state.BakeryAppState

/** Order creation validates stock; confirmation validates the credit limit. */
@Composable
fun SalesOrdersScreen(
    state: BakeryAppState,
    onNavigate: ((String, String?) -> Unit)? = null,
) {
    var showForm by remember { mutableStateOf(false) }
    var showQuickCustomer by remember { mutableStateOf(false) }
    var customerId by remember { mutableStateOf<String?>(null) }
    var itemId by remember { mutableStateOf<String?>(null) }
    var quantityText by remember { mutableStateOf("") }
    var priceText by remember { mutableStateOf("") }
    var orderDate by remember { mutableStateOf(todayIsoDate()) }
    var notes by remember { mutableStateOf("") }
    var formError by remember { mutableStateOf<String?>(null) }
    var actionError by remember { mutableStateOf<String?>(null) }
    var actionSuccess by remember { mutableStateOf<String?>(null) }
    var orderDateFilter by remember { mutableStateOf("") }
    val visibleOrders = state.salesOrders.filter { order ->
        orderDateFilter.isBlank() || order.orderDate == orderDateFilter
    }
    val visibleCustomers = state.customers.filter { customer ->
        customer.isActive && (state.selectedFactoryId == null || customer.factoryId == state.selectedFactoryId)
    }
    val sellableItems = state.items.filter { it.isActive && it.isSellableFinishedProduct() }
    val selectedItem = state.items.firstOrNull { it.id == itemId }
    // Stock shown beside the picker follows the chosen customer's factory; when
    // the owner has not chosen a customer yet, fall back to the selected factory.
    val stockFactoryId = state.customers.firstOrNull { it.id == customerId }?.factoryId
        ?: state.selectedFactoryId
    val quantity = quantityText.toDoubleOrNull()
    val price = priceText.toDoubleOrNull() ?: 0.0
    val total = if (quantity != null) quantity * price else null

    fun customerLabel(id: String?): String =
        state.customers.firstOrNull { it.id == id }?.let { "${it.code} - ${it.name}" } ?: "Select customer"

    fun itemLabel(id: String?): String =
        state.items.firstOrNull { it.id == id }?.let { stockItemLabel(it) } ?: "Select item"

    BakeryLazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Column {
        if (state.canCreateSalesOrders) {
            Button(onClick = { showForm = !showForm }) {
                Text(if (showForm) "Hide order form" else "New sales order")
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
                        label = "Customer",
                        options = visibleCustomers.map { it.id to "${it.code} - ${it.name}" },
                        selectedId = customerId,
                        onSelect = { customerId = it },
                    )
                    if (state.canCreateCustomers) {
                        TextButton(onClick = { showQuickCustomer = !showQuickCustomer }) {
                            Text(if (showQuickCustomer) "Hide new customer form" else "+ New customer")
                        }
                        if (showQuickCustomer) {
                            CustomerEntryForm(
                                state = state,
                                onCreated = { createdId ->
                                    customerId = createdId
                                    showQuickCustomer = false
                                },
                                onCancel = { showQuickCustomer = false },
                                embedded = true,
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    PickerMenu(
                        label = "Item",
                        options = sellableItems.map { item ->
                            item.id to finishedGoodPickerLabel(item, state.availableStock(item.id, stockFactoryId))
                        },
                        selectedId = itemId,
                        onSelect = { itemId = it },
                    )
                    Text(
                        text = "Only finished goods with available stock can be sold. Need stock? Record a production batch or a stock entry first.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (selectedItem != null) {
                        Text(
                            text = availableStockText(
                                selectedItem,
                                state.availableStock(selectedItem.id, stockFactoryId),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (onNavigate != null) {
                        Row {
                            TextButton(onClick = { onNavigate("Stock", null) }) { Text("Open Stock Entry") }
                            TextButton(onClick = { onNavigate("Production", null) }) { Text("Open Production") }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    DecimalTextField(value = quantityText, onValueChange = { quantityText = it }, label = "Quantity", modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    DecimalTextField(value = priceText, onValueChange = { priceText = it }, label = "Unit price", modifier = Modifier.fillMaxWidth())
                    if (total != null && total > 0.0 && selectedItem != null) {
                        Text(
                            text = "${formatWholeQuantity(quantity ?: 0.0)} ${stockUnitLabel(selectedItem)} × ${formatWholeQuantity(price)} = ${money(total)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    BakeryDatePickerField(
                        value = orderDate,
                        onValueChange = { orderDate = it },
                        label = "Order date",
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes (optional)") }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    ErrorBanner(formError, onDismiss = { formError = null })
                    Button(
                        onClick = {
                            val quantity = quantityText.toDoubleOrNull()
                            val price = priceText.toDoubleOrNull()
                            if (customerId == null || itemId == null || quantity == null || quantity <= 0 || price == null || price < 0) {
                                formError = "Choose customer and item, then enter a positive quantity and non-negative price."
                            } else {
                                state.createSalesOrder(
                                    customerId = customerId!!,
                                    orderDate = orderDate,
                                    notes = notes.takeIf { it.isNotBlank() },
                                    items = listOf(SalesOrderItemInput(itemId!!, quantity, price)),
                                    factoryId = stockFactoryId,
                                ) { error ->
                                    formError = error
                                    if (error == null) {
                                        showForm = false
                                        quantityText = ""
                                        priceText = ""
                                        orderDate = todayIsoDate()
                                        notes = ""
                                        actionSuccess = "Sales order created successfully."
                                    }
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !state.isSaving,
                    ) { Text(if (state.isSaving) "Saving..." else "Create order") }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        SuccessBanner(actionSuccess, onDismiss = { actionSuccess = null })
        ErrorBanner(actionError, onDismiss = { actionError = null })
        BakeryDatePickerField(
            value = orderDateFilter,
            onValueChange = { orderDateFilter = it },
            label = "Order date filter",
            modifier = Modifier.fillMaxWidth(),
            allowClear = true,
        )
        Spacer(Modifier.height(8.dp))
        Text("Sales orders (${visibleOrders.size})", style = MaterialTheme.typography.titleMedium)
            }
        }
        if (visibleOrders.isEmpty()) {
            item {
                EmptyState(
                    if (orderDateFilter.isBlank()) "No sales orders yet."
                    else "No sales orders recorded on $orderDateFilter.",
                )
            }
        } else {
            items(visibleOrders, key = { it.id }) { order ->
                    val lines = state.salesOrderItems.filter { it.salesOrderId == order.id }
                    val orderTotal = lines.sumOf { it.quantityOrdered * it.unitPrice }
                    val balance = state.customerBalances.firstOrNull { it.customerId == order.customerId }
                    SurfaceCard(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text("${order.soNumber}  |  ${order.status}", style = MaterialTheme.typography.titleMedium)
                            Text(customerLabel(order.customerId), style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = "Order date: ${order.orderDate}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            order.notes?.takeIf { it.isNotBlank() }?.let {
                                Text(
                                    text = "Notes: $it",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            lines.forEach { line ->
                                val lineItem = state.items.firstOrNull { it.id == line.itemId }
                                val lineTotal = line.quantityOrdered * line.unitPrice
                                Text(
                                    text = (lineItem?.name ?: itemLabel(line.itemId)) + ": " +
                                        (lineItem?.let { stockBalanceText(it, line.quantityOrdered) } ?: "${line.quantityOrdered}") +
                                        " × ${formatWholeQuantity(line.unitPrice)} = ${money(lineTotal)}" +
                                        (lineItem?.let { "  (delivered ${stockBalanceText(it, line.quantityDelivered)})" } ?: ""),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            Text(
                                text = "Total: ${money(orderTotal)}  |  " +
                                    "Paid: ${money(balance?.paidTotal ?: 0.0)}  |  " +
                                    "Outstanding: ${money(balance?.outstanding ?: 0.0)}",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Row {
                                if (state.canConfirmSalesOrders && order.status == "draft") {
                                    Button(
                                        onClick = {
                                            state.confirmSalesOrder(order.id) { error ->
                                                actionError = error
                                                if (error == null) actionSuccess = "Order ${order.soNumber} confirmed."
                                            }
                                        },
                                        enabled = !state.isSaving,
                                    ) { Text("Confirm") }
                                }
                                if (state.canConfirmSalesOrders && order.status in setOf("draft", "confirmed")) {
                                    TextButton(
                                        onClick = {
                                            state.cancelSalesOrder(order.id) { error ->
                                                actionError = error
                                                if (error == null) actionSuccess = "Order ${order.soNumber} cancelled."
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
    }
}
