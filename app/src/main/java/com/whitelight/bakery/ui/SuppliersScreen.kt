package com.whitelight.bakery.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import com.whitelight.bakery.state.BakeryAppState

/** Supplier directory with derived outstanding balances (no stored paid flag). */
@Composable
fun SuppliersScreen(state: BakeryAppState) {
    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Text(
            text = "${state.suppliers.size} supplier(s) in view",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 8.dp),
        )
        if (state.suppliers.isEmpty()) {
            EmptyState("No suppliers yet for this factory.")
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(state.suppliers, key = { it.id }) { supplier ->
                    val balance = state.supplierBalances.firstOrNull { it.supplierId == supplier.id }
                    SurfaceCard(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    ) {
                        Row(modifier = Modifier.padding(16.dp)) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${supplier.code}  -  ${supplier.name}",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    text = listOfNotNull(
                                        supplier.contactPerson,
                                        supplier.phone,
                                        supplier.email,
                                    ).joinToString("  |  "),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                Text(
                                    text = "Terms: ${supplier.paymentTermsDays} days" +
                                        if (supplier.isActive) "" else "  |  Inactive",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Column {
                                Text(
                                    text = "Outstanding",
                                    style = MaterialTheme.typography.labelSmall,
                                )
                                Text(
                                    text = money(balance?.outstanding ?: 0.0),
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    text = "Received ${money(balance?.receivedTotal ?: 0.0)}",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
