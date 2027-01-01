package com.whitelight.bakery.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.whitelight.bakery.shared.Item
import com.whitelight.bakery.shared.ProductionToSalesIssue
import com.whitelight.bakery.shared.cleanPackagingNoteText
import com.whitelight.bakery.shared.formatQuantity
import com.whitelight.bakery.shared.isSellableFinishedProduct
import com.whitelight.bakery.shared.receiptActorLabel
import com.whitelight.bakery.state.BakeryAppState

/**
 * Production Supervisor -> Sales Manager finished-output handoff (029).
 *
 * The production supervisor (assigned factory), assigned factory manager, or
 * owner sends finished production output as a pending receipt. The Sales
 * Manager (stored role `sales_delivery_officer`, assigned factory), assigned
 * factory manager, or owner approves it, which
 * credits the Sales Manager's production output balance. Both sides see the
 * same receipt number, destinations, sender/receiver names and dates.
 */
@Composable
fun ProductionToSalesScreen(state: BakeryAppState) {
    val factoryId = state.selectedFactoryId
    var itemId by remember { mutableStateOf<String?>(null) }
    var quantityText by remember { mutableStateOf("") }
    var issueDate by remember { mutableStateOf(todayIsoDate()) }
    var notes by remember { mutableStateOf("") }
    var formError by remember { mutableStateOf<String?>(null) }
    var formSuccess by remember { mutableStateOf<String?>(null) }

    // Pull the latest pending queue whenever the tab opens or the factory changes.
    LaunchedEffect(state.selectedFactoryId) {
        state.refreshProductionToSales()
    }

    val finishedItems = state.items.filter { it.isSellableFinishedProduct() }
    val selectedItem = finishedItems.firstOrNull { it.id == itemId }
    val quantity = quantityText.toDoubleOrNull() ?: 0.0
    val unitLabel = selectedItem?.let { cleanUnit(it) } ?: "units"

    BakeryLazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (state.canApproveProductionOutputToSales) {
            item {
                Spacer(Modifier.height(8.dp))
                ProductionToSalesBalanceSection(state)
            }
        }

        if (state.canIssueProductionOutputToSales) {
            item {
                Spacer(Modifier.height(8.dp))
                BakeryFormCard(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                    ),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            "Send finished output to sales",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            "The receipt stays pending until the Sales Manager accepts it. " +
                                "Approval credits the Sales Manager's production output balance.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
                        if (factoryId == null) {
                            Text(
                                "Select a factory in the switcher to send production output.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else if (!state.canIssueProductionOutputToSalesFor(factoryId)) {
                            Text(
                                "Production supervisors and factory managers can only send output for their assigned factory.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        } else {
                            PickerMenu(
                                label = "Finished product",
                                options = finishedItems.map { item ->
                                    item.id to "${item.code} - ${item.name}"
                                },
                                selectedId = itemId,
                                onSelect = { itemId = it },
                            )
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = quantityText,
                                onValueChange = { value ->
                                    quantityText = value
                                        .filter { it.isDigit() || it == '.' }
                                        .take(10)
                                },
                                label = { Text("Quantity ($unitLabel)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(8.dp))
                            BakeryDatePickerField(
                                value = issueDate,
                                onValueChange = { issueDate = it },
                                label = "Issue date",
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = notes,
                                onValueChange = { notes = it },
                                label = { Text("Note (optional)") },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(8.dp))
                            ErrorBanner(formError, onDismiss = { formError = null })
                            formSuccess?.let { success ->
                                Text(
                                    text = success,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.secondary,
                                )
                                Spacer(Modifier.height(4.dp))
                            }
                            BakeryButton(
                                onClick = {
                                    val target = selectedItem
                                    val fid = factoryId
                                    if (target == null || fid == null) {
                                        formError = "Choose a finished product."
                                    } else if (!state.canIssueProductionOutputToSalesFor(fid)) {
                                        formError = "Production supervisors and factory managers can only send output for their assigned factory."
                                    } else if (quantity <= 0.0) {
                                        formError = "Enter a positive quantity."
                                    } else {
                                        val sentQuantity = quantity
                                        val sentUnit = cleanUnit(target)
                                        state.issueProductionOutputToSales(
                                            factoryId = fid,
                                            itemId = target.id,
                                            quantity = sentQuantity,
                                            issueDate = issueDate,
                                            notes = notes.takeIf { it.isNotBlank() },
                                        ) { error ->
                                            formError = error
                                            if (error == null) {
                                                formSuccess = "Production output sent to sales: " +
                                                    "${formatQuantity(sentQuantity)} $sentUnit."
                                                quantityText = ""
                                                notes = ""
                                                issueDate = todayIsoDate()
                                            }
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                                enabled = !state.isSaving,
                            ) { Text("Send output to sales (pending approval)") }
                        }
                    }
                }
            }
        }

        item {
            Spacer(Modifier.height(8.dp))
            ProductionToSalesReceiptsSection(state)
        }
    }
}

/** Sales Manager: available production output balance (approved receipts). */
@Composable
fun SalesProductionOutputScreen(state: BakeryAppState) {
    LaunchedEffect(state.selectedFactoryId) {
        state.refreshProductionToSales()
    }
    BakeryLazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Spacer(Modifier.height(8.dp))
            ProductionToSalesBalanceSection(state)
        }
    }
}

/** Sales Manager: pending + approved production -> sales receipts with Approve. */
@Composable
fun SalesProductionReceiptsScreen(state: BakeryAppState) {
    LaunchedEffect(state.selectedFactoryId) {
        state.refreshProductionToSales()
    }
    BakeryLazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Spacer(Modifier.height(8.dp))
            ProductionToSalesReceiptsSection(state)
        }
    }
}

/** Clean quantity unit (never a packaging container label such as "20L gallon"). */
private fun cleanUnit(item: Item): String =
    item.unit.trim().ifBlank { "units" }

@Composable
internal fun ProductionToSalesBalanceSection(state: BakeryAppState) {
    Column {
        Text(
            "Available production output balance",
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            "Finished production output approved into the Sales Manager's balance.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        if (state.productionToSalesBalances.isEmpty()) {
            Text(
                "No approved production output yet.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            state.productionToSalesBalances.forEach { balance ->
                SurfaceCard(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                    ),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "${balance.itemCode} - ${balance.itemName}",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Text(
                                "Available to sales",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            "${formatQuantity(balance.quantity)} ${balance.itemUnit}",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun ProductionToSalesReceiptsSection(state: BakeryAppState) {
    var actionError by remember { mutableStateOf<String?>(null) }
    Column {
        Text(
            "Production to sales receipts (${state.productionToSalesIssues.size})",
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            "The production supervisor, assigned factory manager and Sales Manager see the same receipt number.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(4.dp))
        ErrorBanner(actionError, onDismiss = { actionError = null })
        if (state.productionToSalesIssues.isEmpty()) {
            Spacer(Modifier.height(8.dp))
            EmptyState("No production output sent to sales yet.")
        } else {
            state.productionToSalesIssues.forEach { issue ->
                ProductionToSalesReceiptCard(
                    issue = issue,
                    canApprove = state.canApproveProductionOutputToSales,
                    isSaving = state.isSaving,
                    onApprove = {
                        state.approveProductionToSalesIssue(issue.issueId) { error ->
                            actionError = error
                        }
                    },
                )
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun ProductionToSalesReceiptCard(
    issue: ProductionToSalesIssue,
    canApprove: Boolean,
    isSaving: Boolean,
    onApprove: () -> Unit,
) {
    val pending = issue.status == "pending"
    val unit = issue.unit?.takeIf { it.isNotBlank() } ?: issue.itemUnit
    SurfaceCard(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        issue.issueNumber,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        "${issue.itemCode} - ${issue.itemName}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        "${issue.sendingDestination}  \u2192  ${issue.receivingDestination}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        "${formatQuantity(issue.quantity)} $unit",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                    StatusPill(
                        text = if (pending) "Pending" else "Approved",
                        tone = if (pending) StatusTone.WARNING else StatusTone.POSITIVE,
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Sent by ${receiptActorLabel(issue.issuedByName, issue.issuedByRole)}" +
                    " on ${issue.issueDate}",
                style = MaterialTheme.typography.bodySmall,
            )
            val approvedAt = issue.approvedAt
            if (approvedAt != null) {
                Text(
                    text = "Approved by ${receiptActorLabel(issue.approvedByName, issue.approvedByRole)}" +
                        " on ${approvedAt.take(10)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
            cleanPackagingNoteText(issue.notes)?.let { note ->
                Text(
                    text = "Note: $note",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (pending && canApprove) {
                Spacer(Modifier.height(8.dp))
                BakeryButton(
                    onClick = onApprove,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isSaving,
                ) { Text("Approve receipt") }
            }
        }
    }
}
