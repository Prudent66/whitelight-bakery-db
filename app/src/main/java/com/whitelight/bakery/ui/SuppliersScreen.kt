package com.whitelight.bakery.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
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
import com.whitelight.bakery.shared.Supplier
import com.whitelight.bakery.state.BakeryAppState

/** Supplier directory with derived outstanding balances (no stored paid flag). */
@Composable
fun SuppliersScreen(state: BakeryAppState) {
    var showForm by remember { mutableStateOf(state.suppliers.isEmpty()) }
    var editingSupplierId by remember { mutableStateOf<String?>(null) }
    var actionError by remember { mutableStateOf<String?>(null) }
    var actionSuccess by remember { mutableStateOf<String?>(null) }
    BakeryLazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Column {
                if (state.canCreatePurchaseOrders) {
                    Button(onClick = { showForm = !showForm }) {
                        Text(if (showForm) "Hide supplier form" else "New supplier")
                    }
                }
                if (showForm && state.canCreatePurchaseOrders) {
                    Spacer(Modifier.height(8.dp))
                    SupplierEntryForm(
                        state = state,
                        onCreated = { showForm = false },
                        onCancel = { showForm = false },
                        embedded = false,
                    )
                }
                Spacer(Modifier.height(8.dp))
                SuccessBanner(actionSuccess, onDismiss = { actionSuccess = null })
                ErrorBanner(actionError, onDismiss = { actionError = null })
                Text(
                    text = "${state.suppliers.size} supplier(s) in view",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            }
        }
        if (state.suppliers.isEmpty()) {
            item {
                EmptyState("No suppliers yet for this factory. Use \"New supplier\" above to add one.")
            }
        } else {
            items(state.suppliers, key = { it.id }) { supplier ->
                val balance = state.supplierBalances.firstOrNull { it.supplierId == supplier.id }
                val editing = editingSupplierId == supplier.id
                SurfaceCard(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        // Two clean columns: flexible supplier details on the
                        // left, a right-aligned financial stack on the right.
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${supplier.code}  -  ${supplier.name}",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                supplier.contactPerson?.takeIf { it.isNotBlank() }?.let { person ->
                                    Text(
                                        text = person,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                supplier.address?.takeIf { it.isNotBlank() }?.let { address ->
                                    Text(
                                        text = address,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                supplier.phone?.takeIf { it.isNotBlank() }?.let { phone ->
                                    Text(
                                        text = "Phone: $phone",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                supplier.email?.takeIf { it.isNotBlank() }?.let { email ->
                                    Text(
                                        text = email,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Text(
                                    text = "Terms: ${supplier.paymentTermsDays} days" +
                                        if (supplier.isActive) "" else "  |  Inactive",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = "Total: ${money(balance?.totalValue ?: 0.0)}",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                Text(
                                    text = "Paid: ${money(balance?.paidTotal ?: 0.0)}",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                Text(
                                    text = "Received: ${money(balance?.receivedTotal ?: 0.0)}",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                Text(
                                    text = "Outstanding: ${money(balance?.outstanding ?: 0.0)}",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.secondary,
                                )
                                val credit = balance?.overpaid ?: 0.0
                                if (credit > 0.0) {
                                    Text(
                                        text = "Credit: ${money(credit)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.tertiary,
                                    )
                                }
                            }
                        }
                        if (state.canEditRecord("supplier")) {
                            TextButton(
                                onClick = {
                                    editingSupplierId = if (editing) null else supplier.id
                                },
                            ) {
                                Text(if (editing) "Close edit" else "Edit supplier")
                            }
                        }
                        if (editing) {
                            Spacer(Modifier.height(8.dp))
                            SupplierEntryForm(
                                state = state,
                                supplier = supplier,
                                onCreated = { errorId ->
                                    if (errorId != null) {
                                        actionSuccess = "Supplier ${supplier.code} updated; records were refreshed."
                                    }
                                    editingSupplierId = null
                                },
                                onCancel = { editingSupplierId = null },
                                embedded = true,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Shared supplier form used by the Suppliers tab and the Purchase Orders screen,
 * so "Select supplier" always has a direct way out when no suppliers exist yet.
 * Pass [supplier] to edit an existing record instead of creating a new one.
 */
@Composable
fun SupplierEntryForm(
    state: BakeryAppState,
    onCreated: (String?) -> Unit,
    onCancel: (() -> Unit)? = null,
    embedded: Boolean = false,
    supplier: Supplier? = null,
) {
    val editing = supplier != null
    val visibleFactories = state.factories.filter { it.isActive }
    var factoryId by remember(supplier?.id) {
        mutableStateOf(supplier?.factoryId ?: state.selectedFactoryId ?: visibleFactories.singleOrNull()?.id)
    }
    var name by remember(supplier?.id) { mutableStateOf(supplier?.name ?: "") }
    var contactPerson by remember(supplier?.id) { mutableStateOf(supplier?.contactPerson ?: "") }
    var phone by remember(supplier?.id) { mutableStateOf(supplier?.phone ?: "") }
    var email by remember(supplier?.id) { mutableStateOf(supplier?.email ?: "") }
    var address by remember(supplier?.id) { mutableStateOf(supplier?.address ?: "") }
    var termsText by remember(supplier?.id) { mutableStateOf((supplier?.paymentTermsDays ?: 0).toString()) }
    var active by remember(supplier?.id) { mutableStateOf(supplier?.isActive ?: true) }
    var formError by remember(supplier?.id) { mutableStateOf<String?>(null) }

    val formContent: @Composable ColumnScope.() -> Unit = {
        Text(
            if (editing) "Edit supplier ${supplier!!.code}" else "New supplier",
            style = MaterialTheme.typography.titleMedium,
        )
        if (state.isOwner && !editing) {
            Spacer(Modifier.height(8.dp))
            PickerMenu(
                label = "Factory",
                options = visibleFactories.map { it.id to "${it.code} - ${it.name}" },
                selectedId = factoryId,
                onSelect = { factoryId = it },
            )
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Supplier name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = contactPerson,
            onValueChange = { contactPerson = it },
            label = { Text("Contact person (optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = phone,
            onValueChange = { phone = it },
            label = { Text("Phone (optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = email,
            onValueChange = { email = it },
            label = { Text("Email (optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = address,
            onValueChange = { address = it },
            label = { Text("Address (optional)") },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = termsText,
            onValueChange = { termsText = it },
            label = { Text("Payment terms (days)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        if (editing) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = active, onCheckedChange = { active = it })
                Text("Supplier is active")
            }
        }
        Spacer(Modifier.height(8.dp))
        ErrorBanner(formError, onDismiss = { formError = null })
        Button(
            onClick = {
                val terms = termsText.trim().toIntOrNull()
                if (factoryId == null || name.isBlank() || terms == null || terms < 0) {
                    formError = "Choose a factory, enter a supplier name, and a non-negative payment term."
                } else if (supplier != null) {
                    val current = supplier
                    state.updateSupplier(
                        supplierId = current.id,
                        factoryId = current.factoryId,
                        code = current.code,
                        name = name.trim(),
                        contactPerson = contactPerson.takeIf { it.isNotBlank() },
                        phone = phone.takeIf { it.isNotBlank() },
                        email = email.takeIf { it.isNotBlank() },
                        address = address.takeIf { it.isNotBlank() },
                        paymentTermsDays = terms,
                        isActive = active,
                    ) { error ->
                        formError = error
                        if (error == null) {
                            onCreated(current.code)
                        }
                    }
                } else {
                    val resolvedCode = generatedSupplierCode()
                    state.createSupplier(
                        factoryId = factoryId!!,
                        code = resolvedCode,
                        name = name.trim(),
                        contactPerson = contactPerson.takeIf { it.isNotBlank() },
                        phone = phone.takeIf { it.isNotBlank() },
                        email = email.takeIf { it.isNotBlank() },
                        address = address.takeIf { it.isNotBlank() },
                        paymentTermsDays = terms,
                    ) { error, createdId ->
                        formError = error
                        if (error == null) {
                            onCreated(createdId)
                        }
                    }
                }
            },
            enabled = !state.isSaving,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (editing) "Update supplier" else "Save supplier") }
        if (onCancel != null) {
            TextButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) {
                Text("Cancel")
            }
        }
    }

    if (embedded) {
        Column(modifier = Modifier.fillMaxWidth(), content = formContent)
    } else {
        BakeryFormCard(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Column(modifier = Modifier.padding(16.dp), content = formContent)
        }
    }
}

private fun generatedSupplierCode(): String {
    val stamp = java.text.SimpleDateFormat("yyyyMMddHHmmssSSS", java.util.Locale.US)
        .format(java.util.Date())
    return "SUP-$stamp"
}
