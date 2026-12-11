package com.whitelight.bakery.desktop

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

/** Owner-only reporting host: company + per-factory overview, alerts and audit. */
@Composable
fun DesktopReportsScreen(state: DesktopAppState) {
    var tab by remember { mutableStateOf(0) }
    val tabs = listOf("Overview", "Low Stock", "Audit")
    val inheritedHeader = LocalDesktopPageHeader.current

    CompositionLocalProvider(
        LocalDesktopPageHeader provides {
            inheritedHeader?.invoke()
            DesktopSubTabRow(selectedTabIndex = tab, tabs = tabs, onSelect = { tab = it })
            Spacer(Modifier.height(8.dp))
        },
    ) {
        when (tabs.getOrNull(tab)) {
            "Low Stock" -> DesktopLowStockScreen(state)
            "Audit" -> DesktopAuditLogScreen(state)
            else -> DesktopReportsOverviewScreen(state)
        }
    }
}
