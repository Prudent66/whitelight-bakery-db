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
import com.whitelight.bakery.shared.PackagingSpec
import com.whitelight.bakery.shared.PurchaseOrderBalance
import com.whitelight.bakery.shared.PoItemInput
import com.whitelight.bakery.shared.purchaseOrderBalances
import com.whitelight.bakery.shared.finishedGoodPickerLabel
import com.whitelight.bakery.shared.formatMoney
import com.whitelight.bakery.shared.availableStockText
import com.whitelight.bakery.shared.formatQuantity
import com.whitelight.bakery.shared.formatWholeQuantity
import com.whitelight.bakery.shared.stockUnitLabel
import com.whitelight.bakery.shared.isTransferableRawMaterial
import com.whitelight.bakery.shared.itemPickerLabel
import com.whitelight.bakery.shared.stockBalanceText
import com.whitelight.bakery.shared.stockItemLabel
import com.whitelight.bakery.shared.packagingBaseQuantity
import com.whitelight.bakery.shared.packagingBaseUnitCost
import com.whitelight.bakery.shared.packagingDisplayUnitPrice
import com.whitelight.bakery.shared.packagingSpecFor
import com.whitelight.bakery.shared.packagingTotal
import com.whitelight.bakery.state.BakeryAppState

private val PO_BAG_SIZE_OPTIONS = listOf(50.0, 100.0)
private val PO_GALLON_SIZE_OPTIONS = listOf(20.0, 25.0)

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
    var bagSizeKg by remember { mutableStateOf(50.0) }
    var litresPerGallon by remember { mutableStateOf(20.0) }
    var customGallonText by remember { mutableStateOf("") }
    var formError by remember { mutableStateOf<String?>(null) }
    var formSuccess by remember { mutableStateOf<String?>(null) }
    var actionError by remember { mutableStateOf<String?>(null) }
    var actionSuccess by remember { mutableStateOf<String?>(null) }
    var orderDateFilter by remember { mutableStateOf("") }
    val visibleOrders = state.purchaseOrders.filter { order ->
        orderDateFilter.isBlank() || order.orderDate == orderDateFilter
    }
    val orderBalances = purchaseOrderBalances(
        orders = state.purchaseOrders,
        lines = state.purchaseOrderItems,
        payments = state.supplierPayments,
    )

    val selectedSupplier = state.suppliers.firstOrNull { it.id == supplierId }
    val stockFactoryId = selectedSupplier?.factoryId ?: state.selectedFactoryId
    val selectedItem = state.items.firstOrNull { it.id == itemId }
    val isRawMaterial = selectedItem?.isTransferableRawMaterial() == true
    val spec: PackagingSpec? = selectedItem
        ?.takeIf { isRawMaterial }
        ?.let { packagingSpecFor(it, bagSizeKg, litresPerGallon) }
    val count = quantityText.toDoubleOrNull()
    val unitPrice = costText.toDoubleOrNull() ?: 0.0
    val total = if (count != null) packagingTotal(count, unitPrice) else null

    fun supplierLabel(id: String?): String =
        state.suppliers.firstOrNull { it.id == id }?.let { "${it.code} - ${it.name}" } ?: "Select supplier"

    fun itemLabel(id: String?): String =
        state.items.firstOrNull { it.id == id }?.let { stockItemLabel(it) } ?: "Select item"

    BakeryLazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Column {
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
                        options = state.items.filter { it.isActive }.map { item ->
                            val available = state.availableStock(item.id, stockFactoryId)
                            item.id to if (item.isTransferableRawMaterial()) {
                                itemPickerLabel(item, available)
                            } else {
                                finishedGoodPickerLabel(item, available)
                            }
                        },
                        selectedId = itemId,
                        onSelect = { itemId = it },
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
                    if (spec?.supportsBagSize == true) {
                        Spacer(Modifier.height(8.dp))
                        PickerMenu(
                            label = "Bag size",
                            options = PO_BAG_SIZE_OPTIONS.map { it.toString() to "${formatQuantity(it)}kg" },
                            selectedId = bagSizeKg.toString(),
                            onSelect = { bagSizeKg = it.toDoubleOrNull() ?: 50.0 },
                        )
                    }
                    if (spec?.supportsGallonSize == true) {
                        Spacer(Modifier.height(8.dp))
                        PickerMenu(
                            label = "Litres per gallon",
                            options = PO_GALLON_SIZE_OPTIONS.map { it.toString() to "${formatQuantity(it)}L gallon" } +
                                ("custom" to "Custom litres per gallon"),
                            selectedId = PO_GALLON_SIZE_OPTIONS.firstOrNull { it == litresPerGallon }?.toString() ?: "custom",
                            onSelect = { value ->
                                if (value == "custom") {
                                    customGallonText = litresPerGallon.toString()
                                } else {
                                    litresPerGallon = value.toDoubleOrNull() ?: 20.0
                                }
                            },
                        )
                        if (customGallonText.isNotBlank() || PO_GALLON_SIZE_OPTIONS.none { it == litresPerGallon }) {
                            DecimalTextField(
                                value = customGallonText,
                                onValueChange = {
                                    customGallonText = it
                                    it.toDoubleOrNull()?.takeIf { value -> value > 0.0 }?.let { value ->
                                        litresPerGallon = value
                                    }
                                },
                                label = "Custom litres per gallon",
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    DecimalTextField(
                        value = quantityText,
                        onValueChange = { quantityText = it },
                        label = spec?.quantityHeader ?: "Quantity",
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    DecimalTextField(
                        value = costText,
                        onValueChange = { costText = it },
                        label = spec?.unitPriceLabel ?: "Unit cost",
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (total != null && total > 0.0 && selectedItem != null) {
                        Text(
                            text = "${formatWholeQuantity(count ?: 0.0)} ${stockUnitLabel(selectedItem)} × ${formatWholeQuantity(unitPrice)} = ${money(total)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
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
                    SuccessBanner(formSuccess, onDismiss = { formSuccess = null })
                    ErrorBanner(formError, onDismiss = { formError = null })
                    Button(
                        onClick = {
                            val quantity = quantityText.toDoubleOrNull()
                            val cost = costText.toDoubleOrNull()
                            if (supplierId == null || selectedItem == null || quantity == null ||
                                quantity <= 0 || cost == null || cost < 0
                            ) {
                                formError = "Choose supplier and item, then enter a positive quantity and non-negative cost."
                            } else {
                                val packaging = spec
                                val baseQuantity = packaging
                                    ?.let { packagingBaseQuantity(it, quantity) }
                                    ?: quantity
                                val baseUnitCost = packaging
                                    ?.let { packagingBaseUnitCost(it, cost) }
                                    ?: cost
                                val finalNotes = notes.takeIf { it.isNotBlank() }
                                state.createPurchaseOrder(
                                    supplierId = supplierId!!,
                                    orderDate = orderDate,
                                    expectedDate = expectedDate.takeIf { it.length == 10 },
                                    notes = finalNotes,
                                    items = listOf(PoItemInput(selectedItem.id, baseQuantity, baseUnitCost)),
                                ) { error ->
                                    formError = error
                                    if (error == null) {
                                        formSuccess = "Purchase order created: " +
                                            "${formatWholeQuantity(quantity)} x " +
                                            "${packaging?.packSizeLabel ?: stockUnitLabel(selectedItem)}" +
                                            " for ${formatMoney(packagingTotal(quantity, cost))}."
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
                        enabled = !state.isSaving,
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = BrandPrimary,
                            contentColor = White,
                        ),
                    ) {
                        Text(if (state.isSaving) "Saving..." else "Create order", maxLines = 1, softWrap = false)
                    }
                    Spacer(Modifier.height(12.dp))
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
        Text("Purchase orders (${visibleOrders.size})", style = MaterialTheme.typography.titleMedium)
            }
        }
        if (visibleOrders.isEmpty()) {
            item {
                EmptyState(
                    if (orderDateFilter.isBlank()) "No purchase orders yet."
                    else "No purchase orders recorded on $orderDateFilter.",
                )
            }
        } else {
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
                            Text(
                                text = "Order date: ${order.orderDate}" +
                                    (order.expectedDate?.takeIf { it.isNotBlank() }
                                        ?.let { "  |  Expected: $it" } ?: ""),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            lines.forEach { line ->
                                val lineItem = state.items.firstOrNull { it.id == line.itemId }
                                val physicalUnitPrice = lineItem
                                    ?.let { packagingDisplayUnitPrice(it, line.unitCost) }
                                    ?: line.unitCost
                                val lineTotal = line.quantityOrdered * line.unitCost
                                Text(
                                    text = (lineItem?.name ?: itemLabel(line.itemId)) + ": " +
                                        (lineItem?.let { stockBalanceText(it, line.quantityOrdered) } ?: "${line.quantityOrdered}") +
                                        " × ${formatWholeQuantity(physicalUnitPrice)} = ${money(lineTotal)}" +
                                        (lineItem?.let { "  (received ${stockBalanceText(it, line.quantityReceived)})" } ?: ""),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            val balance = orderBalances[order.id]
                                ?: PurchaseOrderBalance(0.0, 0.0, 0.0, 0.0)
                            if (order.status == "cancelled") {
                                Text(
                                    text = "Cancelled",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.error,
                                    maxLines = 1,
                                )
                                Text(
                                    text = "Total: ${money(balance.orderedValue)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.error,
                                    maxLines = 1,
                                )
                                Text(
                                    text = "Received: ${money(0.0)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.error,
                                    maxLines = 1,
                                )
                                Text(
                                    text = "Paid: ${money(0.0)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.error,
                                    maxLines = 1,
                                )
                                Text(
                                    text = "Outstanding: ${money(0.0)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.error,
                                    maxLines = 1,
                                )
                            } else {
                                Text(
                                    text = "Total: ${money(balance.orderedValue)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                )
                                Text(
                                    text = "Received: ${money(balance.receivedValue)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                )
                                Text(
                                    text = "Paid: ${money(balance.paid)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                )
                                Text(
                                    text = "Outstanding: ${money(balance.outstanding)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                )
                            }
                            order.notes
                                ?.split("|")
                                ?.map { it.trim() }
                                ?.filterNot { it.startsWith("Packaging:") }
                                ?.filter { it.isNotBlank() }
                                ?.joinToString(" | ")
                                ?.takeIf { it.isNotBlank() }
                                ?.let { userNotes ->
                                    Text(
                                        text = userNotes,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            Row {
                                if (state.canApprovePurchaseOrders && order.status == "draft") {
                                    Button(
                                        onClick = { state.approvePurchaseOrder(order.id) { actionError = it } },
                                        enabled = !state.isSaving,
                                    ) { Text("Approve") }
                                }
                                if (state.canApprovePurchaseOrders && order.status in setOf("draft", "approved")) {
                                    TextButton(
                                        onClick = {
                                            state.cancelPurchaseOrder(order.id) { error ->
                                                actionError = error
                                                if (error == null) {
                                                    actionSuccess = "Order ${order.poNumber} cancelled."
                                                }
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
