package com.whitelight.bakery.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.whitelight.bakery.state.BakeryAppState

/** Role-appropriate reports; the audit trail tab is owner-only. */
@Composable
fun ReportsScreen(state: BakeryAppState) {
    val tabs = buildList {
        add("Overview")
        add("Low Stock")
        if (state.isOwner) add("Audit")
    }
    var tab by remember { mutableStateOf(0) }

    Column(modifier = Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = tab.coerceAtMost(tabs.lastIndex)) {
            tabs.forEachIndexed { index, title ->
                Tab(
                    selected = tab == index,
                    onClick = { tab = index },
                    text = { Text(title) },
                )
            }
        }
        when (tabs.getOrNull(tab)) {
            "Low Stock" -> LowStockScreen(state)
            "Audit" -> AuditLogScreen(state)
            else -> ReportsOverviewScreen(state)
        }
    }
}
