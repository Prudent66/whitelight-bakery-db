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
import kotlin.math.floor

private val DESKTOP_PO_BAG_SIZE_OPTIONS = listOf(50.0, 100.0)
private val DESKTOP_PO_GALLON_SIZE_OPTIONS = listOf(20.0, 25.0)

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
    var bagSizeKg by remember { mutableStateOf(50.0) }
    var litresPerGallon by remember { mutableStateOf(20.0) }
    var customGallonText by remember { mutableStateOf("") }
    var formError by remember { mutableStateOf<String?>(null) }
    var formSuccess by remember { mutableStateOf<String?>(null) }
    var actionError by remember { mutableStateOf<String?>(null) }
    var actionSuccess by remember { mutableStateOf<String?>(null) }
    var editingOrderId by remember { mutableStateOf<String?>(null) }
    var editingLineId by remember { mutableStateOf<String?>(null) }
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

    fun supplierLabel(id: String): String =
        state.suppliers.firstOrNull { it.id == id }?.code ?: id.take(8)

    fun itemLabel(id: String): String =
        state.items.firstOrNull { it.id == id }?.let { stockItemLabel(it) } ?: id.take(8)

    BakeryLazyColumn(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Column {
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
                    DesktopPickerMenu(
                        "Item",
                        state.items.filter { it.isActive }.map { item ->
                            item.id to itemPickerLabel(item, state.availableStock(item.id, stockFactoryId))
                        },
                        itemId,
                    ) { itemId = it }
                    if (selectedItem != null) {
                        Text(
                            text = availableStockText(
                                selectedItem,
                                state.availableStock(selectedItem.id, stockFactoryId),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = DesktopMuted,
                        )
                    }
                    if (spec?.supportsBagSize == true) {
                        Spacer(Modifier.height(8.dp))
                        DesktopPickerMenu(
                            "Bag size",
                            DESKTOP_PO_BAG_SIZE_OPTIONS.map { it.toString() to "${formatQuantity(it)}kg" },
                            bagSizeKg.toString(),
                        ) { bagSizeKg = it.toDoubleOrNull() ?: 50.0 }
                    }
                    if (spec?.supportsGallonSize == true) {
                        Spacer(Modifier.height(8.dp))
                        DesktopPickerMenu(
                            "Litres per gallon",
                            DESKTOP_PO_GALLON_SIZE_OPTIONS.map { it.toString() to "${formatQuantity(it)}L gallon" } +
                                ("custom" to "Custom litres per gallon"),
                            DESKTOP_PO_GALLON_SIZE_OPTIONS.firstOrNull { it == litresPerGallon }?.toString() ?: "custom",
                        ) { value ->
                            if (value == "custom") {
                                customGallonText = litresPerGallon.toString()
                            } else {
                                litresPerGallon = value.toDoubleOrNull() ?: 20.0
                            }
                        }
                        if (customGallonText.isNotBlank() ||
                            DESKTOP_PO_GALLON_SIZE_OPTIONS.none { it == litresPerGallon }
                        ) {
                            OutlinedTextField(
                                value = customGallonText,
                                onValueChange = {
                                    customGallonText = it
                                    it.toDoubleOrNull()?.takeIf { value -> value > 0.0 }?.let { value ->
                                        litresPerGallon = value
                                    }
                                },
                                label = { Text("Custom litres per gallon") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    OutlinedTextField(
                        value = quantityText,
                        onValueChange = { quantityText = it },
                        label = { Text(spec?.quantityHeader ?: "Quantity") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = costText,
                        onValueChange = { costText = it },
                        label = { Text(spec?.unitPriceLabel ?: "Unit cost") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (total != null && total > 0.0 && selectedItem != null) {
                        Text(
                            text = "${formatWholeQuantity(count ?: 0.0)} ${stockUnitLabel(selectedItem)} × ${formatWholeQuantity(unitPrice)} = ${money(total)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = DesktopPrimary,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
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
                }
                Column(modifier = Modifier.weight(1f)) {
                    OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes (optional)") }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    DesktopSuccessCard(formSuccess, onDismiss = { formSuccess = null })
                    DesktopErrorCard(formError, onDismiss = { formError = null })
                    Spacer(Modifier.height(8.dp))
                    DesktopBakeryButton(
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
                                        quantityText = ""
                                        costText = ""
                                        orderDate = desktopTodayIsoDate()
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
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                    ) {
                        Text(if (state.isSaving) "Saving..." else "Create order", maxLines = 1, softWrap = false)
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        DesktopSuccessCard(actionSuccess, onDismiss = { actionSuccess = null })
        DesktopErrorCard(actionError, onDismiss = { actionError = null })
        Spacer(Modifier.height(12.dp))
        DesktopDatePickerField(
            value = orderDateFilter,
            onValueChange = { orderDateFilter = it },
            label = "Order date filter",
            modifier = Modifier.fillMaxWidth(),
            allowClear = true,
        )
        Spacer(Modifier.height(12.dp))
            }
        }
        if (visibleOrders.isEmpty()) {
            item {
                DesktopEmptyState(
                    if (orderDateFilter.isBlank()) "No purchase orders yet."
                    else "No purchase orders recorded on $orderDateFilter.",
                )
            }
        }
        items(visibleOrders, key = { it.id }) { order ->
                val lines = state.purchaseOrderItems.filter { it.purchaseOrderId == order.id }
                DesktopSurfaceCard(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = DesktopWhite),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${order.poNumber}  |  ${order.status}", style = MaterialTheme.typography.titleMedium, color = DesktopPrimary)
                            Text("Supplier ${supplierLabel(order.supplierId)}  |  Order date: ${order.orderDate}" +
                                (order.expectedDate?.takeIf { it.isNotBlank() }
                                    ?.let { "  |  Expected: $it" } ?: ""), style = MaterialTheme.typography.bodySmall, color = DesktopPrimary)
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
                                    color = DesktopPrimary,
                                )
                                if (lineItem != null && state.canEditRecord("purchasing")) {
                                    TextButton(
                                        onClick = {
                                            editingLineId =
                                                if (editingLineId == line.id) null else line.id
                                        },
                                    ) {
                                        Text(
                                            if (editingLineId == line.id) "Close line edit"
                                            else "Edit quantity & price",
                                            color = DesktopPrimary,
                                        )
                                    }
                                }
                                if (editingLineId == line.id && lineItem != null) {
                                    Spacer(Modifier.height(4.dp))
                                    DesktopPurchaseOrderLineEditForm(
                                        state = state,
                                        line = line,
                                        item = lineItem,
                                        onSaved = {
                                            editingLineId = null
                                            actionSuccess = "Line updated; totals, stock and " +
                                                "supplier balances recalculated."
                                        },
                                        onCancel = { editingLineId = null },
                                    )
                                }
                            }
                            val balance = orderBalances[order.id]
                                ?: PurchaseOrderBalance(0.0, 0.0, 0.0, 0.0)
                            if (order.status == "cancelled") {
                                Text(
                                    "Cancelled",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.error,
                                    maxLines = 1,
                                )
                                Text(
                                    "Total: ${money(balance.orderedValue)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.error,
                                    maxLines = 1,
                                )
                                Text(
                                    "Received: ${money(0.0)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.error,
                                    maxLines = 1,
                                )
                                Text(
                                    "Paid: ${money(0.0)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.error,
                                    maxLines = 1,
                                )
                                Text(
                                    "Outstanding: ${money(0.0)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.error,
                                    maxLines = 1,
                                )
                            } else {
                                Text(
                                    "Total: ${money(balance.orderedValue)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.secondary,
                                    maxLines = 1,
                                )
                                Text(
                                    "Received: ${money(balance.receivedValue)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.secondary,
                                    maxLines = 1,
                                )
                                Text(
                                    "Paid: ${money(balance.paid)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.secondary,
                                    maxLines = 1,
                                )
                                Text(
                                    "Outstanding: ${money(balance.outstanding)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.secondary,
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
                                    Text(userNotes, style = MaterialTheme.typography.bodySmall, color = DesktopMuted)
                                }
                        }
                        if (order.status == "draft") {
                            DesktopBakeryButton(
                                onClick = {
                                    state.approvePurchaseOrder(order.id) { error ->
                                        actionError = error
                                        if (error == null) actionSuccess = "Order ${order.poNumber} approved."
                                    }
                                },
                                enabled = !state.isSaving,
                            ) { Text("Approve") }
                        }
                        if (order.status in setOf("draft", "approved")) {
                            TextButton(
                                onClick = {
                                    state.cancelPurchaseOrder(order.id) { error ->
                                        actionError = error
                                        if (error == null) actionSuccess = "Order ${order.poNumber} cancelled."
                                    }
                                },
                                enabled = !state.isSaving,
                            ) { Text("Cancel") }
                        }
                        if (state.canEditRecord("purchasing")) {
                            TextButton(
                                onClick = {
                                    editingOrderId =
                                        if (editingOrderId == order.id) null else order.id
                                },
                            ) {
                                Text(
                                    if (editingOrderId == order.id) "Close edit"
                                    else "Edit dates & notes",
                                )
                            }
                        }
                    }
                    if (editingOrderId == order.id) {
                        Spacer(Modifier.height(12.dp))
                        DesktopPurchaseOrderEditForm(
                            state = state,
                            order = order,
                            onSaved = {
                                editingOrderId = null
                                actionSuccess = "Order ${order.poNumber} updated; " +
                                    "dates and notes refreshed."
                            },
                            onCancel = { editingOrderId = null },
                        )
                    }
                }
                }
            }
        }
}

/**
 * Inline correction form for a purchase order's dates and notes. Final orders
 * are editable only for the owner or an active purchasing edit grant.
 */
@Composable
private fun DesktopPurchaseOrderEditForm(
    state: DesktopAppState,
    order: com.whitelight.bakery.shared.PurchaseOrder,
    onSaved: () -> Unit,
    onCancel: () -> Unit,
) {
    var editOrderDate by remember(order.id) { mutableStateOf(order.orderDate) }
    var editExpectedDate by remember(order.id) { mutableStateOf(order.expectedDate ?: "") }
    var editNotes by remember(order.id) { mutableStateOf(order.notes ?: "") }
    var editError by remember(order.id) { mutableStateOf<String?>(null) }

    Column(modifier = Modifier.fillMaxWidth()) {
        Text("Edit ${order.poNumber}", style = MaterialTheme.typography.titleSmall, color = DesktopPrimary)
        Spacer(Modifier.height(8.dp))
        DesktopDatePickerField(
            value = editOrderDate,
            onValueChange = { editOrderDate = it },
            label = "Order date",
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        DesktopDatePickerField(
            value = editExpectedDate,
            onValueChange = { editExpectedDate = it },
            label = "Expected date (optional)",
            modifier = Modifier.fillMaxWidth(),
            allowClear = true,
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
        DesktopBakeryButton(
            onClick = {
                if (editOrderDate.length != 10) {
                    editError = "Choose a valid order date."
                } else {
                    state.updatePurchaseOrderDetails(
                        purchaseOrderId = order.id,
                        orderDate = editOrderDate,
                        expectedDate = editExpectedDate.takeIf { it.length == 10 },
                        notes = editNotes.takeIf { it.isNotBlank() },
                    ) { error ->
                        editError = error
                        if (error == null) onSaved()
                    }
                }
            },
            enabled = !state.isSaving,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (state.isSaving) "Saving..." else "Update order") }
        TextButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) { Text("Cancel") }
    }
}

/**
 * Inline correction form for one purchase-order line's whole physical quantity
 * and unit price. The item, status and identity stay locked; only the quantity
 * and price are editable. Saving posts to public.edit_purchase_order_line which
 * reconciles receipts, supplier balances, stock and the ledger.
 */
@Composable
private fun DesktopPurchaseOrderLineEditForm(
    state: DesktopAppState,
    line: com.whitelight.bakery.shared.PurchaseOrderItem,
    item: com.whitelight.bakery.shared.Item,
    onSaved: () -> Unit,
    onCancel: () -> Unit,
) {
    val spec = packagingSpecFor(item)
    val initialPhysicalQty = if (spec.unitsPerPack > 0.0) {
        line.quantityOrdered / spec.unitsPerPack
    } else {
        line.quantityOrdered
    }
    val initialPhysicalPrice = spec.unitsPerPack * line.unitCost
    var quantityText by remember(line.id) { mutableStateOf(formatWholeQuantity(initialPhysicalQty)) }
    var priceText by remember(line.id) { mutableStateOf(formatWholeQuantity(initialPhysicalPrice)) }
    var editError by remember(line.id) { mutableStateOf<String?>(null) }

    Column(modifier = Modifier.fillMaxWidth()) {
        Text("Edit ${item.name}", style = MaterialTheme.typography.titleSmall, color = DesktopPrimary)
        Spacer(Modifier.height(8.dp))
        Text(
            "Physical unit: ${spec.packSizeLabel}  ·  ${spec.unitPriceLabel}",
            style = MaterialTheme.typography.bodySmall,
            color = DesktopPrimary,
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = quantityText,
            onValueChange = { input ->
                // Whole physical units only: digits, no decimal point.
                if (input.all { it.isDigit() }) quantityText = input
            },
            label = { Text("Quantity (whole ${spec.packSizeLabel} units)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = priceText,
            onValueChange = { priceText = it },
            label = { Text(spec.unitPriceLabel) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        DesktopErrorCard(editError, onDismiss = { editError = null })
        DesktopBakeryButton(
            onClick = {
                val physicalCount = quantityText.toDoubleOrNull()
                val physicalPrice = priceText.toDoubleOrNull()
                when {
                    physicalCount == null || physicalCount <= 0.0 ||
                        physicalCount != floor(physicalCount) ->
                        editError = "Enter a whole positive number of physical units."
                    physicalPrice == null || physicalPrice <= 0.0 ->
                        editError = "Enter a positive unit price."
                    else -> {
                        val baseQty = packagingBaseQuantity(spec, physicalCount)
                        val baseCost = packagingBaseUnitCost(spec, physicalPrice)
                        state.updatePurchaseOrderLine(
                            purchaseOrderItemId = line.id,
                            quantityOrdered = baseQty,
                            unitCost = baseCost,
                            reason = "Line quantity/unit price corrected",
                        ) { error ->
                            editError = error
                            if (error == null) onSaved()
                        }
                    }
                }
            },
            enabled = !state.isSaving,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (state.isSaving) "Saving..." else "Save line correction") }
        TextButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) { Text("Cancel") }
    }
}
