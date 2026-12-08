package com.whitelight.bakery.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.whitelight.bakery.state.BakeryAppState
import com.whitelight.bakery.theme.BrandPrimary
import com.whitelight.bakery.theme.Danger

/** Hard gate for accounts removed by the owner: no operational screens are reachable. */
@Composable
fun RemovedFromAppScreen(state: BakeryAppState) {
    var busy by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SurfaceCard(modifier = Modifier.widthIn(max = 520.dp)) {
            Column(
                modifier = Modifier.padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                StatusPill("Access removed", StatusTone.DANGER)
                Spacer(Modifier.height(16.dp))
                Text(
                    text = "Access Removed",
                    style = MaterialTheme.typography.headlineSmall,
                    color = BrandPrimary,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "Your access to the Whitelight Bakery app has been removed by the owner. " +
                        "No bakery screens are available. Contact the owner if you believe this is an error.",
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                )
                notice?.let { message ->
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = Danger,
                        textAlign = TextAlign.Center,
                    )
                }
                Spacer(Modifier.height(24.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(
                        onClick = {
                            if (!busy) {
                                busy = true
                                notice = null
                                state.refreshAccess { message ->
                                    busy = false
                                    notice = message
                                }
                            }
                        },
                        enabled = !busy,
                    ) { Text(if (busy) "Checking..." else "Check again") }
                    TextButton(onClick = { state.signOut {} }) { Text("Sign out") }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "If the owner just restored you, tap Check again. Otherwise sign out and sign back in.",
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
