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

/** Customer/distributor directory with derived balances. */
@Composable
fun DesktopCustomersScreen(state: DesktopAppState) {
    Column(modifier = Modifier.fillMaxSize().padding(32.dp)) {
        Text("Customers (${state.customers.size})", style = MaterialTheme.typography.titleLarge, color = DesktopPrimary)
        Spacer(Modifier.height(8.dp))
        Text("Distributors are flagged; outstanding is delivered value minus recorded payments.", style = MaterialTheme.typography.bodyMedium, color = DesktopPrimary)
        Spacer(Modifier.height(12.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(state.customers, key = { it.id }) { customer ->
                val balance = state.customerBalances.firstOrNull { it.customerId == customer.id }
                DesktopSurfaceCard(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = DesktopWhite),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                ) {
                    Row(modifier = Modifier.padding(16.dp)) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "${customer.code} - ${customer.name}" + if (customer.isDistributor) " [Distributor]" else "",
                                style = MaterialTheme.typography.titleMedium,
                                color = DesktopPrimary,
                            )
                            Text(
                                text = customer.customerType + "  |  Credit limit ${money(customer.creditLimit)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = DesktopPrimary,
                            )
                        }
                        Column {
                            Text(money(balance?.outstanding ?: 0.0), style = MaterialTheme.typography.titleMedium, color = DesktopPrimary)
                            Text("Delivered ${money(balance?.deliveredTotal ?: 0.0)}", style = MaterialTheme.typography.bodySmall, color = DesktopPrimary)
                        }
                    }
                }
            }
        }
    }
}
