package com.whitelight.bakery.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Supplier directory with derived outstanding balances. */
@Composable
fun DesktopSuppliersScreen(state: DesktopAppState) {
    Column(modifier = Modifier.fillMaxSize().padding(32.dp)) {
        Text("Suppliers (${state.suppliers.size})", style = MaterialTheme.typography.titleLarge, color = DesktopPrimary)
        Spacer(Modifier.height(8.dp))
        Text("Outstanding = received goods value minus recorded payments.", style = MaterialTheme.typography.bodyMedium, color = DesktopPrimary)
        Spacer(Modifier.height(12.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(state.suppliers, key = { it.id }) { supplier ->
                val balance = state.supplierBalances.firstOrNull { it.supplierId == supplier.id }
                DesktopSurfaceCard(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = DesktopWhite),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                ) {
                    Row(modifier = Modifier.padding(16.dp)) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${supplier.code} - ${supplier.name}", style = MaterialTheme.typography.titleMedium, color = DesktopPrimary)
                            Text(
                                text = listOfNotNull(supplier.contactPerson, supplier.phone, supplier.email).joinToString("  |  "),
                                style = MaterialTheme.typography.bodySmall,
                                color = DesktopPrimary,
                            )
                        }
                        Column {
                            Text(money(balance?.outstanding ?: 0.0), style = MaterialTheme.typography.titleMedium, color = DesktopPrimary)
                            Text("Received ${money(balance?.receivedTotal ?: 0.0)}", style = MaterialTheme.typography.bodySmall, color = DesktopPrimary)
                            Text("Paid ${money(balance?.paidTotal ?: 0.0)}", style = MaterialTheme.typography.bodySmall, color = DesktopPrimary)
                        }
                    }
                }
            }
        }
    }
}
