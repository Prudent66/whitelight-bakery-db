package com.whitelight.bakery.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.whitelight.bakery.shared.BakeryRole
import com.whitelight.bakery.state.BakeryAppState
import com.whitelight.bakery.theme.BrandPrimary

/** Landing view: identity, role and a quick, role-aware view of live counts. */
@Composable
fun HomeScreen(state: BakeryAppState) {
    val roleLabel = (state.role ?: BakeryRole.STORE_KEEPER).name
        .lowercase()
        .replace('_', ' ')
        .replaceFirstChar { it.uppercase() }
    val factoryLabel = if (state.selectedFactoryId == null) {
        "All factories"
    } else {
        state.factories.firstOrNull { it.id == state.selectedFactoryId }?.let { "${it.code} - ${it.name}" }
            ?: "Assigned factory"
    }

    BakeryScrollableColumn(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
        // Home is already highlighted in the bottom navigation bar, so the
        // redundant "Whitelight Bakery / Welcome" header is omitted here.
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
            Text(
                text = "Your bakery workspace is ready.",
                style = MaterialTheme.typography.titleMedium,
                color = BrandPrimary,
            )
            Spacer(Modifier.height(10.dp))
            StatusPill(roleLabel, StatusTone.INFO)
        }

        InfoCard(
            title = "Signed in as",
            value = state.email ?: "unknown",
            subtitle = "Scope: $factoryLabel",
        )

        Spacer(Modifier.height(12.dp))
        SectionTitle("At a glance")

        val overviewCards: List<@Composable () -> Unit> = listOf(
            { InfoCard("Staff", "${state.employees.size}", "employees in scope") },
            { InfoCard("Items", "${state.items.size}", "catalogue entries") },
            { InfoCard("Transfers", "${state.transfers.size}", "inter-factory movements") },
            { InfoCard("Sales orders", "${state.salesOrders.size}", "orders in scope") },
        )
        ResponsiveCardRow(cards = overviewCards)

        Spacer(Modifier.height(12.dp))
        SurfaceCard {
            Column(modifier = Modifier.padding(16.dp)) {
                StatusPill("Access", StatusTone.POSITIVE)
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Staff, attendance and payroll tools are available to owner, factory manager " +
                        "and accounts/payroll officer accounts. Your role ($roleLabel) " +
                        "can use the rest of the Whitelight Bakery Android app.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = BrandPrimary,
                )
            }
        }
    }
}
