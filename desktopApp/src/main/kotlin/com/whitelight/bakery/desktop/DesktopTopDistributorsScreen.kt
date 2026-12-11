package com.whitelight.bakery.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Top distributors by delivered sales value. */
@Composable
fun DesktopTopDistributorsScreen(state: DesktopAppState) {
    BakeryLazyColumn(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Text("Top distributors (${state.topDistributors.size})", style = MaterialTheme.typography.titleLarge, color = DesktopPrimary)
            Spacer(Modifier.height(8.dp))
            Text("Ranked by delivered value; payments never auto-close an order.", style = MaterialTheme.typography.bodyMedium, color = DesktopPrimary)
            Spacer(Modifier.height(12.dp))
        }
        if (state.topDistributors.isEmpty()) {
            item { DesktopEmptyState("No delivered distributor sales yet.") }
        } else {
            itemsIndexed(state.topDistributors) { index, distributor ->
                DesktopSurfaceCard(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = DesktopWhite),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                ) {
                    Row(modifier = Modifier.padding(16.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Text("${index + 1}.", style = MaterialTheme.typography.titleMedium, color = DesktopPrimary)
                        Column(modifier = Modifier.weight(1f).padding(start = 8.dp)) {
                            Text("${distributor.customerCode} - ${distributor.customerName}", style = MaterialTheme.typography.titleMedium, color = DesktopPrimary)
                            Text("Paid ${money(distributor.paid)}  |  Outstanding ${money(distributor.outstanding)}", style = MaterialTheme.typography.bodySmall, color = DesktopPrimary)
                        }
                        Text(money(distributor.deliveredValue), style = MaterialTheme.typography.titleMedium, color = DesktopPrimary)
                    }
                }
            }
        }
    }
}
