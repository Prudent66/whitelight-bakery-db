package com.whitelight.bakery.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.whitelight.bakery.shared.LedgerPeriodSummary
import com.whitelight.bakery.shared.formatQuantity
import com.whitelight.bakery.shared.monthlyLedgerSummaries
import com.whitelight.bakery.shared.receiptActorLabel
import com.whitelight.bakery.shared.signedStockQuantityText
import com.whitelight.bakery.shared.stockBalanceText
import com.whitelight.bakery.shared.stockItemName
import com.whitelight.bakery.shared.weeklyLedgerSummaries
import kotlin.math.abs

/** Append-only stock movement ledger for the selected scope. */
@Composable
fun DesktopLedgerScreen(state: DesktopAppState) {
    if (!state.canUseStockModule) {
        BakeryScrollableColumn(modifier = Modifier.fillMaxSize().padding(32.dp)) {
            DesktopEmptyState("The stock ledger is available to the owner, factory manager and store keeper.")
        }
        return
    }
    var movementDateFilter by remember { mutableStateOf("") }
    val visibleEntries = state.ledger.filter { entry ->
        movementDateFilter.isBlank() || entry.createdAt?.take(10) == movementDateFilter
    }

    fun itemName(id: String): String =
        state.items.firstOrNull { it.id == id }?.let { stockItemName(it) } ?: id.take(8)

    fun warehouseLabel(id: String): String =
        state.warehouses.firstOrNull { it.id == id }?.code ?: id.take(8)

    BakeryLazyColumn(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Column {
                Text("Stock ledger (last ${visibleEntries.size})", style = MaterialTheme.typography.titleLarge, color = DesktopPrimary)
                Spacer(Modifier.height(8.dp))
                Text("Append-only: corrections are posted as new adjustment movements.", style = MaterialTheme.typography.bodyMedium, color = DesktopPrimary)
                Spacer(Modifier.height(12.dp))
                DesktopStockMovementEntryCard(state)
                Spacer(Modifier.height(12.dp))
                DesktopDatePickerField(
                    value = movementDateFilter,
                    onValueChange = { movementDateFilter = it },
                    label = "Movement date filter",
                    modifier = Modifier.fillMaxWidth(),
                    allowClear = true,
                )
                Spacer(Modifier.height(12.dp))
            }
        }
        if (visibleEntries.isEmpty()) {
            item {
                DesktopEmptyState(
                    if (movementDateFilter.isBlank()) "No stock movements recorded yet."
                    else "No stock movements recorded on $movementDateFilter.",
                )
            }
        }
        items(visibleEntries, key = { it.id }) { entry ->
                DesktopSurfaceCard(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = DesktopWhite),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                ) {
                    Row(modifier = Modifier.padding(16.dp)) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(itemName(entry.itemId), style = MaterialTheme.typography.titleMedium, color = DesktopPrimary)
                            Text(
                                text = "${entry.movementType}  |  ${warehouseLabel(entry.warehouseId)}  |  ${entry.createdAt?.take(10) ?: ""}",
                                style = MaterialTheme.typography.bodySmall,
                                color = DesktopPrimary,
                            )
                            if (entry.createdByName != null || entry.createdByRole != null) {
                                Text(
                                    text = "By ${receiptActorLabel(entry.createdByName, entry.createdByRole)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = DesktopMuted,
                                )
                            }
                        }
                        Column {
                            Text(
                                text = state.items.firstOrNull { it.id == entry.itemId }
                                    ?.let { signedStockQuantityText(it, entry.quantityChange) }
                                    ?: "${entry.quantityChange}",
                                style = MaterialTheme.typography.titleMedium,
                                color = DesktopPrimary,
                            )
                            Text(
                                text = state.items.firstOrNull { it.id == entry.itemId }
                                    ?.let { "Balance ${stockBalanceText(it, entry.balanceAfter)}" }
                                    ?: "Balance ${entry.balanceAfter}",
                                style = MaterialTheme.typography.bodySmall,
                                color = DesktopPrimary,
                            )
                            if (entry.unitCost > 0.0) {
                                Text(
                                    text = "Total cost ${money(abs(entry.quantityChange) * entry.unitCost)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.secondary,
                                )
                            }
                        }
                    }
                }
        }
        item {
            Column(modifier = Modifier.padding(top = 12.dp)) {
                DesktopLedgerSummarySection(
                    title = "Weekly summary",
                    summaries = weeklyLedgerSummaries(visibleEntries),
                )
                Spacer(Modifier.height(12.dp))
                DesktopLedgerSummarySection(
                    title = "Monthly summary",
                    summaries = monthlyLedgerSummaries(visibleEntries),
                )
            }
        }
    }
}

/** Width below which the In / Out / Net stat columns stack instead of sitting in a row. */
private val DESKTOP_LEDGER_SUMMARY_COMPACT_WIDTH = 520.dp

/** Weekly / Monthly In-Out-Net totals for the currently visible ledger entries. */
@Composable
private fun DesktopLedgerSummarySection(title: String, summaries: List<LedgerPeriodSummary>) {
    if (summaries.isEmpty()) return
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(text = title, style = MaterialTheme.typography.titleMedium, color = DesktopPrimary)
        Spacer(Modifier.height(8.dp))
        summaries.forEach { summary ->
            DesktopSurfaceCard(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = DesktopWhite),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "${summary.periodLabel} (${summary.transactionCount} movements)",
                        style = MaterialTheme.typography.titleSmall,
                        color = DesktopPrimary,
                    )
                    Spacer(Modifier.height(10.dp))
                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                        if (maxWidth < DESKTOP_LEDGER_SUMMARY_COMPACT_WIDTH) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                DesktopLedgerStatColumn("In", summary.totalInQty, summary.totalInAmount)
                                DesktopLedgerStatColumn("Out", summary.totalOutQty, summary.totalOutAmount)
                                DesktopLedgerStatColumn("Net", summary.netQty, summary.netAmount)
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                DesktopLedgerStatColumn("In", summary.totalInQty, summary.totalInAmount, Modifier.weight(1f))
                                DesktopLedgerStatColumn("Out", summary.totalOutQty, summary.totalOutAmount, Modifier.weight(1f))
                                DesktopLedgerStatColumn("Net", summary.netQty, summary.netAmount, Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

/** One labelled stat block: label, quantity and amount for a single side of the ledger. */
@Composable
private fun DesktopLedgerStatColumn(
    label: String,
    qty: Double,
    amount: Double,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = DesktopMuted,
        )
        Text(
            text = formatQuantity(qty),
            style = MaterialTheme.typography.titleMedium,
            color = DesktopPrimary,
        )
        Text(
            text = money(amount),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.secondary,
            textAlign = TextAlign.End,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
