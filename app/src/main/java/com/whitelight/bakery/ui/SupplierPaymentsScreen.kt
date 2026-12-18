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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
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
import com.whitelight.bakery.state.BakeryAppState

private val PAYMENT_METHODS = listOf("cash", "bank_transfer", "cheque", "other")

/** Payments are explicit records; outstanding is never cleared automatically. */
@Composable
fun SupplierPaymentsScreen(state: BakeryAppState) {
    var supplierId by remember { mutableStateOf<String?>(null) }
    var amount by remember { mutableStateOf("") }
    var method by remember { mutableStateOf(PAYMENT_METHODS[1]) }
    var paymentDate by remember { mutableStateOf(todayIsoDate()) }
    var notes by remember { mutableStateOf("") }
    var formError by remember { mutableStateOf<String?>(null) }

    fun supplierLabel(id: String?): String =
        state.suppliers.firstOrNull { it.id == id }?.let { "${it.code} - ${it.name}" } ?: "Select supplier"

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
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (state.canRecordSupplierPayments) {
            item {
                BakeryFormCard(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                    Text("Record supplier payment", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    if (eligibleSuppliers.isEmpty()) {
                        Text(
                            text = "No suppliers with outstanding balances awaiting payment.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                    PickerMenu(
                        label = "Supplier",
                        options = eligibleSuppliers.map { it.id to "${it.code} - ${it.name}" },
                        selectedId = supplierId,
                        onSelect = { supplierId = it },
                    )
                    selectedBalance?.let { balance ->
                        Text(
                            text = "Outstanding: ${money(balance.outstanding.coerceAtLeast(0.0))}  |  " +
                                "Paid: ${money(balance.paidTotal)} of ${money(balance.totalValue)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                        if (balance.overpaid > 0.0) {
                            Text(
                                text = "Credit with supplier: ${money(balance.overpaid)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.tertiary,
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    DecimalTextField(
                        value = amount,
                        onValueChange = { amount = it },
                        label = "Amount",
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    PickerMenu(
                        label = "Method",
                        options = PAYMENT_METHODS.map { it to it.replace('_', ' ') },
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
                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text("Notes (optional)") },
                        modifier = Modifier.fillMaxWidth(),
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
                                        supplierId = supplierId!!,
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
            }
            }
        }

        item {
            Text("Payments (${state.supplierPayments.size})", style = MaterialTheme.typography.titleMedium)
        }
        if (state.supplierPayments.isEmpty()) {
            item { EmptyState("No supplier payments recorded yet.") }
        } else {
            items(state.supplierPayments, key = { it.id }) { payment ->
                val balance = supplierBalanceById[payment.supplierId]
                val goodsName = goodsBySupplier[payment.supplierId] ?: "No goods recorded yet"
                SurfaceCard(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${payment.paymentNumber}  |  ${payment.paymentDate}", style = MaterialTheme.typography.titleMedium)
                            Text(supplierLabel(payment.supplierId), style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = "Ref: ${payment.referenceCode ?: payment.paymentNumber}  |  " +
                                    payment.method.replace('_', ' '),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.End,
                        ) {
                            Text(money(payment.amount), style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "Goods: $goodsName",
                                style = MaterialTheme.typography.bodySmall,
                                textAlign = TextAlign.End,
                                maxLines = 2,
                            )
                            Text(
                                text = "Total: ${money(balance?.totalValue ?: 0.0)}  |  " +
                                    "Paid: ${money(balance?.paidTotal ?: 0.0)}  |  " +
                                    "Outstanding: ${money((balance?.outstanding ?: 0.0).coerceAtLeast(0.0))}",
                                style = MaterialTheme.typography.bodySmall,
                                textAlign = TextAlign.End,
                            )
                        }
                    }
                }
            }
        }
    }
}
