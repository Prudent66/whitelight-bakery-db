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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.whitelight.bakery.shared.paymentOverpaymentError
import com.whitelight.bakery.shared.remainingPaymentBalance
import com.whitelight.bakery.shared.supplierGoodsName

private val DESKTOP_PAYMENT_METHODS = listOf("cash", "bank_transfer", "cheque", "other")

/** Explicit payment records only; balances are derived, never auto-cleared. */
@Composable
fun DesktopSupplierPaymentsScreen(state: DesktopAppState) {
    var supplierId by remember { mutableStateOf<String?>(null) }
    var amount by remember { mutableStateOf("") }
    var method by remember { mutableStateOf(DESKTOP_PAYMENT_METHODS[1]) }
    var paymentDate by remember { mutableStateOf(desktopTodayIsoDate()) }
    var notes by remember { mutableStateOf("") }
    var formError by remember { mutableStateOf<String?>(null) }

    fun supplierLabel(id: String): String =
        state.suppliers.firstOrNull { it.id == id }?.code ?: id.take(8)

    val eligibleSuppliers = state.suppliers.filter { supplier ->
        state.purchaseOrders.any { order ->
            order.supplierId == supplier.id &&
                order.status in setOf("approved", "partially_received", "received")
        } &&
        state.supplierBalances.any { it.supplierId == supplier.id && it.outstanding > 0.0 }
    }
    // Clear selection if the current supplier no longer has an outstanding balance
    LaunchedEffect(eligibleSuppliers) {
        if (supplierId != null && eligibleSuppliers.none { it.id == supplierId }) {
            supplierId = null
        }
    }
    val selectedBalance = state.supplierBalances.firstOrNull { it.supplierId == supplierId }
    val selectedRemaining = selectedBalance?.let {
        remainingPaymentBalance(it.totalValue, it.paidTotal)
    }
    val overpaymentWarning = if (supplierId != null && selectedRemaining != null) {
        paymentOverpaymentError(amount.toDoubleOrNull() ?: 0.0, selectedRemaining)
    } else {
        null
    }
    val supplierBalanceById = state.supplierBalances.associateBy { it.supplierId }
    val goodsBySupplier = state.suppliers.associate { supplier ->
        supplier.id to supplierGoodsName(
            supplierId = supplier.id,
            orders = state.purchaseOrders,
            lines = state.purchaseOrderItems,
            receipts = state.goodsReceipts,
            items = state.items,
        )
    }

    BakeryLazyColumn(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Column {
        Text("Supplier payments (${state.supplierPayments.size})", style = MaterialTheme.typography.titleLarge, color = DesktopPrimary)
        Spacer(Modifier.height(8.dp))
        if (eligibleSuppliers.isEmpty()) {
            Text(
                "No suppliers with outstanding balances awaiting payment.",
                style = MaterialTheme.typography.bodyMedium,
                color = DesktopMuted,
            )
        } else {
        DesktopFormCard(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = DesktopWhite),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        ) {
            Row(modifier = Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    DesktopPickerMenu("Supplier", eligibleSuppliers.map { it.id to "${it.code} - ${it.name}" }, supplierId) { supplierId = it }
                    selectedBalance?.let { balance ->
                        Text(
                            "Outstanding: ${money(balance.outstanding.coerceAtLeast(0.0))}  |  " +
                                "Paid: ${money(balance.paidTotal)} of ${money(balance.totalValue)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = DesktopPrimary,
                        )
                        if (balance.overpaid > 0.0) {
                            Text(
                                "Credit with supplier: ${money(balance.overpaid)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = DesktopPrimary,
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    DesktopPickerMenu("Method", DESKTOP_PAYMENT_METHODS.map { it to it.replace('_', ' ') }, method) { method = it }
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
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = {
                        val value = amount.toDoubleOrNull()
                        val supplierHasOrder = supplierId != null &&
                            eligibleSuppliers.any { it.id == supplierId }
                        val remaining = selectedBalance?.let {
                            remainingPaymentBalance(it.totalValue, it.paidTotal)
                        } ?: 0.0
                        if (!supplierHasOrder || value == null || value <= 0) {
                            formError = "Choose a supplier with an active purchase order and enter a positive amount."
                        } else {
                            val overpayment = paymentOverpaymentError(value, remaining)
                            if (overpayment != null) {
                                formError = overpayment
                            } else {
                                state.recordSupplierPayment(
                                    supplierId!!,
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
                    enabled = !state.isSaving && eligibleSuppliers.isNotEmpty() && overpaymentWarning == null,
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
        }

        Spacer(Modifier.height(12.dp))

            }
        }
        items(state.supplierPayments, key = { it.id }) { payment ->
                val balance = supplierBalanceById[payment.supplierId]
                val goodsName = goodsBySupplier[payment.supplierId] ?: "No goods recorded yet"
                DesktopSurfaceCard(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = DesktopWhite),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${payment.paymentNumber}  |  ${payment.paymentDate}", style = MaterialTheme.typography.titleMedium, color = DesktopPrimary)
                            Text(
                                "Ref: ${payment.referenceCode ?: payment.paymentNumber}  |  " +
                                    "Supplier ${supplierLabel(payment.supplierId)}  |  " +
                                    payment.method.replace('_', ' '),
                                style = MaterialTheme.typography.bodySmall,
                                color = DesktopPrimary,
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.End,
                        ) {
                            Text(money(payment.amount), style = MaterialTheme.typography.titleMedium, color = DesktopPrimary)
                            Text(
                                "Goods: $goodsName",
                                style = MaterialTheme.typography.bodySmall,
                                color = DesktopPrimary,
                                textAlign = TextAlign.End,
                                maxLines = 2,
                            )
                            Text(
                                "Total: ${money(balance?.totalValue ?: 0.0)}  |  " +
                                    "Paid: ${money(balance?.paidTotal ?: 0.0)}  |  " +
                                    "Outstanding: ${money((balance?.outstanding ?: 0.0).coerceAtLeast(0.0))}",
                                style = MaterialTheme.typography.bodySmall,
                                color = DesktopPrimary,
                                textAlign = TextAlign.End,
                            )
                        }
                    }
                }
            }
        }
}
