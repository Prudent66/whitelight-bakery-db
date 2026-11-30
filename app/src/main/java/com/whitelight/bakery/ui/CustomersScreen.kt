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

/** Customer/distributor directory with derived balances and credit limits. */
@Composable
fun CustomersScreen(state: BakeryAppState) {
    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Text(
            text = "${state.customers.size} customer(s) in view",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 8.dp),
        )
        if (state.customers.isEmpty()) {
            EmptyState("No customers yet for this factory.")
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(state.customers, key = { it.id }) { customer ->
                    val balance = state.customerBalances.firstOrNull { it.customerId == customer.id }
                    SurfaceCard(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    ) {
                        Row(modifier = Modifier.padding(16.dp)) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${customer.code}  -  ${customer.name}" +
                                        if (customer.isDistributor) "  [Distributor]" else "",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    text = customer.customerType +
                                        (customer.phone?.let { "  |  $it" } ?: ""),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                Text(
                                    text = "Credit limit ${money(customer.creditLimit)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Column {
                                Text("Outstanding", style = MaterialTheme.typography.labelSmall)
                                Text(
                                    text = money(balance?.outstanding ?: 0.0),
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    text = "Delivered ${money(balance?.deliveredTotal ?: 0.0)}",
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
