package com.whitelight.bakery.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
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
    val inheritedHeader = LocalPageHeader.current

    CompositionLocalProvider(
        LocalPageHeader provides {
            inheritedHeader?.invoke()
            SubTabRow(
                selectedTabIndex = tab.coerceAtMost(tabs.lastIndex),
                tabs = tabs,
                onSelect = { tab = it },
            )
            Spacer(Modifier.height(4.dp))
        },
    ) {
        when (tabs.getOrNull(tab)) {
            "Low Stock" -> LowStockScreen(state)
            "Audit" -> AuditLogScreen(state)
            else -> ReportsOverviewScreen(state)
        }
    }
}
