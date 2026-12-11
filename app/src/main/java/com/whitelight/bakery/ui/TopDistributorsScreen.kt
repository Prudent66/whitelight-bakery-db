package com.whitelight.bakery.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.whitelight.bakery.state.BakeryAppState

/** Owner/factory view of top distributors by delivered sales value. */
@Composable
fun TopDistributorsScreen(state: BakeryAppState) {
    BakeryLazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Text(
                text = "Ranked by delivered sales value (top 10)",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        }
        if (state.topDistributors.isEmpty()) {
            item { EmptyState("No delivered distributor sales yet.") }
        } else {
            itemsIndexed(state.topDistributors) { index, distributor ->
                    SurfaceCard(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    ) {
                        Row(modifier = Modifier.padding(16.dp)) {
                            Text("${index + 1}.", style = MaterialTheme.typography.titleMedium)
                            Column(modifier = Modifier.weight(1f).padding(start = 8.dp)) {
                                Text(
                                    text = "${distributor.customerCode} - ${distributor.customerName}",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    text = "Paid ${money(distributor.paid)}  |  Outstanding ${money(distributor.outstanding)}",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            Text(money(distributor.deliveredValue), style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            }
        }
}
