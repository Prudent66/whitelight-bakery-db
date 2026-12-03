package com.whitelight.bakery.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.whitelight.bakery.state.BakeryAppState

/** Dedicated quick-access destination for switching the active factory scope. */
@Composable
fun FactoriesScreen(state: BakeryAppState) {
    BakeryScrollableColumn(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
        PageHeader(
            eyebrow = "Workspace",
            title = "Factories",
            subtitle = if (state.isOwner) {
                "Select a site to scope every screen, or view all factories."
            } else {
                "Your account is scoped to the factory assigned by the owner."
            },
            action = { StatusPill("${state.factories.size} sites", StatusTone.INFO) },
        )

        if (state.isOwner) {
            SurfaceCard(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Active scope", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    FactorySwitcher(
                        factories = state.factories,
                        selectedId = state.selectedFactoryId,
                        isOwner = true,
                        onSelect = { state.selectFactory(it) },
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        SectionTitle("Sites")
        if (state.factories.isEmpty()) {
            EmptyState("No factories are available for this account yet.")
        } else {
            state.factories.forEach { factory ->
                val selected = factory.id == state.selectedFactoryId
                SurfaceCard(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${factory.code} - ${factory.name}", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = if (factory.isActive) "Active" else "Inactive",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (selected) {
                            StatusPill("Selected", StatusTone.INFO)
                        } else if (state.isOwner) {
                            TextButton(onClick = { state.selectFactory(factory.id) }) {
                                Text("Select")
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}
