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
import com.whitelight.bakery.state.BakeryAppState

/** Supplier directory with derived outstanding balances (no stored paid flag). */
@Composable
fun SuppliersScreen(state: BakeryAppState) {
    var showForm by remember { mutableStateOf(state.suppliers.isEmpty()) }
    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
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
        Text(
            text = "${state.suppliers.size} supplier(s) in view",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 8.dp),
        )
        if (state.suppliers.isEmpty()) {
            EmptyState("No suppliers yet for this factory. Use \"New supplier\" above to add one.")
        } else {
            BakeryLazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(state.suppliers, key = { it.id }) { supplier ->
                    val balance = state.supplierBalances.firstOrNull { it.supplierId == supplier.id }
                    SurfaceCard(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    ) {
                        Row(modifier = Modifier.padding(16.dp)) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${supplier.code}  -  ${supplier.name}",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    text = listOfNotNull(
                                        supplier.contactPerson,
                                        supplier.phone,
                                        supplier.email,
                                    ).joinToString("  |  "),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                Text(
                                    text = "Terms: ${supplier.paymentTermsDays} days" +
                                        if (supplier.isActive) "" else "  |  Inactive",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Column {
                                Text(
                                    text = "Outstanding",
                                    style = MaterialTheme.typography.labelSmall,
                                )
                                Text(
                                    text = money(balance?.outstanding ?: 0.0),
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    text = "Received ${money(balance?.receivedTotal ?: 0.0)}",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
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
 */
@Composable
fun SupplierEntryForm(
    state: BakeryAppState,
    onCreated: (String?) -> Unit,
    onCancel: (() -> Unit)? = null,
    embedded: Boolean = false,
) {
    val visibleFactories = state.factories.filter { it.isActive }
    var factoryId by remember {
        mutableStateOf(state.selectedFactoryId ?: visibleFactories.singleOrNull()?.id)
    }
    var code by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var contactPerson by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var termsText by remember { mutableStateOf("0") }
    var formError by remember { mutableStateOf<String?>(null) }

    val formContent: @Composable ColumnScope.() -> Unit = {
        Text("New supplier", style = MaterialTheme.typography.titleMedium)
        if (state.isOwner) {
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
            value = code,
            onValueChange = { code = it },
            label = { Text("Supplier code (optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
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
        Spacer(Modifier.height(8.dp))
        ErrorBanner(formError, onDismiss = { formError = null })
        Button(
            onClick = {
                val terms = termsText.trim().toIntOrNull()
                if (factoryId == null || name.isBlank() || terms == null || terms < 0) {
                    formError = "Choose a factory, enter a supplier name, and a non-negative payment term."
                } else {
                    val resolvedCode = code.trim().ifBlank { generatedSupplierCode() }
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
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Save supplier") }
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