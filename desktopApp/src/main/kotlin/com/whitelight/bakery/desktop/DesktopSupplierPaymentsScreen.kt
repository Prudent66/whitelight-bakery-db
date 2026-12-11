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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

private val DESKTOP_PAYMENT_METHODS = listOf("cash", "bank_transfer", "cheque", "other")

/** Explicit payment records only; balances are derived, never auto-cleared. */
@Composable
fun DesktopSupplierPaymentsScreen(state: DesktopAppState) {
    var supplierId by remember { mutableStateOf<String?>(null) }
    var amount by remember { mutableStateOf("") }
    var method by remember { mutableStateOf(DESKTOP_PAYMENT_METHODS[1]) }
    var paymentDate by remember { mutableStateOf(desktopTodayIsoDate()) }
    var reference by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var formError by remember { mutableStateOf<String?>(null) }

    fun supplierLabel(id: String): String =
        state.suppliers.firstOrNull { it.id == id }?.code ?: id.take(8)

    val eligibleSuppliers = state.suppliers.filter { supplier ->
        state.purchaseOrders.any { order ->
            order.supplierId == supplier.id &&
                order.status in setOf("approved", "partially_received", "received")
        }
    }
    val selectedBalance = state.supplierBalances.firstOrNull { it.supplierId == supplierId }

    BakeryLazyColumn(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Column {
        Text("Supplier payments (${state.supplierPayments.size})", style = MaterialTheme.typography.titleLarge, color = DesktopPrimary)
        Spacer(Modifier.height(8.dp))
        DesktopFormCard(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = DesktopWhite),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        ) {
            Row(modifier = Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    DesktopPickerMenu("Supplier", eligibleSuppliers.map { it.id to "${it.code} - ${it.name}" }, supplierId) { supplierId = it }
                    if (eligibleSuppliers.isEmpty()) {
                        Text(
                            "No supplier has an active purchase order yet. Create a purchase order before recording a payment.",
                            style = MaterialTheme.typography.bodySmall,
                            color = DesktopMuted,
                        )
                    }
                    selectedBalance?.let { balance ->
                        Text(
                            "Outstanding: ${money(balance.outstanding)}  |  " +
                                "Paid to date: ${money(balance.paidTotal)} of ${money(balance.receivedTotal)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = DesktopPrimary,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    DesktopPickerMenu("Method", DESKTOP_PAYMENT_METHODS.map { it to it.replace('_', ' ') }, method) { method = it }
                }
                Column(modifier = Modifier.weight(1f)) {
                    OutlinedTextField(value = amount, onValueChange = { amount = it }, label = { Text("Amount") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = reference, onValueChange = { reference = it }, label = { Text("Reference (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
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
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = {
                        val value = amount.toDoubleOrNull()
                        val supplierHasOrder = supplierId != null &&
                            eligibleSuppliers.any { it.id == supplierId }
                        if (!supplierHasOrder || value == null || value <= 0) {
                            formError = "Choose a supplier with an active purchase order and enter a positive amount."
                        } else {
                            state.recordSupplierPayment(
                                supplierId!!,
                                paymentDate,
                                value,
                                method,
                                reference.takeIf { it.isNotBlank() },
                                notes.takeIf { it.isNotBlank() },
                            ) { error ->
                                formError = error
                                if (error == null) {
                                    amount = ""
                                    paymentDate = desktopTodayIsoDate()
                                    reference = ""
                                    notes = ""
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    enabled = !state.isSaving && eligibleSuppliers.isNotEmpty(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = DesktopPrimary,
                        contentColor = DesktopWhite,
                    ),
                ) {
                    Text("Save payment", maxLines = 1, softWrap = false)
                }
                Spacer(Modifier.height(12.dp))
                }
            }
            DesktopErrorCard(
                formError,
                onDismiss = { formError = null },
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }

        Spacer(Modifier.height(12.dp))
        Text("Outstanding balances", style = MaterialTheme.typography.titleMedium, color = DesktopPrimary)
        state.supplierBalances.forEach { balance ->
            Text(
                text = "${balance.supplierCode} ${balance.supplierName}: ${money(balance.outstanding)} outstanding " +
                    "(received ${money(balance.receivedTotal)}, paid ${money(balance.paidTotal)})",
                style = MaterialTheme.typography.bodyMedium,
                color = DesktopPrimary,
            )
        }

            }
        }
        items(state.supplierPayments, key = { it.id }) { payment ->
                DesktopSurfaceCard(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = DesktopWhite),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                ) {
                    Row(modifier = Modifier.padding(16.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${payment.paymentNumber}  |  ${payment.paymentDate}", style = MaterialTheme.typography.titleMedium, color = DesktopPrimary)
                            Text("Supplier ${supplierLabel(payment.supplierId)}  |  ${payment.method}", style = MaterialTheme.typography.bodySmall, color = DesktopPrimary)
                        }
                        Text(money(payment.amount), style = MaterialTheme.typography.titleMedium, color = DesktopPrimary)
                    }
                }
            }
        }
}
