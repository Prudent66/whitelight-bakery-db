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
import com.whitelight.bakery.shared.Customer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val DESKTOP_CUSTOMER_TYPES = listOf("retailer", "distributor", "wholesaler", "other")

/** Customer/distributor directory with derived balances and direct customer entry. */
@Composable
fun DesktopCustomersScreen(state: DesktopAppState) {
    var showForm by remember { mutableStateOf(false) }
    var editingCustomerId by remember { mutableStateOf<String?>(null) }
    var actionError by remember { mutableStateOf<String?>(null) }
    var actionSuccess by remember { mutableStateOf<String?>(null) }

    BakeryLazyColumn(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Column {
                Text("Customers (${state.customers.size})", style = MaterialTheme.typography.titleLarge, color = DesktopPrimary)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Distributors are flagged; outstanding is delivered value minus recorded payments.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = DesktopPrimary,
                )
                Spacer(Modifier.height(12.dp))
                if (state.canCreateCustomers) {
                    Button(onClick = { showForm = !showForm }) {
                        Text(if (showForm) "Hide customer form" else "New customer")
                    }
                    if (showForm) {
                        Spacer(Modifier.height(10.dp))
                        DesktopCustomerEntryForm(
                            state = state,
                            onCreated = { showForm = false },
                            onCancel = { showForm = false },
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                DesktopSuccessCard(actionSuccess, onDismiss = { actionSuccess = null })
                DesktopErrorCard(actionError, onDismiss = { actionError = null })
            }
        }
        items(state.customers, key = { it.id }) { customer ->
            val balance = state.customerBalances.firstOrNull { it.customerId == customer.id }
            val editing = editingCustomerId == customer.id
            DesktopSurfaceCard(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = DesktopWhite),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "${customer.code} - ${customer.name}" + if (customer.isDistributor) " [Distributor]" else "",
                                style = MaterialTheme.typography.titleMedium,
                                color = DesktopPrimary,
                            )
                            Text(
                                text = customer.customerType + "  |  Credit limit ${money(customer.creditLimit)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = DesktopPrimary,
                            )
                        }
                        Column {
                            Text(money(balance?.outstanding ?: 0.0), style = MaterialTheme.typography.titleMedium, color = DesktopPrimary)
                            Text("Delivered ${money(balance?.deliveredTotal ?: 0.0)}", style = MaterialTheme.typography.bodySmall, color = DesktopPrimary)
                        }
                    }
                    if (state.canEditRecord("customer")) {
                        TextButton(
                            onClick = { editingCustomerId = if (editing) null else customer.id },
                        ) {
                            Text(if (editing) "Close edit" else "Edit customer")
                        }
                    }
                    if (editing) {
                        Spacer(Modifier.height(8.dp))
                        DesktopCustomerEntryForm(
                            state = state,
                            onCreated = { code ->
                                if (code != null) {
                                    actionSuccess = "Customer ${customer.code} updated; records were refreshed."
                                }
                                editingCustomerId = null
                            },
                            onCancel = { editingCustomerId = null },
                            embedded = true,
                            customer = customer,
                        )
                    }
                }
            }
        }
    }
}

/** Shared customer form used by Customers, Sales Orders and Sales Payments. */
@Composable
fun DesktopCustomerEntryForm(
    state: DesktopAppState,
    onCreated: (String?) -> Unit,
    onCancel: (() -> Unit)? = null,
    embedded: Boolean = false,
    customer: Customer? = null,
) {
    val editing = customer != null
    val factories = state.factories.filter { it.isActive }
    var factoryId by remember(customer?.id) {
        mutableStateOf(customer?.factoryId ?: state.selectedFactoryId ?: factories.singleOrNull()?.id)
    }
    var name by remember(customer?.id) { mutableStateOf(customer?.name ?: "") }
    var customerType by remember(customer?.id) {
        mutableStateOf(customer?.customerType ?: DESKTOP_CUSTOMER_TYPES.first())
    }
    var isDistributor by remember(customer?.id) { mutableStateOf(customer?.isDistributor ?: false) }
    var creditLimit by remember(customer?.id) {
        mutableStateOf((customer?.creditLimit ?: 0.0).toString())
    }
    var phone by remember(customer?.id) { mutableStateOf(customer?.phone ?: "") }
    var address by remember(customer?.id) { mutableStateOf(customer?.address ?: "") }
    var formError by remember(customer?.id) { mutableStateOf<String?>(null) }

    val formContent: @Composable ColumnScope.() -> Unit = {
        Text(
            if (editing) "Edit customer ${customer!!.code}" else "New customer",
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
                    label = { Text("Customer / distributor name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                DesktopPickerMenu(
                    "Customer type",
                    DESKTOP_CUSTOMER_TYPES.map { it to it.replaceFirstChar { c -> c.uppercase() } },
                    customerType,
                ) { customerType = it }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = isDistributor, onCheckedChange = { isDistributor = it })
                    Text("Distributor", color = DesktopPrimary)
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                OutlinedTextField(
                    value = creditLimit,
                    onValueChange = { creditLimit = it },
                    label = { Text("Credit limit") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = "Maximum unpaid balance (₦) this customer can carry on credit " +
                        "before new credit orders are blocked; set 0 for cash-only.",
                    style = MaterialTheme.typography.bodySmall,
                    color = DesktopMuted,
                    modifier = Modifier.padding(top = 4.dp),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("Phone (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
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
                        val limit = creditLimit.toDoubleOrNull()
                        if (factoryId == null || name.isBlank() || limit == null || limit < 0) {
                            formError = "Choose a factory and enter a customer name plus a non-negative credit limit."
                        } else if (customer != null) {
                            val current = customer
                            state.updateCustomer(
                                customerId = current.id,
                                factoryId = current.factoryId,
                                code = current.code,
                                name = name.trim(),
                                customerType = customerType,
                                isDistributor = isDistributor,
                                creditLimit = limit,
                                contactPerson = current.contactPerson,
                                phone = phone.takeIf { it.isNotBlank() },
                                email = current.email,
                                address = address.takeIf { it.isNotBlank() },
                            ) { error ->
                                formError = error
                                if (error == null) onCreated(current.code)
                            }
                        } else {
                            val resolvedCode = desktopCustomerCode()
                            state.createCustomer(
                                factoryId = factoryId!!,
                                code = resolvedCode,
                                name = name.trim(),
                                customerType = customerType,
                                isDistributor = isDistributor,
                                creditLimit = limit,
                                contactPerson = null,
                                phone = phone.takeIf { it.isNotBlank() },
                                email = null,
                                address = address.takeIf { it.isNotBlank() },
                            ) { error, createdId ->
                                formError = error
                                if (error == null) onCreated(createdId)
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (editing) "Update customer" else "Save customer") }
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

private fun desktopCustomerCode(): String {
    val stamp = SimpleDateFormat("yyyyMMddHHmmssSSS", Locale.US).format(Date())
    return "CUS-$stamp"
}
