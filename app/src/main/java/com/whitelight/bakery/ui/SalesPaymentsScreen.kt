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
import com.whitelight.bakery.shared.paymentOverpaymentError
import com.whitelight.bakery.shared.remainingPaymentBalance
import com.whitelight.bakery.state.BakeryAppState

private val SALES_PAYMENT_METHODS = listOf("cash", "bank_transfer", "cheque", "pos", "other")

/** Payments are explicit records; customer balances are derived, never auto-paid. */
@Composable
fun SalesPaymentsScreen(state: BakeryAppState) {
    var customerId by remember { mutableStateOf<String?>(null) }
    var showQuickCustomer by remember { mutableStateOf(false) }
    var amount by remember { mutableStateOf("") }
    var method by remember { mutableStateOf(SALES_PAYMENT_METHODS[0]) }
    var paymentDate by remember { mutableStateOf(todayIsoDate()) }
    var notes by remember { mutableStateOf("") }
    var formError by remember { mutableStateOf<String?>(null) }

    fun customerLabel(id: String?): String =
        state.customers.firstOrNull { it.id == id }?.let { "${it.code} - ${it.name}" } ?: "Select customer"

    fun balanceFor(customerId: String?) =
        state.customerBalances.firstOrNull { it.customerId == customerId }

    val selectedBalance = balanceFor(customerId)
    val selectedRemaining = if (customerId == null) {
        null
    } else {
        selectedBalance?.let { remainingPaymentBalance(it.deliveredTotal, it.paidTotal) } ?: 0.0
    }
    val overpaymentWarning = if (selectedRemaining != null) {
        paymentOverpaymentError(amount.toDoubleOrNull() ?: 0.0, selectedRemaining)
    } else {
        null
    }

    BakeryLazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (state.canRecordSalesPayments) {
            item {
                BakeryFormCard(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                    Text("Record customer payment", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    PickerMenu(
                        label = "Customer",
                        options = state.customers.filter { it.isActive }.map { it.id to "${it.code} - ${it.name}" },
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
                    if (selectedBalance != null) {
                        Text(
                            text = "Outstanding: ${money(selectedBalance.outstanding)}  |  " +
                                "Paid to date: ${money(selectedBalance.paidTotal)} of " +
                                "${money(selectedBalance.deliveredTotal)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    DecimalTextField(value = amount, onValueChange = { amount = it }, label = "Amount", modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    PickerMenu(
                        label = "Method",
                        options = SALES_PAYMENT_METHODS.map { it to it.replace('_', ' ') },
                        selectedId = method,
                        onSelect = { method = it },
                    )
                    Spacer(Modifier.height(8.dp))
                    BakeryDatePickerField(
                        value = paymentDate,
                        onValueChange = { paymentDate = it },
                        label = "Payment date",
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Reference ID: generated automatically when saved " +
                            "(REF-YYYYMM-######). No manual reference is required.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes (optional)") }, modifier = Modifier.fillMaxWidth())
                    Text(
                        text = "Optional remarks about payment or delivery",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    ErrorBanner(
                        message = overpaymentWarning ?: formError,
                        onDismiss = if (overpaymentWarning == null) {
                            { formError = null }
                        } else {
                            null
                        },
                    )
                    Button(
                        onClick = {
                            val value = amount.toDoubleOrNull()
                            if (customerId == null || value == null || value <= 0) {
                                formError = "Choose a customer and enter a positive amount."
                            } else {
                                val remaining = selectedBalance?.let {
                                    remainingPaymentBalance(it.deliveredTotal, it.paidTotal)
                                } ?: 0.0
                                val overpayment = paymentOverpaymentError(value, remaining)
                                if (overpayment != null) {
                                    formError = overpayment
                                } else {
                                    state.recordSalesPayment(
                                        customerId = customerId!!,
                                        paymentDate = paymentDate,
                                        amount = value,
                                        method = method,
                                        reference = null,
                                        notes = notes.takeIf { it.isNotBlank() },
                                    ) { error ->
                                        formError = error
                                        if (error == null) {
                                            amount = ""
                                            paymentDate = todayIsoDate()
                                            notes = ""
                                        }
                                    }
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                        enabled = !state.isSaving && overpaymentWarning == null,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                    ) {
                        Text("Save payment", maxLines = 1, softWrap = false)
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }
            }
        }

        item {
            Text("Outstanding balances", style = MaterialTheme.typography.titleMedium)
        }
        if (state.customerBalances.isEmpty()) {
            item { Text("No delivered invoices or payments recorded yet.", style = MaterialTheme.typography.bodySmall) }
        } else {
            items(state.customerBalances, key = { "balance-${it.customerId}" }) { balance ->
                Text(
                    text = "${balance.customerCode} - ${balance.customerName}: " +
                        "${money(balance.outstanding)} outstanding  |  " +
                        "delivered ${money(balance.deliveredTotal)}, paid ${money(balance.paidTotal)}",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }

        item {
            Text("Customer payments (${state.salesPayments.size})", style = MaterialTheme.typography.titleMedium)
        }
        if (state.salesPayments.isEmpty()) {
            item { EmptyState("No customer payments recorded yet.") }
        } else {
            items(state.salesPayments, key = { it.id }) { payment ->
                val balance = balanceFor(payment.customerId)
                SurfaceCard(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                ) {
                    Row(modifier = Modifier.padding(16.dp)) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${payment.paymentNumber}  |  ${payment.paymentDate}", style = MaterialTheme.typography.titleMedium)
                            Text(customerLabel(payment.customerId), style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "Ref: ${payment.referenceCode ?: payment.paymentNumber}  |  " +
                                    payment.method.replace('_', ' '),
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Text(
                                text = "Payment amount: ${money(payment.amount)}",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            if (balance != null) {
                                Text(
                                    text = "Customer invoice total: ${money(balance.deliveredTotal)}  |  " +
                                        "Paid to date: ${money(balance.paidTotal)}  |  " +
                                        "Remaining: ${money(balance.outstanding)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Column(horizontalAlignment = androidx.compose.ui.Alignment.End) {
                            Text(money(payment.amount), style = MaterialTheme.typography.titleMedium)
                            if (balance != null) {
                                Text(
                                    "Remaining ${money(balance.outstanding)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
