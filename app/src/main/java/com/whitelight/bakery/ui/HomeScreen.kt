package com.whitelight.bakery.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.whitelight.bakery.shared.BakeryRole
import com.whitelight.bakery.state.BakeryAppState

/** The Android app remains open to all six roles; some roles just have no staff tools. */
@Composable
fun HomeScreen(state: BakeryAppState) {
    Column(modifier = Modifier.fillMaxSize().padding(24.dp)) {
        Text(
            text = "Welcome${state.displayName?.let { ", $it" } ?: ""}",
            style = MaterialTheme.typography.headlineSmall,
        )
        Text(
            text = "Signed in as ${state.email ?: "unknown"} (${state.role?.name ?: "unknown role"})",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(top = 8.dp),
        )
        Text(
            text = "Staff, attendance and payroll tools are available to owner, factory manager " +
                "and accounts/payroll officer accounts. Your role (${state.role ?: BakeryRole.STORE_KEEPER}) " +
                "can use the rest of the Whitelight Bakery Android app.",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(top = 16.dp),
        )
    }
}
