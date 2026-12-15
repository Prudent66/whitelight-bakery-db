package com.whitelight.bakery.desktop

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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Supplier directory with derived outstanding balances and direct supplier entry. */
@Composable
fun DesktopSuppliersScreen(state: DesktopAppState) {
    var showForm by remember { mutableStateOf(state.suppliers.isEmpty()) }
    var editingSupplierId by remember { mutableStateOf<String?>(null) }
    var actionError by remember { mutableStateOf<String?>(null) }
    var actionSuccess by remember { mutableStateOf<String?>(null) }
    BakeryLazyColumn(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Suppliers (${state.suppliers.size})", style = MaterialTheme.typography.titleLarge, color = DesktopPrimary)
                    Spacer(Modifier.weight(1f))
                    if (state.canCreatePurchaseOrders) {
                        Button(onClick = { showForm = !showForm }) {
                            Text(if (showForm) "Hide supplier form" else "New supplier")
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("Outstanding = received goods value minus recorded payments.", style = MaterialTheme.typography.bodyMedium, color = DesktopPrimary)
                if (showForm && state.canCreatePurchaseOrders) {
                    Spacer(Modifier.height(12.dp))
                    DesktopSupplierEntryForm(
                        state = state,
                        onCreated = { showForm = false },
                        onCancel = { showForm = false },
                    )
                }
                Spacer(Modifier.height(12.dp))
                DesktopSuccessCard(actionSuccess, onDismiss = { actionSuccess = null })
                DesktopErrorCard(actionError, onDismiss = { actionError = null })
                Spacer(Modifier.height(8.dp))
            }
        }
        if (state.suppliers.isEmpty()) {
            item {
                DesktopEmptyState("No suppliers yet for this factory. Use \"New supplier\" above to add one.")
            }
        } else {
            items(state.suppliers, key = { it.id }) { supplier ->
                val balance = state.supplierBalances.firstOrNull { it.supplierId == supplier.id }
                val editing = editingSupplierId == supplier.id
                DesktopSurfaceCard(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = DesktopWhite),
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
                                Text("${supplier.code} - ${supplier.name}", style = MaterialTheme.typography.titleMedium, color = DesktopPrimary)
                                supplier.contactPerson?.takeIf { it.isNotBlank() }?.let { person ->
                                    Text(person, style = MaterialTheme.typography.bodySmall, color = DesktopMuted)
                                }
                                supplier.address?.takeIf { it.isNotBlank() }?.let { address ->
                                    Text(address, style = MaterialTheme.typography.bodySmall, color = DesktopMuted)
                                }
                                supplier.phone?.takeIf { it.isNotBlank() }?.let { phone ->
                                    Text("Phone: $phone", style = MaterialTheme.typography.bodySmall, color = DesktopMuted)
                                }
                                supplier.email?.takeIf { it.isNotBlank() }?.let { email ->
                                    Text(email, style = MaterialTheme.typography.bodySmall, color = DesktopMuted)
                                }
                                Text(
                                    text = "Terms: ${supplier.paymentTermsDays} days" + if (supplier.isActive) "" else "  |  Inactive",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = DesktopMuted,
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text("Total: ${money(balance?.totalValue ?: 0.0)}", style = MaterialTheme.typography.bodySmall, color = DesktopPrimary)
                                Text("Paid: ${money(balance?.paidTotal ?: 0.0)}", style = MaterialTheme.typography.bodySmall, color = DesktopPrimary)
                                Text("Received: ${money(balance?.receivedTotal ?: 0.0)}", style = MaterialTheme.typography.bodySmall, color = DesktopPrimary)
                                Text(
                                    "Outstanding: ${money(balance?.outstanding ?: 0.0)}",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = DesktopPrimary,
                                )
                                val credit = balance?.overpaid ?: 0.0
                                if (credit > 0.0) {
                                    Text("Credit: ${money(credit)}", style = MaterialTheme.typography.bodySmall, color = DesktopPrimary)
                                }
                            }
                        }
                        if (state.canEditRecord("supplier")) {
                            TextButton(
                                onClick = { editingSupplierId = if (editing) null else supplier.id },
                            ) {
                                Text(if (editing) "Close edit" else "Edit supplier")
                            }
                        }
                        if (editing) {
                            Spacer(Modifier.height(8.dp))
                            DesktopSupplierEntryForm(
                                state = state,
                                onCreated = { code ->
                                    if (code != null) {
                                        actionSuccess = "Supplier ${supplier.code} updated; records were refreshed."
                                    }
                                    editingSupplierId = null
                                },
                                onCancel = { editingSupplierId = null },
                                embedded = true,
                                supplier = supplier,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Shared supplier form used by the Suppliers tab and the Purchase Orders screen. */
@Composable
fun DesktopSupplierEntryForm(
    state: DesktopAppState,
    onCreated: (String?) -> Unit,
    onCancel: (() -> Unit)? = null,
    embedded: Boolean = false,
    supplier: Supplier? = null,
) {
    val editing = supplier != null
    val factories = state.factories.filter { it.isActive }
    var factoryId by remember(supplier?.id) {
        mutableStateOf(supplier?.factoryId ?: state.selectedFactoryId ?: factories.singleOrNull()?.id)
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
            color = DesktopPrimary,
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(modifier = Modifier.weight(1f)) {
                if (state.isOwner && !editing) {
                    DesktopPickerMenu(
                        "Factory",
                        factories.map { it.id to "${it.code} - ${it.name}" },
                        factoryId,
                    ) { factoryId = it }
                    Spacer(Modifier.height(8.dp))
                }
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
            }
            Column(modifier = Modifier.weight(1f)) {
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
                    value = termsText,
                    onValueChange = { termsText = it },
                    label = { Text("Payment terms (days)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (editing) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = active, onCheckedChange = { active = it })
                        Text("Supplier is active", color = DesktopPrimary)
                    }
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text("Address (optional)") },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                DesktopErrorCard(formError, onDismiss = { formError = null })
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
                                if (error == null) onCreated(current.code)
                            }
                        } else {
                            val resolvedCode = desktopSupplierCode()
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
                                if (error == null) onCreated(createdId)
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (editing) "Update supplier" else "Save supplier") }
                if (onCancel != null) {
                    TextButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) { Text("Cancel") }
                }
            }
        }
    }

    if (embedded) {
        Column(modifier = Modifier.fillMaxWidth(), content = formContent)
    } else {
        DesktopFormCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), content = formContent)
        }
    }
}

private fun desktopSupplierCode(): String {
    val stamp = SimpleDateFormat("yyyyMMddHHmmssSSS", Locale.US).format(Date())
    return "SUP-$stamp"
}
