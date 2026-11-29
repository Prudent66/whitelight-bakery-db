package com.whitelight.bakery.desktop

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

private val FROZEN_FACTORIES = listOf(
    "Gombe Factory 1",
    "Gombe Factory 2",
    "Kano Factory",
    "Yola Factory",
    "Abuja Factory 1",
    "Abuja Factory 2",
    "Maiduguri Factory",
)

/** Reached only through OwnerAccessGate when the current role is OWNER. */
@Composable
fun OwnerDashboardScreen() {
    Surface(modifier = Modifier.fillMaxSize(), color = DesktopBackground) {
        Column(modifier = Modifier.padding(48.dp)) {
            Text(
                text = "Owner Dashboard",
                style = MaterialTheme.typography.headlineLarge,
                color = DesktopPrimary,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "All ${FROZEN_FACTORIES.size} factories are visible to the owner role.",
                style = MaterialTheme.typography.bodyLarge,
                color = DesktopPrimary,
            )
            Spacer(Modifier.height(24.dp))
            FROZEN_FACTORIES.forEach { factory ->
                Text(
                    text = factory,
                    style = MaterialTheme.typography.bodyMedium,
                    color = DesktopPrimary,
                )
            }
        }
    }
}
