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

private val DESKTOP_SALES_METHODS = listOf("cash", "bank_transfer", "cheque", "pos", "other")

/** Explicit payment records; balances are derived, never auto-cleared. */
@Composable
fun DesktopSalesPaymentsScreen(state: DesktopAppState) {
    var customerId by remember { mutableStateOf<String?>(null) }
    var showQuickCustomer by remember { mutableStateOf(false) }
    var amount by remember { mutableStateOf("") }
    var method by remember { mutableStateOf(DESKTOP_SALES_METHODS[0]) }
    var paymentDate by remember { mutableStateOf(desktopTodayIsoDate()) }
    var notes by remember { mutableStateOf("") }
    var formError by remember { mutableStateOf<String?>(null) }

    fun customerLabel(id: String): String =
        state.customers.firstOrNull { it.id == id }?.code ?: id.take(8)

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
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Column {
        Text("Customer payments (${state.salesPayments.size})", style = MaterialTheme.typography.titleLarge, color = DesktopPrimary)
        Spacer(Modifier.height(8.dp))
        DesktopFormCard(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = DesktopWhite),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        ) {
            Row(modifier = Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    DesktopPickerMenu("Customer", state.customers.map { it.id to "${it.code} - ${it.name}" }, customerId) { customerId = it }
                    if (state.canCreateCustomers) {
                        TextButton(onClick = { showQuickCustomer = !showQuickCustomer }) {
                            Text(if (showQuickCustomer) "Hide new customer form" else "+ New customer")
                        }
                        if (showQuickCustomer) {
                            DesktopCustomerEntryForm(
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
                    Spacer(Modifier.height(8.dp))
                    DesktopPickerMenu("Method", DESKTOP_SALES_METHODS.map { it to it.replace('_', ' ') }, method) { method = it }
                    if (selectedBalance != null) {
                        Text(
                            text = "Outstanding: ${money(selectedBalance.outstanding)}  |  " +
                                "Paid to date: ${money(selectedBalance.paidTotal)} of " +
                                "${money(selectedBalance.deliveredTotal)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = DesktopMuted,
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    OutlinedTextField(value = amount, onValueChange = { amount = it }, label = { Text("Amount") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Reference ID: generated automatically when saved " +
                            "(REF-YYYYMM-######). No manual reference is required.",
                        style = MaterialTheme.typography.bodySmall,
                        color = DesktopMuted,
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    DesktopDatePickerField(
                        value = paymentDate,
                        onValueChange = { paymentDate = it },
                        label = "Payment date",
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes (optional)") }, modifier = Modifier.fillMaxWidth())
                    Text(
                        text = "Optional remarks about payment or delivery",
                        style = MaterialTheme.typography.bodySmall,
                        color = DesktopMuted,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = {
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
                                    customerId!!,
                                    paymentDate,
                                    value,
                                    method,
                                    null,
                                    notes.takeIf { it.isNotBlank() },
                                ) { error ->
                                    formError = error
                                    if (error == null) {
                                        amount = ""
                                        paymentDate = desktopTodayIsoDate()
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
            DesktopErrorCard(
                overpaymentWarning ?: formError,
                onDismiss = if (overpaymentWarning == null) {
                    { formError = null }
                } else {
                    null
                },
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }

        Spacer(Modifier.height(12.dp))
        Text("Outstanding balances", style = MaterialTheme.typography.titleMedium, color = DesktopPrimary)
        state.customerBalances.forEach { balance ->
            Text(
                text = "${balance.customerCode} ${balance.customerName}: ${money(balance.outstanding)} outstanding  |  " +
                    "delivered ${money(balance.deliveredTotal)}, paid ${money(balance.paidTotal)}",
                style = MaterialTheme.typography.bodyMedium,
                color = DesktopPrimary,
            )
        }

            }
        }
        items(state.salesPayments, key = { it.id }) { payment ->
            val balance = balanceFor(payment.customerId)
            DesktopSurfaceCard(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = DesktopWhite),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            ) {
                Row(modifier = Modifier.padding(16.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${payment.paymentNumber}  |  ${payment.paymentDate}", style = MaterialTheme.typography.titleMedium, color = DesktopPrimary)
                        Text(
                            "Ref: ${payment.referenceCode ?: payment.paymentNumber}  |  " +
                                "Customer ${customerLabel(payment.customerId)}  |  " +
                                payment.method.replace('_', ' '),
                            style = MaterialTheme.typography.bodySmall,
                            color = DesktopPrimary,
                        )
                        Text("Payment amount: ${money(payment.amount)}", style = MaterialTheme.typography.bodyMedium, color = DesktopPrimary)
                        if (balance != null) {
                            Text(
                                "Customer invoice total: ${money(balance.deliveredTotal)}  |  " +
                                    "Paid to date: ${money(balance.paidTotal)}  |  " +
                                    "Remaining: ${money(balance.outstanding)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = DesktopMuted,
                            )
                        }
                    }
                    Column(horizontalAlignment = androidx.compose.ui.Alignment.End) {
                        Text(money(payment.amount), style = MaterialTheme.typography.titleMedium, color = DesktopPrimary)
                        if (balance != null) {
                            Text(
                                "Remaining ${money(balance.outstanding)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = DesktopMuted,
                            )
                        }
                    }
                }
            }
        }
    }
}
