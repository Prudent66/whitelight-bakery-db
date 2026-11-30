package com.whitelight.bakery.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.whitelight.bakery.state.BakeryAppState
import com.whitelight.bakery.theme.BrandPrimary
import com.whitelight.bakery.theme.Warning

/** Shown immediately after sign-in for accounts not yet approved by the owner. */
@Composable
fun AwaitingApprovalScreen(state: BakeryAppState) {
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
                StatusPill("Pending owner approval", StatusTone.WARNING)
                Spacer(Modifier.height(16.dp))
                Text(
                    text = "Awaiting Owner Approval",
                    style = MaterialTheme.typography.headlineSmall,
                    color = BrandPrimary,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "Your account (${state.email ?: "this account"}) is registered but has not been approved yet. " +
                        "An owner must assign your role and factory before you can see bakery data.",
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(24.dp))
                Button(onClick = { state.signOut {} }) { Text("Sign out") }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Nothing else is visible until approval is complete.",
            style = MaterialTheme.typography.bodySmall,
            color = Warning,
        )
    }
}
