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
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val DESKTOP_CUSTOMER_TYPES = listOf("retailer", "distributor", "wholesaler", "other")

/** Customer/distributor directory with derived balances and direct customer entry. */
@Composable
fun DesktopCustomersScreen(state: DesktopAppState) {
    var showForm by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize().padding(32.dp)) {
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
        Spacer(Modifier.height(12.dp))
        BakeryLazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(state.customers, key = { it.id }) { customer ->
                val balance = state.customerBalances.firstOrNull { it.customerId == customer.id }
                DesktopSurfaceCard(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = DesktopWhite),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                ) {
                    Row(modifier = Modifier.padding(16.dp)) {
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
) {
    val factories = state.factories.filter { it.isActive }
    var factoryId by remember {
        mutableStateOf(state.selectedFactoryId ?: factories.singleOrNull()?.id)
    }
    var code by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var customerType by remember { mutableStateOf(DESKTOP_CUSTOMER_TYPES.first()) }
    var isDistributor by remember { mutableStateOf(false) }
    var creditLimit by remember { mutableStateOf("0") }
    var contactPerson by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var formError by remember { mutableStateOf<String?>(null) }

    val formContent: @Composable ColumnScope.() -> Unit = {
        Text("New customer", style = MaterialTheme.typography.titleMedium, color = DesktopPrimary)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(modifier = Modifier.weight(1f)) {
                if (state.isOwner) {
                    DesktopPickerMenu(
                        "Factory",
                        factories.map { it.id to "${it.code} - ${it.name}" },
                        factoryId,
                    ) { factoryId = it }
                    Spacer(Modifier.height(8.dp))
                }
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it },
                    label = { Text("Customer code (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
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
                Row {
                    Checkbox(checked = isDistributor, onCheckedChange = { isDistributor = it })
                    Text("Distributor", modifier = Modifier.padding(top = 12.dp), color = DesktopPrimary)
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
                        } else {
                            val resolvedCode = code.trim().ifBlank { desktopCustomerCode() }
                            state.createCustomer(
                                factoryId = factoryId!!,
                                code = resolvedCode,
                                name = name.trim(),
                                customerType = customerType,
                                isDistributor = isDistributor,
                                creditLimit = limit,
                                contactPerson = contactPerson.takeIf { it.isNotBlank() },
                                phone = phone.takeIf { it.isNotBlank() },
                                email = email.takeIf { it.isNotBlank() },
                                address = address.takeIf { it.isNotBlank() },
                            ) { error, createdId ->
                                formError = error
                                if (error == null) onCreated(createdId)
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Save customer") }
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
