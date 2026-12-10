package com.whitelight.bakery.desktop

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.whitelight.bakery.shared.BakeryRole
import com.whitelight.bakery.shared.RecordEditGrant
import com.whitelight.bakery.shared.stockBalanceText
import com.whitelight.bakery.shared.stockItemName
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private val DESKTOP_STAFF_ROLES = listOf(
    BakeryRole.FACTORY_MANAGER,
    BakeryRole.PRODUCTION_SUPERVISOR,
    BakeryRole.STORE_KEEPER,
    BakeryRole.SALES_DELIVERY_OFFICER,
    BakeryRole.ACCOUNTS_PAYROLL_OFFICER,
)

private val DESKTOP_RECORD_TYPES = listOf(
    "recipe" to "Recipes",
    "customer" to "Customers",
    "supplier" to "Suppliers",
)

private val DESKTOP_CORRECTION_TYPES = listOf(
    "sales_payment" to "Sales payment",
    "supplier_payment" to "Supplier payment",
    "sales_order" to "Sales order",
    "purchase_order" to "Purchase order",
)

private fun desktopRoleLabel(role: BakeryRole?): String = when (role) {
    BakeryRole.OWNER -> "Owner"
    BakeryRole.FACTORY_MANAGER -> "Factory Manager"
    BakeryRole.PRODUCTION_SUPERVISOR -> "Production Supervisor"
    BakeryRole.STORE_KEEPER -> "Store Keeper"
    BakeryRole.SALES_DELIVERY_OFFICER -> "Sales/Delivery Officer"
    BakeryRole.ACCOUNTS_PAYROLL_OFFICER -> "Accounts/Payroll Officer"
    null -> "All staff"
}

private fun desktopRecordTypeLabel(value: String): String =
    DESKTOP_RECORD_TYPES.firstOrNull { it.first == value }?.second ?: value

/** Owner-only desktop controls for resets, edit grants and audited corrections. */
@Composable
fun DesktopOwnerControlsScreen(state: DesktopAppState) {
    var success by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    var resetFactoryId by remember {
        mutableStateOf(state.selectedFactoryId ?: state.factories.firstOrNull()?.id)
    }
    val resetWarehouses = state.warehouses.filter { it.factoryId == resetFactoryId }
    var resetWarehouseId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(resetFactoryId) {
        if (resetWarehouses.none { it.id == resetWarehouseId }) {
            resetWarehouseId = resetWarehouses.firstOrNull()?.id
        }
    }
    val resetItems = state.items.filter { it.isActive }.sortedBy { it.code }
    val selectedItems = remember { mutableStateListOf<String>() }
    var resetReason by remember { mutableStateOf("") }
    var resetConfirmed by remember { mutableStateOf(false) }

    var grantFactoryId by remember { mutableStateOf(state.selectedFactoryId ?: "") }
    var grantTarget by remember { mutableStateOf("role") }
    var grantRole by remember { mutableStateOf(BakeryRole.FACTORY_MANAGER) }
    var grantUserId by remember { mutableStateOf<String?>(null) }
    var grantRecordType by remember { mutableStateOf("recipe") }
    var grantAllowOnce by remember { mutableStateOf(true) }
    var grantExpiryHours by remember { mutableStateOf("24") }
    var grantNotes by remember { mutableStateOf("") }

    var correctionType by remember { mutableStateOf("sales_payment") }
    var correctionId by remember { mutableStateOf<String?>(null) }
    var correctionDate by remember { mutableStateOf(desktopTodayIsoDate()) }
    var correctionExpectedDate by remember { mutableStateOf("") }
    var correctionAmount by remember { mutableStateOf("") }
    var correctionMethod by remember { mutableStateOf("bank_transfer") }
    var correctionReference by remember { mutableStateOf("") }
    var correctionNotes by remember { mutableStateOf("") }

    fun runOwnerAction(block: ((String?) -> Unit) -> Unit) {
        success = null
        error = null
        block { message ->
            if (message == null) success = "Saved. The change is in the audit history."
            else error = message
        }
    }

    BakeryLazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            DesktopPageHeader(
                eyebrow = "Owner controls",
                title = "Selective resets and edit access",
                subtitle = "Staff cannot edit submitted records unless you grant temporary access. " +
                    "A one-time grant re-locks automatically after the permitted edit is saved.",
            )
            DesktopSuccessCard(success, onDismiss = { success = null })
            if (success != null) Spacer(Modifier.height(8.dp))
            DesktopErrorCard(error, onDismiss = { error = null })
            if (error != null) Spacer(Modifier.height(8.dp))
        }

        item {
            DesktopSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(18.dp)) {
                    DesktopSectionTitle("Selective stock reset")
                    Text(
                        "Set only the selected items to zero in one warehouse. Each reset posts an " +
                            "auditable adjustment movement; no other stock is touched.",
                        style = MaterialTheme.typography.bodySmall,
                        color = DesktopMuted,
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        DesktopPickerMenu(
                            "Factory",
                            state.factories.map { it.id to "${it.code} - ${it.name}" },
                            resetFactoryId,
                            modifier = Modifier.weight(1f),
                        ) { resetFactoryId = it }
                        DesktopPickerMenu(
                            "Warehouse",
                            resetWarehouses.map { it.id to "${it.code} - ${it.name}" },
                            resetWarehouseId,
                            modifier = Modifier.weight(1f),
                        ) { resetWarehouseId = it }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Items to reset (${selectedItems.size} selected)",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f),
                            color = DesktopPrimary,
                        )
                        TextButton(onClick = {
                            if (selectedItems.size == resetItems.size) selectedItems.clear()
                            else {
                                selectedItems.clear()
                                selectedItems.addAll(resetItems.map { it.id })
                            }
                        }) { Text(if (selectedItems.size == resetItems.size) "Clear all" else "Select all") }
                    }
                    resetItems.forEach { item ->
                        val balance = state.balances.firstOrNull {
                            it.factoryId == resetFactoryId &&
                                it.warehouseId == resetWarehouseId &&
                                it.itemId == item.id
                        }?.quantity ?: 0.0
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (item.id in selectedItems) selectedItems.remove(item.id)
                                    else selectedItems.add(item.id)
                                }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = item.id in selectedItems,
                                onCheckedChange = { checked ->
                                    if (checked) {
                                        if (item.id !in selectedItems) selectedItems.add(item.id)
                                    } else {
                                        selectedItems.remove(item.id)
                                    }
                                },
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(stockItemName(item), style = MaterialTheme.typography.bodyMedium, color = DesktopPrimary)
                                Text(
                                    "Current: ${stockBalanceText(item, balance)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = DesktopMuted,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = resetReason,
                        onValueChange = { resetReason = it },
                        label = { Text("Reason for audit history (recommended)") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { resetConfirmed = !resetConfirmed },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = resetConfirmed, onCheckedChange = { resetConfirmed = it })
                        Text(
                            "I understand this permanently sets the selected balances to 0.",
                            style = MaterialTheme.typography.bodySmall,
                            color = DesktopPrimary,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = {
                            val factoryId = resetFactoryId
                            val warehouseId = resetWarehouseId
                            if (factoryId == null || warehouseId == null) {
                                error = "Choose a factory and warehouse first."
                            } else if (selectedItems.isEmpty()) {
                                error = "Select at least one item to reset."
                            } else if (!resetConfirmed) {
                                error = "Tick the confirmation box before resetting stock."
                            } else {
                                runOwnerAction { done ->
                                    state.resetItemStock(
                                        factoryId = factoryId,
                                        warehouseId = warehouseId,
                                        itemIds = selectedItems.toList(),
                                        reason = resetReason.takeIf { it.isNotBlank() },
                                    ) { message ->
                                        if (message == null) {
                                            selectedItems.clear()
                                            resetConfirmed = false
                                            resetReason = ""
                                        }
                                        done(message)
                                    }
                                }
                            }
                        },
                        enabled = !state.isSaving,
                    ) { Text(if (state.isSaving) "Resetting..." else "Reset selected items to 0") }
                }
            }
        }

        item {
            DesktopSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(18.dp)) {
                    DesktopSectionTitle("Temporary edit permissions")
                    Text(
                        "Grant a role or one user permission to correct a record type. One-time grants " +
                            "are consumed automatically after the next permitted save.",
                        style = MaterialTheme.typography.bodySmall,
                        color = DesktopMuted,
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        DesktopPickerMenu(
                            "Factory scope",
                            listOf("" to "All factories") +
                                state.factories.map { it.id to "${it.code} - ${it.name}" },
                            grantFactoryId,
                            modifier = Modifier.weight(1f),
                        ) { grantFactoryId = it }
                        DesktopPickerMenu(
                            "Permission target",
                            listOf("role" to "A staff role", "user" to "One specific user"),
                            grantTarget,
                            modifier = Modifier.weight(1f),
                        ) { grantTarget = it }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (grantTarget == "role") {
                            DesktopPickerMenu(
                                "Staff role",
                                DESKTOP_STAFF_ROLES.map { it.name to desktopRoleLabel(it) },
                                grantRole.name,
                                modifier = Modifier.weight(1f),
                            ) { id ->
                                DESKTOP_STAFF_ROLES.firstOrNull { it.name == id }?.let { grantRole = it }
                            }
                        } else {
                            val users = state.manageableProfiles.filter { it.role != BakeryRole.OWNER }
                            DesktopPickerMenu(
                                "User",
                                users.map {
                                    it.id to "${it.fullName ?: it.email ?: it.id.take(8)} - ${desktopRoleLabel(it.role)}"
                                },
                                grantUserId,
                                modifier = Modifier.weight(1f),
                            ) { grantUserId = it }
                        }
                        DesktopPickerMenu(
                            "Record type",
                            DESKTOP_RECORD_TYPES,
                            grantRecordType,
                            modifier = Modifier.weight(1f),
                        ) { grantRecordType = it }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = grantAllowOnce, onCheckedChange = { grantAllowOnce = it })
                        Text(
                            "One-time grant (re-lock after the next save)",
                            style = MaterialTheme.typography.bodySmall,
                            color = DesktopPrimary,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(
                            value = grantExpiryHours,
                            onValueChange = { grantExpiryHours = it },
                            label = { Text("Expires after hours (blank = no expiry)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = grantNotes,
                            onValueChange = { grantNotes = it },
                            label = { Text("Reason / note (optional)") },
                            modifier = Modifier.weight(2f),
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = {
                            if (grantTarget == "user" && grantUserId == null) {
                                error = "Choose a user for this permission."
                            } else {
                                val hours = grantExpiryHours.toDoubleOrNull()
                                val expiresAt = hours?.takeIf { it > 0 }?.let { value ->
                                    val formatter = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
                                    formatter.timeZone = TimeZone.getTimeZone("UTC")
                                    formatter.format(Date(System.currentTimeMillis() + (value * 3600_000).toLong()))
                                }
                                runOwnerAction { done ->
                                    state.grantEditPermission(
                                        factoryId = grantFactoryId.takeIf { it.isNotBlank() },
                                        role = if (grantTarget == "role") grantRole else null,
                                        userId = if (grantTarget == "user") grantUserId else null,
                                        recordType = grantRecordType,
                                        allowOnce = grantAllowOnce,
                                        expiresAt = expiresAt,
                                        notes = grantNotes.takeIf { it.isNotBlank() },
                                    ) { message ->
                                        if (message == null) grantNotes = ""
                                        done(message)
                                    }
                                }
                            }
                        },
                        enabled = !state.isSaving,
                    ) { Text(if (state.isSaving) "Granting..." else "Grant edit permission") }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "Active and recent grants (${state.recordEditGrants.size})",
                        style = MaterialTheme.typography.titleSmall,
                        color = DesktopPrimary,
                    )
                }
            }
        }

        if (state.recordEditGrants.isEmpty()) {
            item { DesktopEmptyState("No edit permissions have been issued yet.") }
        } else {
            items(state.recordEditGrants, key = { it.id }) { grant ->
                DesktopGrantRow(grant, state) {
                    runOwnerAction { done -> state.revokeEditPermission(grant.id, done) }
                }
            }
        }

        item {
            DesktopSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(18.dp)) {
                    DesktopSectionTitle("Owner correction")
                    Text(
                        "Correct a submitted payment or order date. Every correction is audited.",
                        style = MaterialTheme.typography.bodySmall,
                        color = DesktopMuted,
                    )
                    Spacer(Modifier.height(10.dp))
                    DesktopPickerMenu(
                        "Record type",
                        DESKTOP_CORRECTION_TYPES,
                        correctionType,
                        modifier = Modifier.width(320.dp),
                    ) {
                        correctionType = it
                        correctionId = null
                        correctionAmount = ""
                        correctionReference = ""
                        correctionNotes = ""
                    }
                    Spacer(Modifier.height(10.dp))
                    val correctionOptions = when (correctionType) {
                        "sales_payment" -> state.salesPayments.map { payment ->
                            payment.id to "${payment.paymentNumber} - " +
                                "${state.customers.firstOrNull { c -> c.id == payment.customerId }?.name ?: "Customer"} - " +
                                money(payment.amount)
                        }
                        "supplier_payment" -> state.supplierPayments.map { payment ->
                            payment.id to "${payment.paymentNumber} - " +
                                "${state.suppliers.firstOrNull { s -> s.id == payment.supplierId }?.name ?: "Supplier"} - " +
                                money(payment.amount)
                        }
                        "sales_order" -> state.salesOrders.map { order ->
                            order.id to "${order.soNumber} - ${order.status} - ${order.orderDate}"
                        }
                        else -> state.purchaseOrders.map { order ->
                            order.id to "${order.poNumber} - ${order.status} - ${order.orderDate}"
                        }
                    }
                    DesktopPickerMenu(
                        "Record",
                        correctionOptions,
                        correctionId,
                        modifier = Modifier.fillMaxWidth(),
                    ) { id ->
                        correctionId = id
                        when (correctionType) {
                            "sales_payment" -> state.salesPayments.firstOrNull { it.id == id }?.let {
                                correctionDate = it.paymentDate
                                correctionAmount = it.amount.toString()
                                correctionMethod = it.method
                                correctionReference = it.reference.orEmpty()
                                correctionNotes = it.notes.orEmpty()
                            }
                            "supplier_payment" -> state.supplierPayments.firstOrNull { it.id == id }?.let {
                                correctionDate = it.paymentDate
                                correctionAmount = it.amount.toString()
                                correctionMethod = it.method
                                correctionReference = it.reference.orEmpty()
                                correctionNotes = it.notes.orEmpty()
                            }
                            "sales_order" -> state.salesOrders.firstOrNull { it.id == id }?.let {
                                correctionDate = it.orderDate
                                correctionNotes = it.notes.orEmpty()
                            }
                            else -> state.purchaseOrders.firstOrNull { it.id == id }?.let {
                                correctionDate = it.orderDate
                                correctionExpectedDate = it.expectedDate.orEmpty()
                                correctionNotes = it.notes.orEmpty()
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        DesktopDatePickerField(
                            value = correctionDate,
                            onValueChange = { correctionDate = it },
                            label = "Record date",
                            modifier = Modifier.weight(1f),
                        )
                        if (correctionType == "purchase_order") {
                            DesktopDatePickerField(
                                value = correctionExpectedDate,
                                onValueChange = { correctionExpectedDate = it },
                                label = "Expected date",
                                modifier = Modifier.weight(1f),
                                allowClear = true,
                            )
                        }
                    }
                    if (correctionType == "sales_payment" || correctionType == "supplier_payment") {
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedTextField(
                                value = correctionAmount,
                                onValueChange = { correctionAmount = it },
                                label = { Text("Amount") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            val methods = if (correctionType == "sales_payment") {
                                listOf("cash", "bank_transfer", "cheque", "pos", "other")
                            } else {
                                listOf("cash", "bank_transfer", "cheque", "other")
                            }
                            DesktopPickerMenu(
                                "Method",
                                methods.map { it to it.replace('_', ' ') },
                                correctionMethod,
                                modifier = Modifier.weight(1f),
                            ) { correctionMethod = it }
                            OutlinedTextField(
                                value = correctionReference,
                                onValueChange = { correctionReference = it },
                                label = { Text("Reference (optional)") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = correctionNotes,
                        onValueChange = { correctionNotes = it },
                        label = { Text("Notes (optional)") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = {
                            val id = correctionId
                            if (id == null) {
                                error = "Choose a record to correct."
                            } else if (correctionType.endsWith("payment")) {
                                val amount = correctionAmount.toDoubleOrNull()
                                if (amount == null || amount <= 0) {
                                    error = "Enter a payment amount greater than zero."
                                } else {
                                    runOwnerAction { done ->
                                        if (correctionType == "sales_payment") {
                                            state.ownerUpdateSalesPayment(
                                                paymentId = id,
                                                paymentDate = correctionDate,
                                                amount = amount,
                                                method = correctionMethod,
                                                reference = correctionReference.takeIf { it.isNotBlank() },
                                                notes = correctionNotes.takeIf { it.isNotBlank() },
                                                onComplete = done,
                                            )
                                        } else {
                                            state.ownerUpdateSupplierPayment(
                                                paymentId = id,
                                                paymentDate = correctionDate,
                                                amount = amount,
                                                method = correctionMethod,
                                                reference = correctionReference.takeIf { it.isNotBlank() },
                                                notes = correctionNotes.takeIf { it.isNotBlank() },
                                                onComplete = done,
                                            )
                                        }
                                    }
                                }
                            } else {
                                runOwnerAction { done ->
                                    if (correctionType == "sales_order") {
                                        state.ownerUpdateSalesOrder(
                                            salesOrderId = id,
                                            orderDate = correctionDate,
                                            notes = correctionNotes.takeIf { it.isNotBlank() },
                                            onComplete = done,
                                        )
                                    } else {
                                        state.ownerUpdatePurchaseOrder(
                                            purchaseOrderId = id,
                                            orderDate = correctionDate,
                                            expectedDate = correctionExpectedDate.takeIf { it.isNotBlank() },
                                            notes = correctionNotes.takeIf { it.isNotBlank() },
                                            onComplete = done,
                                        )
                                    }
                                }
                            }
                        },
                        enabled = !state.isSaving,
                    ) { Text(if (state.isSaving) "Saving..." else "Save owner correction") }
                }
            }
        }
    }
}

@Composable
private fun DesktopGrantRow(
    grant: RecordEditGrant,
    state: DesktopAppState,
    onRevoke: () -> Unit,
) {
    val userName = grant.userId?.let { id ->
        state.manageableProfiles.firstOrNull { it.id == id }?.fullName
            ?: state.manageableProfiles.firstOrNull { it.id == id }?.email
    }
    val target = userName ?: desktopRoleLabel(grant.role)
    val factory = grant.factoryId?.let { id ->
        state.factories.firstOrNull { it.id == id }?.code
    } ?: "All factories"
    DesktopSurfaceCard(
        modifier = Modifier.fillMaxWidth(),
        colors = androidx.compose.material3.CardDefaults.cardColors(
            containerColor = DesktopHighlight,
            contentColor = DesktopPrimary,
        ),
    ) {
        Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "${desktopRecordTypeLabel(grant.recordType)} for $target",
                    style = MaterialTheme.typography.bodyMedium,
                    color = DesktopPrimary,
                )
                Text(
                    "$factory  |  " +
                        (if (grant.allowOnce) "one-time" else "until revoked") +
                        (grant.expiresAt?.let { "  |  expires ${it.take(16).replace('T', ' ')}" } ?: "") +
                        (if (!grant.isActive || grant.consumedAt != null) "  |  locked" else "  |  active"),
                    style = MaterialTheme.typography.bodySmall,
                    color = DesktopMuted,
                )
                grant.notes?.takeIf { it.isNotBlank() }?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = DesktopPrimary)
                }
            }
            if (grant.isActive && grant.consumedAt == null) {
                TextButton(onClick = onRevoke) { Text("Revoke") }
            } else {
                Text("Locked", style = MaterialTheme.typography.labelSmall, color = DesktopMuted)
            }
        }
    }
}
