package com.whitelight.bakery.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.whitelight.bakery.shared.cleanIssueQuantityText
import com.whitelight.bakery.shared.cleanPackagingNoteText
import com.whitelight.bakery.shared.formatWholeQuantity
import com.whitelight.bakery.shared.itemPickerLabel
import com.whitelight.bakery.shared.packagingBaseQuantity
import com.whitelight.bakery.shared.packagingSpecFor
import com.whitelight.bakery.shared.packagingUnitLabel
import com.whitelight.bakery.shared.receiptActorLabel
import com.whitelight.bakery.shared.stockBalanceText
import com.whitelight.bakery.shared.stockDisplayWholeQuantity
import com.whitelight.bakery.shared.stockUnitLabel

/**
 * Desktop owner view of the store -> production raw material flow (023).
 * The owner may both issue and approve; the production balance stays separate
 * from the store warehouse balance.
 */
@Composable
fun DesktopProductionMaterialsScreen(state: DesktopAppState) {
    val factoryId = state.selectedFactoryId
    var itemId by remember { mutableStateOf<String?>(null) }
    var warehouseId by remember { mutableStateOf<String?>(null) }
    var quantityText by remember { mutableStateOf("") }
    var issueDate by remember { mutableStateOf(desktopTodayIsoDate()) }
    var notes by remember { mutableStateOf("") }
    var formError by remember { mutableStateOf<String?>(null) }
    var actionError by remember { mutableStateOf<String?>(null) }
    var rejectReasons by remember { mutableStateOf<Map<String, String>>(emptyMap()) }

    // Pull the latest pending queue whenever the tab opens or the factory changes.
    LaunchedEffect(state.selectedFactoryId) {
        state.refreshProductionMaterials()
    }

    val rawItems = state.items.filter { it.kind == "raw_material" }
    val selectedItem = rawItems.firstOrNull { it.id == itemId }
    val selectedSpec = selectedItem?.let { packagingSpecFor(it) }
    val factoryWarehouses = if (factoryId == null) {
        emptyList()
    } else {
        state.warehouses.filter { it.factoryId == factoryId }
    }
    val defaultWarehouse = factoryWarehouses.firstOrNull { it.isMain } ?: factoryWarehouses.firstOrNull()
    val effectiveWarehouseId = warehouseId ?: defaultWarehouse?.id
    val storeBase = if (selectedItem != null && effectiveWarehouseId != null) {
        state.balances
            .filter { it.warehouseId == effectiveWarehouseId && it.itemId == selectedItem.id }
            .sumOf { it.quantity }
    } else {
        0.0
    }
    val storeWhole = selectedItem?.let { stockDisplayWholeQuantity(it, storeBase) } ?: 0L
    val wholeCount = quantityText.toLongOrNull() ?: 0L
    val baseQuantity = if (selectedItem != null && selectedSpec != null) {
        packagingBaseQuantity(selectedSpec, wholeCount.toDouble())
    } else {
        0.0
    }
    val maxUnitLabel = selectedItem?.let { stockUnitLabel(it) } ?: "units"
    val quantityFieldLabel = selectedSpec?.let { spec ->
        "${spec.quantityHeader} (max $storeWhole $maxUnitLabel)"
    } ?: "Whole quantity"

    fun factoryLabel(id: String): String =
        state.factories.firstOrNull { it.id == id }?.code ?: id.take(8)

    fun itemFor(id: String) = state.items.firstOrNull { it.id == id }

    fun issueQuantityText(itemId: String, baseQty: Double, unit: String): String {
        val item = itemFor(itemId)
        return item?.let { cleanIssueQuantityText(it, baseQty) }
            ?: "${formatWholeQuantity(baseQty)} $unit"
    }

    val statusLabel: (String) -> String = { status ->
        when (status) {
            "pending_approval" -> "Pending approval"
            "approved" -> "Approved"
            "rejected" -> "Rejected"
            else -> status.replace('_', ' ')
        }
    }

    BakeryLazyColumn(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (state.canApproveProductionMaterials) {
            item {
                Column {
                    Text(
                        "Production raw material available",
                    style = MaterialTheme.typography.titleLarge,
                    color = DesktopPrimary,
                )
                Text(
                    "Only raw materials issued by the store and approved by the " +
                        "production supervisor are available to production batches.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = DesktopPrimary,
                )
                Spacer(Modifier.height(8.dp))
                if (state.productionMaterialBalances.isEmpty()) {
                    Text(
                        "No approved production raw materials yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = DesktopMuted,
                    )
                } else {
                    state.productionMaterialBalances.forEach { balance ->
                        val item = itemFor(balance.itemId)
                        DesktopSurfaceCard(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        "${balance.itemCode} - ${balance.itemName}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = DesktopPrimary,
                                    )
                                    Text(
                                        "Available to production",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = DesktopMuted,
                                    )
                                }
                                Text(
                                    item?.let { stockBalanceText(it, balance.quantity) }
                                        ?: "${formatWholeQuantity(balance.quantity)} ${balance.itemUnit}",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = DesktopPrimary,
                                )
                            }
                        }
                    }
                }
            }
            }
        }

        if (state.canIssueProductionMaterials) {
            item {
                Spacer(Modifier.height(8.dp))
                DesktopFormCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            "Issue raw material to production",
                            style = MaterialTheme.typography.titleMedium,
                            color = DesktopPrimary,
                        )
                        Text(
                            "Whole physical units only. Store stock is deducted after approval.",
                            style = MaterialTheme.typography.bodySmall,
                            color = DesktopMuted,
                        )
                        Spacer(Modifier.height(8.dp))
                        if (factoryId == null) {
                            Text(
                                "Select a factory in the switcher to issue raw materials.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = DesktopMuted,
                            )
                        } else if (!state.canIssueProductionMaterialsFor(factoryId)) {
                            Text(
                                "Store keepers and factory managers can only send raw materials for their assigned factory.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                            )
                        } else {
                            DesktopPickerMenu(
                                label = "Raw material",
                                options = rawItems.map { item ->
                                    item.id to itemPickerLabel(
                                        item,
                                        state.availableStock(item.id, factoryId),
                                    )
                                },
                                selectedId = itemId,
                                modifier = Modifier.fillMaxWidth(),
                                onSelect = { itemId = it; warehouseId = null },
                            )
                            Spacer(Modifier.height(8.dp))
                            DesktopPickerMenu(
                                label = "From store warehouse",
                                options = factoryWarehouses.map { it.id to "${it.code} (${it.name})" },
                                selectedId = effectiveWarehouseId,
                                modifier = Modifier.fillMaxWidth(),
                                onSelect = { warehouseId = it },
                            )
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = quantityText,
                                onValueChange = { value ->
                                    quantityText = value.filter { it.isDigit() }.take(9)
                                },
                                label = { Text(quantityFieldLabel) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            if (selectedItem != null) {
                                val issueUnitLabel = selectedSpec?.let { packagingUnitLabel(it) }
                                    ?: stockUnitLabel(selectedItem)
                                Text(
                                    text = "Store available: ${stockBalanceText(selectedItem, storeBase)}. " +
                                        "Issuing: $wholeCount $issueUnitLabel.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = DesktopMuted,
                                    modifier = Modifier.padding(top = 4.dp),
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            DesktopDatePickerField(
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
                            DesktopErrorCard(formError, onDismiss = { formError = null })
                            DesktopBakeryButton(
                                onClick = {
                                    val target = selectedItem
                                    val wh = effectiveWarehouseId
                                    if (target == null || wh == null) {
                                        formError = "Choose a raw material and a store warehouse."
                                    } else if (!state.canIssueProductionMaterialsFor(factoryId)) {
                                        formError = "Store keepers and factory managers can only send raw materials for their assigned factory."
                                    } else if (wholeCount <= 0L) {
                                        formError = "Enter a whole positive quantity."
                                    } else if (baseQuantity > storeBase) {
                                        formError = "Quantity exceeds the store available balance."
                                    } else {
                                        state.issueRawMaterialToProduction(
                                            factoryId = factoryId,
                                            warehouseId = wh,
                                            itemId = target.id,
                                            quantity = baseQuantity,
                                            issueDate = issueDate,
                                            notes = notes.takeIf { it.isNotBlank() },
                                        ) { error ->
                                            formError = error
                                            if (error == null) {
                                                quantityText = ""
                                                notes = ""
                                                issueDate = desktopTodayIsoDate()
                                            }
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                                enabled = !state.isSaving,
                            ) { Text("Send to production (pending approval)") }
                        }
                    }
                }
            }
        }

        item {
            Spacer(Modifier.height(8.dp))
            Text(
                "Store to production receipts (${state.productionMaterialIssues.size})",
                style = MaterialTheme.typography.titleLarge,
                color = DesktopPrimary,
            )
            Text(
                "The store keeper, production supervisor and assigned factory manager see the same receipt number.",
                style = MaterialTheme.typography.bodyMedium,
                color = DesktopMuted,
            )
            DesktopErrorCard(actionError, onDismiss = { actionError = null })
        }

        if (state.productionMaterialIssues.isEmpty()) {
            item { DesktopEmptyState("No raw material issues recorded yet.") }
        } else {
            items(state.productionMaterialIssues, key = { it.issueId }) { issue ->
                val pending = issue.status == "pending_approval"
                DesktopSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.Top) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    issue.issueNumber,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = DesktopPrimary,
                                )
                                Text(
                                    "${issue.itemCode} - ${issue.itemName}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = DesktopPrimary,
                                )
                                Text(
                                    "${factoryLabel(issue.factoryId)}  |  ${issue.issueDate}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = DesktopMuted,
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    issueQuantityText(issue.itemId, issue.quantity, issue.itemUnit),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = DesktopPrimary,
                                )
                                Text(
                                    statusLabel(issue.status),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = DesktopMuted,
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Issued by ${receiptActorLabel(issue.issuedByName, issue.issuedByRole)}" +
                                " on ${issue.issueDate}",
                            style = MaterialTheme.typography.bodySmall,
                            color = DesktopPrimary,
                        )
                        if (issue.approvedAt != null) {
                            Text(
                                text = "Approved by ${receiptActorLabel(issue.approvedByName, issue.approvedByRole)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = DesktopPrimary,
                            )
                        }
                        if (issue.rejectedAt != null) {
                            Text(
                                text = "Rejected by ${receiptActorLabel(issue.rejectedByName, issue.rejectedByRole)}" +
                                    (issue.rejectionReason?.let { ": $it" } ?: ""),
                                style = MaterialTheme.typography.bodySmall,
                                color = DesktopPrimary,
                            )
                        }
                        cleanPackagingNoteText(issue.notes)?.let { note ->
                            Text(
                                text = "Note: $note",
                                style = MaterialTheme.typography.bodySmall,
                                color = DesktopMuted,
                            )
                        }
                        if (pending && state.canApproveProductionMaterials) {
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = rejectReasons[issue.issueId].orEmpty(),
                                onValueChange = { value ->
                                    rejectReasons = rejectReasons + (issue.issueId to value)
                                },
                                label = { Text("Rejection reason (optional)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                DesktopBakeryButton(
                                    onClick = {
                                        state.approveProductionMaterialIssue(issue.issueId) { error ->
                                            actionError = error
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                    enabled = !state.isSaving,
                                ) { Text("Approve received quantity") }
                                TextButton(
                                    onClick = {
                                        state.rejectProductionMaterialIssue(
                                            issue.issueId,
                                            rejectReasons[issue.issueId]?.takeIf { it.isNotBlank() },
                                        ) { error ->
                                            actionError = error
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                    enabled = !state.isSaving,
                                ) { Text("Reject") }
                            }
                        }
                    }
                }
            }
        }
    }
}
