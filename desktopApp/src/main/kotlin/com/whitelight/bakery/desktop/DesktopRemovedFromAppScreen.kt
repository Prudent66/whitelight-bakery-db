package com.whitelight.bakery.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** Hard gate for accounts removed by the owner. */
@Composable
fun DesktopRemovedFromAppScreen(state: DesktopAppState) {
    Surface(modifier = Modifier.fillMaxSize(), color = DesktopBackground) {
        Column(
            modifier = Modifier.fillMaxSize().padding(48.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            DesktopSurfaceCard(
                colors = CardDefaults.cardColors(containerColor = DesktopLightBlue, contentColor = DesktopPrimary),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            ) {
                Column(
                    modifier = Modifier.width(460.dp).padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    DesktopStatusPill("Access removed", DesktopStatusTone.DANGER)
                    Spacer(Modifier.height(16.dp))
                    Text("Access Removed", style = MaterialTheme.typography.headlineMedium, color = DesktopPrimary)
                    Spacer(Modifier.height(16.dp))
                    Text(
                        "Your access to the Whitelight Bakery app has been removed by the owner. " +
                            "No dashboard screens are available. Contact the owner if you believe this is an error.",
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center,
                        color = DesktopPrimary,
                    )
                    Spacer(Modifier.height(24.dp))
                    Button(onClick = { state.signOut {} }) { Text("Sign out") }
                }
            }
        }
    }
}
