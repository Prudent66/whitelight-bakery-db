package com.whitelight.bakery.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.unit.dp

/** Owner-only host. Wide windows get a persistent navigation pane beside the content. */
@Composable
fun DesktopOwnerScreen(state: DesktopAppState) {
    var tab by remember { mutableStateOf(0) }
    val tabs = listOf(
        "Overview", "Stock", "Ledger", "Transfers", "Purchasing",
        "Production", "Sales", "Reports", "Users", "Compliance",
    )

    DesktopTwoPane(
        navigation = {
            val scroll = rememberScrollState()
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    "Whitelight Bakery",
                    style = DesktopScriptStyle(
                        base = MaterialTheme.typography.titleMedium,
                        color = DesktopAccent,
                    ),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "Owner dashboard",
                    style = DesktopScriptStyle(
                        base = MaterialTheme.typography.titleLarge,
                        color = DesktopPrimary,
                    ),
                )
                Spacer(Modifier.height(12.dp))
                Row(modifier = Modifier.fillMaxWidth().horizontalScroll(scroll)) {
                    tabs.forEachIndexed { index, title ->
                        val selected = tab == index
                        TextButton(
                            onClick = { tab = index },
                            modifier = Modifier
                                .then(if (selected) Modifier.width(180.dp) else Modifier)
                                .background(
                                    if (selected) DesktopLightBlue else androidx.compose.ui.graphics.Color.Transparent,
                                    RoundedCornerShape(10.dp),
                                ),
                            colors = ButtonDefaults.textButtonColors(
                                contentColor = if (selected) DesktopPrimary else DesktopMuted,
                            ),
                        ) { Text(title) }
                    }
                }
                Spacer(Modifier.height(12.dp))
                DesktopStatusPill("Owner access", DesktopStatusTone.INFO)
            }
        },
        content = {
            Column(modifier = Modifier.fillMaxSize()) {
                when (tab) {
                    0 -> OwnerDashboardScreen(state)
                    1 -> DesktopStockScreen(state)
                    2 -> DesktopLedgerScreen(state)
                    3 -> DesktopTransferScreen(state)
                    4 -> DesktopPurchasingScreen(state)
                    5 -> DesktopProductionScreen(state)
                    6 -> DesktopSalesScreen(state)
                    7 -> DesktopReportsScreen(state)
                    8 -> DesktopUsersScreen(state)
                    9 -> DesktopComplianceScreen(state)
                }
            }
        },
    )
}
