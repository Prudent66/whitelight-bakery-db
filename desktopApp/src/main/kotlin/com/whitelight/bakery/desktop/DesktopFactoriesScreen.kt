package com.whitelight.bakery.desktop

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Factory scope selector and site list for the desktop owner dashboard. */
@Composable
fun DesktopFactoriesScreen(state: DesktopAppState) {
    BakeryScrollableColumn(modifier = Modifier.fillMaxWidth()) {
        DesktopPageHeader(
            eyebrow = "Sites",
            title = "Factories",
            subtitle = "Choose the factory scope used by the operational modules.",
        )

        if (state.factories.isEmpty()) {
            DesktopEmptyState("No factories are available for this account yet.")
        } else {
            state.factories.forEach { factory ->
                val selected = factory.id == state.selectedFactoryId
                DesktopSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "${factory.code} - ${factory.name}",
                                style = MaterialTheme.typography.titleMedium,
                                color = DesktopPrimary,
                            )
                            Text(
                                if (factory.isActive) "Active" else "Inactive",
                                style = MaterialTheme.typography.bodySmall,
                                color = DesktopMuted,
                            )
                        }
                        if (selected) {
                            DesktopStatusPill("Selected", DesktopStatusTone.INFO)
                        } else {
                            TextButton(onClick = { state.selectFactory(factory.id) }) {
                                Text("Select")
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
            if (state.selectedFactoryId != null) {
                Spacer(Modifier.height(4.dp))
                TextButton(onClick = { state.selectFactory(null) }) {
                    Text("Show all factories")
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "Selected scope: " + (state.selectedFactoryId?.let { id ->
                state.factories.firstOrNull { it.id == id }?.let { "${it.code} - ${it.name}" }
            } ?: "All factories"),
            style = MaterialTheme.typography.bodySmall,
            color = DesktopMuted,
        )
        Spacer(Modifier.height(12.dp))
    }
}
