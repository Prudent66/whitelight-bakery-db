package com.whitelight.bakery.ui

import androidx.compose.foundation.layout.Column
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
import com.whitelight.bakery.shared.BakeryRole
import com.whitelight.bakery.state.BakeryAppState

/** Settings destination: account identity, quick destination shortcuts and sign out. */
@Composable
fun SettingsScreen(
    state: BakeryAppState,
    destinations: List<String>,
    onOpenDestination: (String) -> Unit,
    onSignOut: () -> Unit,
) {
    val roleLabel = (state.role ?: BakeryRole.STORE_KEEPER).name
        .lowercase()
        .replace('_', ' ')
        .replaceFirstChar { it.uppercase() }

    BakeryScrollableColumn(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
        PageHeader(
            eyebrow = "Account",
            title = "Settings",
            subtitle = "Your identity, access and shortcuts.",
            action = { StatusPill(roleLabel, StatusTone.INFO) },
        )

        InfoCard(
            title = "Signed in as",
            value = state.email ?: "unknown",
            subtitle = "Name: ${state.displayName ?: "not set"}",
        )

        Spacer(Modifier.height(12.dp))
        SectionTitle("Quick access")
        SurfaceCard(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                destinations.filter { it != "Settings" }.forEach { destination ->
                    TextButton(
                        onClick = { onOpenDestination(destination) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(destination, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        SectionTitle("Session")
        SurfaceCard(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                TextButton(onClick = onSignOut, modifier = Modifier.fillMaxWidth()) {
                    Text("Sign out", modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}
