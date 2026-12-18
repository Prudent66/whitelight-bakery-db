package com.whitelight.bakery.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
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
import kotlin.math.floor
import com.whitelight.bakery.shared.BakeryRole
import com.whitelight.bakery.shared.OwnerCorrectionRecord
import com.whitelight.bakery.shared.PurchaseOrderLineCorrectionInput
import com.whitelight.bakery.shared.RecordEditGrant
import com.whitelight.bakery.shared.buildOwnerCorrectionRecords
import com.whitelight.bakery.shared.formatWholeQuantity
import com.whitelight.bakery.shared.isExpired
import com.whitelight.bakery.shared.isRevoked
import com.whitelight.bakery.shared.statusLabel
import com.whitelight.bakery.shared.packagingBaseQuantity
import com.whitelight.bakery.shared.packagingBaseUnitCost
import com.whitelight.bakery.shared.packagingSpecFor
import com.whitelight.bakery.shared.paymentOverpaymentError
import com.whitelight.bakery.shared.stockBalanceText
import com.whitelight.bakery.shared.stockItemName
import com.whitelight.bakery.state.BakeryAppState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private val STAFF_ROLES = listOf(
    BakeryRole.FACTORY_MANAGER,
    BakeryRole.PRODUCTION_SUPERVISOR,
    BakeryRole.STORE_KEEPER,
    BakeryRole.SALES_DELIVERY_OFFICER,
    BakeryRole.ACCOUNTS_PAYROLL_OFFICER,
)

private val RECORD_TYPES = listOf(
    "recipe" to "Recipes",
    "customer" to "Customers",
    "supplier" to "Suppliers",
    "purchasing" to "Purchasing (orders & receipts)",
)

private val CORRECTION_TYPES = listOf(
    "sales_payment" to "Sales payment",
    "supplier_payment" to "Supplier payment",
    "sales_order" to "Sales order",
    "purchase_order" to "Purchase order",
)

private fun roleLabel(role: BakeryRole?): String = when (role) {
    BakeryRole.OWNER -> "Owner"
    BakeryRole.FACTORY_MANAGER -> "Factory Manager"
    BakeryRole.PRODUCTION_SUPERVISOR -> "Production Supervisor"
    BakeryRole.STORE_KEEPER -> "Store Keeper"
    BakeryRole.SALES_DELIVERY_OFFICER -> "Sales/Delivery Officer"
    BakeryRole.ACCOUNTS_PAYROLL_OFFICER -> "Accounts/Payroll Officer"
    null -> "All staff"
}

private fun recordTypeLabel(value: String): String =
    RECORD_TYPES.firstOrNull { it.first == value }?.second ?: value

private fun correctionTypeLabel(value: String): String =
    CORRECTION_TYPES.firstOrNull { it.first == value }?.second ?: value

/**
 * Owner-only controls: selective stock reset, temporary edit grants for staff,
 * and direct corrections for records that are normally append-only.
 */
@Composable
fun OwnerControlsScreen(state: BakeryAppState) {
    var success by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    // ---- Selective stock reset -------------------------------------------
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

    // ---- Temporary edit grants -------------------------------------------
    var grantFactoryId by remember { mutableStateOf(state.selectedFactoryId ?: "") }
    var grantTarget by remember { mutableStateOf("role") }
    var grantRole by remember { mutableStateOf(BakeryRole.FACTORY_MANAGER) }
    var grantUserId by remember { mutableStateOf<String?>(null) }
    var grantRecordType by remember { mutableStateOf("recipe") }
    var grantAllowOnce by remember { mutableStateOf(true) }
    var grantExpiryMinutes by remember { mutableStateOf("30") }
    var grantNotes by remember { mutableStateOf("") }

    // ---- Direct corrections ----------------------------------------------
    var correctionType by remember { mutableStateOf("sales_payment") }
    var correctionId by remember { mutableStateOf<String?>(null) }
    var correctionFilterDate by remember { mutableStateOf("") }
    var correctionDate by remember { mutableStateOf(todayIsoDate()) }
    var correctionExpectedDate by remember { mutableStateOf("") }
    var correctionAmount by remember { mutableStateOf("") }
    var correctionMethod by remember { mutableStateOf("bank_transfer") }
    var correctionReference by remember { mutableStateOf("") }
    var correctionNotes by remember { mutableStateOf("") }
    var correctionLineQuantities by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var correctionLinePrices by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var correctionSuccess by remember { mutableStateOf<String?>(null) }
    var correctionError by remember { mutableStateOf<String?>(null) }

    fun runOwnerAction(block: ((String?) -> Unit) -> Unit) {
        success = null
        error = null
        block { message ->
            if (message == null) success = "Saved. The change is in the audit history."
            else error = message
        }
    }

    val correctionRecords = remember(
        correctionType,
        state.items,
        state.factories,
        state.warehouses,
        state.suppliers,
        state.customers,
        state.purchaseOrders,
        state.purchaseOrderItems,
        state.goodsReceipts,
        state.salesOrders,
        state.salesOrderItems,
        state.deliveries,
        state.supplierPayments,
        state.salesPayments,
    ) {
        buildOwnerCorrectionRecords(
            recordType = correctionType,
            items = state.items,
            factories = state.factories,
            warehouses = state.warehouses,
            suppliers = state.suppliers,
            customers = state.customers,
            purchaseOrders = state.purchaseOrders,
            purchaseOrderItems = state.purchaseOrderItems,
            goodsReceipts = state.goodsReceipts,
            salesOrders = state.salesOrders,
            salesOrderItems = state.salesOrderItems,
            deliveries = state.deliveries,
            supplierPayments = state.supplierPayments,
            salesPayments = state.salesPayments,
        )
    }

    val correctionPaymentRemaining = when (correctionType) {
        "sales_payment" -> state.salesPayments.firstOrNull { it.id == correctionId }?.let { payment ->
            state.customerBalances.firstOrNull { it.customerId == payment.customerId }?.let { balance ->
                balance.deliveredTotal - balance.paidTotal + payment.amount
            }
        }
        "supplier_payment" -> state.supplierPayments.firstOrNull { it.id == correctionId }?.let { payment ->
            state.supplierBalances.firstOrNull { it.supplierId == payment.supplierId }?.let { balance ->
                balance.totalValue - balance.paidTotal + payment.amount
            }
        }
        else -> null
    }
    val correctionOverpaymentWarning = if (correctionPaymentRemaining != null) {
        paymentOverpaymentError(correctionAmount.toDoubleOrNull() ?: 0.0, correctionPaymentRemaining)
    } else {
        null
    }

    fun selectCorrection(id: String) {
        correctionId = id
        correctionSuccess = null
        correctionError = null
        correctionLineQuantities = emptyMap()
        correctionLinePrices = emptyMap()
        correctionRecords.firstOrNull { it.id == id }?.let { correctionFilterDate = it.recordDate }
        when (correctionType) {
            "sales_payment" -> state.salesPayments.firstOrNull { it.id == id }?.let {
                correctionDate = it.paymentDate
                correctionAmount = it.amount.toString()
                correctionMethod = it.method
                correctionReference = it.referenceCode ?: it.reference.orEmpty()
                correctionNotes = it.notes.orEmpty()
            }
            "supplier_payment" -> state.supplierPayments.firstOrNull { it.id == id }?.let {
                correctionDate = it.paymentDate
                correctionAmount = it.amount.toString()
                correctionMethod = it.method
                correctionReference = it.referenceCode ?: it.reference.orEmpty()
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

    BakeryLazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            PageHeader(
                eyebrow = "Owner controls",
                title = "Selective resets and edit access",
                subtitle = "Staff cannot edit submitted records unless you grant temporary access. " +
                    "A one-time grant re-locks automatically after the permitted edit is saved. " +
                    "Owner corrections below work without a staff grant.",
            )
            SuccessBanner(success, onDismiss = { success = null })
            ErrorBanner(error, onDismiss = { error = null })
        }

        item {
            SurfaceCard(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    SectionTitle("Selective stock reset")
                    Text(
                        text = "Set only the selected items to zero in one warehouse. " +
                            "Each reset posts an auditable adjustment movement; no other stock is touched.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    PickerMenu(
                        label = "Factory",
                        options = state.factories.map { it.id to "${it.code} - ${it.name}" },
                        selectedId = resetFactoryId,
                        onSelect = { resetFactoryId = it },
                    )
                    Spacer(Modifier.height(8.dp))
                    PickerMenu(
                        label = "Warehouse",
                        options = resetWarehouses.map { it.id to "${it.code} - ${it.name}" },
                        selectedId = resetWarehouseId,
                        onSelect = { resetWarehouseId = it },
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Items to reset (${selectedItems.size} selected)",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = {
                            if (selectedItems.size == resetItems.size) selectedItems.clear()
                            else {
                                selectedItems.clear()
                                selectedItems.addAll(resetItems.map { it.id })
                            }
                        }) {
                            Text(if (selectedItems.size == resetItems.size) "Clear all" else "Select all")
                        }
                    }
                    Spacer(Modifier.height(8.dp))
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
                                Text(stockItemName(item), style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    text = "Current: ${stockBalanceText(item, balance)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { resetConfirmed = !resetConfirmed },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = resetConfirmed,
                            onCheckedChange = { resetConfirmed = it },
                        )
                        Text(
                            text = "I understand this permanently sets the selected balances to 0.",
                            style = MaterialTheme.typography.bodySmall,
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
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (state.isSaving) "Resetting..." else "Reset selected items to 0")
                    }
                }
            }
        }

        item {
            SurfaceCard(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    SectionTitle("Temporary edit permissions")
                    Text(
                        text = "Grant a role or one user permission to correct a record type. " +
                            "One-time grants are consumed automatically after the next permitted save.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    PickerMenu(
                        label = "Factory scope",
                        options = listOf("" to "All factories") +
                            state.factories.map { it.id to "${it.code} - ${it.name}" },
                        selectedId = grantFactoryId,
                        onSelect = { grantFactoryId = it },
                    )
                    Spacer(Modifier.height(8.dp))
                    PickerMenu(
                        label = "Permission target",
                        options = listOf("role" to "A staff role", "user" to "One specific user"),
                        selectedId = grantTarget,
                        onSelect = { grantTarget = it },
                    )
                    Spacer(Modifier.height(8.dp))
                    if (grantTarget == "role") {
                        PickerMenu(
                            label = "Staff role",
                            options = STAFF_ROLES.map { it.name to roleLabel(it) },
                            selectedId = grantRole.name,
                            onSelect = { id ->
                                STAFF_ROLES.firstOrNull { it.name == id }?.let { grantRole = it }
                            },
                        )
                    } else {
                        val users = state.manageableProfiles.filter { it.role != BakeryRole.OWNER }
                        PickerMenu(
                            label = "User",
                            options = users.map {
                                it.id to "${it.fullName ?: it.email ?: it.id.take(8)} - ${roleLabel(it.role)}"
                            },
                            selectedId = grantUserId,
                            onSelect = { grantUserId = it },
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    PickerMenu(
                        label = "Record type",
                        options = RECORD_TYPES,
                        selectedId = grantRecordType,
                        onSelect = { grantRecordType = it },
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = grantAllowOnce,
                            onCheckedChange = { grantAllowOnce = it },
                        )
                        Text(
                            text = "One-time grant (re-lock after the next save)",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    OutlinedTextField(
                        value = grantExpiryMinutes,
                        onValueChange = { input ->
                            if (input.all { it.isDigit() }) grantExpiryMinutes = input
                        },
                        label = { Text("Expires after minutes (5-60)") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = grantNotes,
                        onValueChange = { grantNotes = it },
                        label = { Text("Reason / note (optional)") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = {
                            if (grantTarget == "user" && grantUserId == null) {
                                error = "Choose a user for this permission."
                            } else {
                                // Strict 5-60 minute window; blank defaults to 30 minutes.
                                val minutes = (grantExpiryMinutes.toIntOrNull() ?: 30).coerceIn(5, 60)
                                val expiresAt = run {
                                    val formatter = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
                                    formatter.timeZone = TimeZone.getTimeZone("UTC")
                                    formatter.format(Date(System.currentTimeMillis() + minutes * 60_000L))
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
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (state.isSaving) "Granting..." else "Grant edit permission")
                    }
                    Spacer(Modifier.height(8.dp))
                    val activeGrantCount = state.recordEditGrants.count {
                        it.isActive && it.consumedAt == null && !it.isRevoked() && !it.isExpired()
                    }
                    Text(
                        text = "Issued staff edit permissions (${state.recordEditGrants.size})",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        text = if (state.recordEditGrants.isEmpty()) {
                            "No staff or user edit permissions have been granted yet. This note covers staff edit grants only; owner corrections below are separate and still available."
                        } else {
                            "$activeGrantCount active of ${state.recordEditGrants.size} issued. These grants control staff editing only; they never block owner corrections."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        items(
            state.recordEditGrants.sortedWith(
                compareByDescending<RecordEditGrant> {
                    it.isActive && it.consumedAt == null && !it.isRevoked() && !it.isExpired()
                }.thenByDescending { it.grantedAt ?: "" },
            ),
            key = { it.id },
        ) { grant ->
            GrantRow(grant, state) {
                runOwnerAction { done -> state.revokeEditPermission(grant.id, done) }
            }
        }

        item {
            SurfaceCard(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    SectionTitle("Owner correction")
                    Text(
                        text = "Correct a submitted payment or order date. Every correction is audited and the Purchasing/Sales lists refresh immediately.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    PickerMenu(
                        label = "Record type",
                        options = CORRECTION_TYPES,
                        selectedId = correctionType,
                        onSelect = {
                            correctionType = it
                            correctionId = null
                            correctionFilterDate = ""
                            correctionDate = todayIsoDate()
                            correctionExpectedDate = ""
                            correctionAmount = ""
                            correctionMethod = "bank_transfer"
                            correctionReference = ""
                            correctionNotes = ""
                            correctionSuccess = null
                            correctionError = null
                        },
                    )
                    Spacer(Modifier.height(8.dp))
                    BakeryDatePickerField(
                        value = correctionFilterDate,
                        onValueChange = {
                            correctionFilterDate = it
                            correctionSuccess = null
                            correctionError = null
                        },
                        label = "Filter records by record date",
                        modifier = Modifier.fillMaxWidth(),
                        allowClear = true,
                    )
                    val matchingCorrections = if (correctionFilterDate.isBlank()) {
                        emptyList()
                    } else {
                        correctionRecords.filter { it.recordDate == correctionFilterDate }
                    }
                    if (correctionFilterDate.isBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Choose a record date above to list matching ${correctionTypeLabel(correctionType)} records, or pick any record from the dropdown below.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else if (matchingCorrections.isEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "No ${correctionTypeLabel(correctionType)} records matched $correctionFilterDate.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    } else {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "${matchingCorrections.size} matching ${correctionTypeLabel(correctionType)} record(s) on $correctionFilterDate",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Spacer(Modifier.height(6.dp))
                        matchingCorrections.forEach { record ->
                            CorrectionRecordCard(
                                record = record,
                                selected = record.id == correctionId,
                                onSelect = { selectCorrection(record.id) },
                            )
                            Spacer(Modifier.height(6.dp))
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    PickerMenu(
                        label = "Select record",
                        options = correctionRecords.map { it.id to it.dropdownLabel },
                        selectedId = correctionId,
                        onSelect = { selectCorrection(it) },
                    )
                    val selectedCorrection = correctionRecords.firstOrNull { it.id == correctionId }
                    if (selectedCorrection != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "Selected record (current values)",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Spacer(Modifier.height(6.dp))
                        CorrectionRecordCard(
                            record = selectedCorrection,
                            selected = true,
                            onSelect = { selectCorrection(selectedCorrection.id) },
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    BakeryDatePickerField(
                        value = correctionDate,
                        onValueChange = { correctionDate = it },
                        label = "New record date",
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (correctionType == "purchase_order") {
                        Spacer(Modifier.height(8.dp))
                        BakeryDatePickerField(
                            value = correctionExpectedDate,
                            onValueChange = { correctionExpectedDate = it },
                            label = "New expected date",
                            modifier = Modifier.fillMaxWidth(),
                            allowClear = true,
                        )
                        if (correctionId != null) {
                            val poLines = state.purchaseOrderItems
                                .filter { it.purchaseOrderId == correctionId }
                            if (poLines.isNotEmpty()) {
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = "Line quantities & unit prices (whole physical units)",
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                poLines.forEach { line ->
                                    val item = state.items.firstOrNull { it.id == line.itemId }
                                    val spec = item?.let { packagingSpecFor(it) }
                                    val defaultQty = if (spec != null && spec.unitsPerPack > 0.0) {
                                        line.quantityOrdered / spec.unitsPerPack
                                    } else {
                                        line.quantityOrdered
                                    }
                                    val defaultPrice = if (spec != null) {
                                        spec.unitsPerPack * line.unitCost
                                    } else {
                                        line.unitCost
                                    }
                                    val qtyValue = correctionLineQuantities[line.id]
                                        ?: formatWholeQuantity(defaultQty)
                                    val priceValue = correctionLinePrices[line.id]
                                        ?: formatWholeQuantity(defaultPrice)
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = item?.name ?: line.itemId,
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                    OutlinedTextField(
                                        value = qtyValue,
                                        onValueChange = { input ->
                                            if (input.all { it.isDigit() }) {
                                                correctionLineQuantities =
                                                    correctionLineQuantities + (line.id to input)
                                            }
                                        },
                                        label = { Text("Quantity (whole ${spec?.packSizeLabel ?: "units"})") },
                                        modifier = Modifier.fillMaxWidth(),
                                        singleLine = true,
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    OutlinedTextField(
                                        value = priceValue,
                                        onValueChange = { input ->
                                            correctionLinePrices =
                                                correctionLinePrices + (line.id to input)
                                        },
                                        label = { Text(spec?.unitPriceLabel ?: "Unit price") },
                                        modifier = Modifier.fillMaxWidth(),
                                        singleLine = true,
                                    )
                                }
                            }
                        }
                    }
                    if (correctionType == "sales_payment" || correctionType == "supplier_payment") {
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = correctionAmount,
                            onValueChange = { correctionAmount = it },
                            label = { Text("Amount") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                        )
                        Spacer(Modifier.height(8.dp))
                        val methods = if (correctionType == "sales_payment") {
                            listOf("cash", "bank_transfer", "cheque", "pos", "other")
                        } else {
                            listOf("cash", "bank_transfer", "cheque", "other")
                        }
                        PickerMenu(
                            label = "Method",
                            options = methods.map { it to it.replace('_', ' ') },
                            selectedId = correctionMethod,
                            onSelect = { correctionMethod = it },
                        )
                        Spacer(Modifier.height(8.dp))
                        val referenceText = correctionReference
                            .takeIf { it.isNotBlank() }
                            ?: "generated automatically when the payment was saved"
                        Text(
                            text = "Reference ID: $referenceText",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = correctionNotes,
                        onValueChange = { correctionNotes = it },
                        label = { Text("Notes (optional)") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (correctionSuccess != null) {
                        Spacer(Modifier.height(8.dp))
                        SuccessBanner(correctionSuccess, onDismiss = { correctionSuccess = null })
                    }
                    val displayedCorrectionError = correctionOverpaymentWarning ?: correctionError
                    if (displayedCorrectionError != null) {
                        Spacer(Modifier.height(8.dp))
                        ErrorBanner(
                            message = displayedCorrectionError,
                            onDismiss = if (correctionOverpaymentWarning == null) {
                                { correctionError = null }
                            } else {
                                null
                            },
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = {
                            correctionSuccess = null
                            correctionError = null
                            val id = correctionId
                            if (id == null) {
                                error = "Choose a record to correct."
                                correctionError = "Choose a record to correct."
                            } else {
                                val targetNumber = correctionRecords
                                    .firstOrNull { it.id == id }?.number ?: "record"
                                if (correctionType.endsWith("payment")) {
                                    val amount = correctionAmount.toDoubleOrNull()
                                    val overpayment = if (amount != null && correctionPaymentRemaining != null) {
                                        paymentOverpaymentError(amount, correctionPaymentRemaining)
                                    } else {
                                        null
                                    }
                                    if (amount == null || amount <= 0) {
                                        error = "Enter a payment amount greater than zero."
                                        correctionError = "Enter a payment amount greater than zero."
                                    } else if (overpayment != null) {
                                        error = overpayment
                                        correctionError = overpayment
                                    } else {
                                        runOwnerAction { done ->
                                            val finish: (String?) -> Unit = { message ->
                                                if (message == null) {
                                                    correctionFilterDate = correctionDate
                                                    correctionSuccess = "Owner correction saved for $targetNumber. The payment now shows $correctionDate and ${money(amount)}; records were refreshed."
                                                } else {
                                                    correctionError = message
                                                }
                                                done(message)
                                            }
                                            if (correctionType == "sales_payment") {
                                                state.ownerUpdateSalesPayment(
                                                    paymentId = id,
                                                    paymentDate = correctionDate,
                                                    amount = amount,
                                                    method = correctionMethod,
                                                    reference = null,
                                                    notes = correctionNotes.takeIf { it.isNotBlank() },
                                                    onComplete = finish,
                                                )
                                            } else {
                                                state.ownerUpdateSupplierPayment(
                                                    paymentId = id,
                                                    paymentDate = correctionDate,
                                                    amount = amount,
                                                    method = correctionMethod,
                                                    reference = null,
                                                    notes = correctionNotes.takeIf { it.isNotBlank() },
                                                    onComplete = finish,
                                                )
                                            }
                                        }
                                    }
                                } else {
                                    runOwnerAction { done ->
                                        val finish: (String?) -> Unit = { message ->
                                            if (message == null) {
                                                correctionFilterDate = correctionDate
                                                val updatedFields = if (
                                                    correctionType == "purchase_order" &&
                                                    correctionExpectedDate.isNotBlank()
                                                ) {
                                                    "order date $correctionDate and expected date $correctionExpectedDate"
                                                } else {
                                                    "date $correctionDate"
                                                }
                                                correctionSuccess = "Owner correction saved for $targetNumber. The ${correctionTypeLabel(correctionType).lowercase()} now shows $updatedFields; records were refreshed."
                                            } else {
                                                correctionError = message
                                            }
                                            done(message)
                                        }
                                        if (correctionType == "sales_order") {
                                            state.ownerUpdateSalesOrder(
                                                salesOrderId = id,
                                                orderDate = correctionDate,
                                                notes = correctionNotes.takeIf { it.isNotBlank() },
                                                onComplete = finish,
                                            )
                                        } else {
                                            var lineError: String? = null
                                            val poLines = state.purchaseOrderItems
                                                .filter { it.purchaseOrderId == id }
                                                .mapNotNull { line ->
                                                    val item = state.items.firstOrNull { it.id == line.itemId }
                                                    val spec = item?.let { packagingSpecFor(it) }
                                                    val defaultQty = if (spec != null && spec.unitsPerPack > 0.0) {
                                                        line.quantityOrdered / spec.unitsPerPack
                                                    } else {
                                                        line.quantityOrdered
                                                    }
                                                    val defaultPrice = if (spec != null) {
                                                        spec.unitsPerPack * line.unitCost
                                                    } else {
                                                        line.unitCost
                                                    }
                                                    val physicalCount = correctionLineQuantities[line.id]
                                                        ?.toDoubleOrNull() ?: defaultQty
                                                    val physicalPrice = correctionLinePrices[line.id]
                                                        ?.toDoubleOrNull() ?: defaultPrice
                                                    if (physicalCount <= 0.0 ||
                                                        physicalCount != floor(physicalCount) ||
                                                        physicalPrice <= 0.0
                                                    ) {
                                                        lineError = "Enter whole positive quantities and " +
                                                            "positive unit prices for every line."
                                                        null
                                                    } else {
                                                        PurchaseOrderLineCorrectionInput(
                                                            purchaseOrderItemId = line.id,
                                                            quantityOrdered = spec
                                                                ?.let { packagingBaseQuantity(it, physicalCount) }
                                                                ?: physicalCount,
                                                            unitCost = spec
                                                                ?.let { packagingBaseUnitCost(it, physicalPrice) }
                                                                ?: physicalPrice,
                                                        )
                                                    }
                                                }
                                            if (lineError != null) {
                                                correctionError = lineError
                                                error = lineError
                                            } else {
                                                state.ownerUpdatePurchaseOrder(
                                                    purchaseOrderId = id,
                                                    orderDate = correctionDate,
                                                    expectedDate = correctionExpectedDate.takeIf { it.isNotBlank() },
                                                    notes = correctionNotes.takeIf { it.isNotBlank() },
                                                    lines = poLines,
                                                    onComplete = finish,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        },
                        enabled = !state.isSaving && correctionOverpaymentWarning == null,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (state.isSaving) "Saving..." else "Save owner correction")
                    }
                }
            }
        }
    }
}

@Composable
private fun CorrectionRecordCard(
    record: OwnerCorrectionRecord,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    SurfaceCard(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onSelect),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            },
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = record.headline,
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (selected) "Selected" else "Select",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = record.detailsText,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun GrantRow(
    grant: RecordEditGrant,
    state: BakeryAppState,
    onRevoke: () -> Unit,
) {
    val userName = grant.userId?.let { id ->
        state.manageableProfiles.firstOrNull { it.id == id }?.fullName
            ?: state.manageableProfiles.firstOrNull { it.id == id }?.email
    }
    val target = userName ?: roleLabel(grant.role)
    val factory = grant.factoryId?.let { id ->
        state.factories.firstOrNull { it.id == id }?.code
    } ?: "All factories"
    SurfaceCard(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${recordTypeLabel(grant.recordType)} for $target",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = "$factory  |  " +
                        (if (grant.allowOnce) "one-time" else "until revoked") +
                        (grant.expiresAt?.let { "  |  expires ${it.take(16).replace('T', ' ')}" } ?: "") +
                        "  |  ${grant.statusLabel()}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                grant.notes?.takeIf { it.isNotBlank() }?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall)
                }
            }
            Spacer(Modifier.width(8.dp))
            if (grant.isActive && grant.consumedAt == null && !grant.isRevoked() && !grant.isExpired()) {
                TextButton(onClick = onRevoke) { Text("Revoke") }
            } else {
                Text(grant.statusLabel(), style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}
