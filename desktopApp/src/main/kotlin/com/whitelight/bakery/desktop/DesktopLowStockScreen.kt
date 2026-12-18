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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.whitelight.bakery.shared.formatWholeQuantity
import com.whitelight.bakery.shared.stockBalanceText

/** Capped low-stock alerts across all accessible factories. */
@Composable
fun DesktopLowStockScreen(state: DesktopAppState) {
    BakeryLazyColumn(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Text("Low stock alerts (${state.lowStockAlerts.size})", style = MaterialTheme.typography.titleLarge, color = DesktopPrimary)
            Spacer(Modifier.height(12.dp))
        }
        if (state.lowStockAlerts.isEmpty()) {
            item { DesktopEmptyState("No items at or below their reorder threshold.") }
        } else {
            items(state.lowStockAlerts, key = { "${it.factoryId}-${it.warehouseId}-${it.itemId}" }) { alert ->
                DesktopSurfaceCard(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer, contentColor = DesktopPrimary),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                ) {
                    Row(modifier = Modifier.padding(16.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${alert.itemCode} - ${alert.itemName}", style = MaterialTheme.typography.titleMedium, color = DesktopPrimary)
                            Text("${alert.factoryCode}  |  ${alert.warehouseCode}", style = MaterialTheme.typography.bodySmall, color = DesktopPrimary)
                        }
                        val alertItem = state.items.firstOrNull { it.id == alert.itemId }
                        Text(
                            text = if (alertItem != null) {
                                "${stockBalanceText(alertItem, alert.quantity)} / " +
                                    stockBalanceText(alertItem, alert.reorderThreshold)
                            } else {
                                "${formatWholeQuantity(alert.quantity)} / " +
                                    formatWholeQuantity(alert.reorderThreshold)
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = DesktopPrimary,
                        )
                    }
                }
            }
        }
    }
}
