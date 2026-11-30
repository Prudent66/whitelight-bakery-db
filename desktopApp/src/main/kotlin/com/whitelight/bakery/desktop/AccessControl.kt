package com.whitelight.bakery.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.whitelight.bakery.shared.BakeryRole

/** Desktop entry guard: only a signed-in OWNER reaches the dashboard. */
@Composable
fun OwnerAccessGate(
    role: BakeryRole?,
    onSignOut: () -> Unit,
    content: @Composable () -> Unit,
) {
    if (role == BakeryRole.OWNER) {
        content()
    } else {
        AccessDeniedScreen(role, onSignOut)
    }
}

@Composable
private fun AccessDeniedScreen(role: BakeryRole?, onSignOut: () -> Unit) {
    val roleLabel = role?.name?.lowercase()?.replace('_', ' ')
        ?: "not signed in / unknown"
    Surface(modifier = Modifier.fillMaxSize(), color = DesktopBackground) {
        Column(
            modifier = Modifier.fillMaxSize().padding(48.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            DesktopSurfaceCard(modifier = Modifier.widthIn(max = 560.dp)) {
                Column(
                    modifier = Modifier.padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    DesktopStatusPill("Owner only", DesktopStatusTone.DANGER)
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = "Owner access only",
                        style = MaterialTheme.typography.headlineMedium,
                        color = DesktopPrimary,
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = "The desktop dashboard is available to the owner role only. " +
                            "Your role ($roleLabel) can use the Whitelight Bakery Android app instead.",
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center,
                        color = DesktopPrimary,
                    )
                    Spacer(Modifier.height(24.dp))
                    Button(onClick = onSignOut) { Text("Sign out") }
                }
            }
        }
    }
}
