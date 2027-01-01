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

/** Owner-only production tab host. */
@Composable
fun DesktopProductionScreen(state: DesktopAppState, initialTab: String? = null) {
    val tabs = buildList {
        add("Recipes")
        add("Raw Materials")
        add("Batches")
        add("Outputs")
        add("Waste")
        // Production -> sales handoff only for the roles that take part in it.
        if (state.canIssueProductionOutputToSales || state.canApproveProductionOutputToSales) {
            add("Sales Handoff")
        }
    }
    var tab by remember(initialTab) {
        mutableStateOf(tabs.indexOf(initialTab ?: "Recipes").takeIf { it >= 0 } ?: 0)
    }
    val inheritedHeader = LocalDesktopPageHeader.current

    CompositionLocalProvider(
        LocalDesktopPageHeader provides {
            inheritedHeader?.invoke()
            DesktopSubTabRow(selectedTabIndex = tab, tabs = tabs, onSelect = { tab = it })
            Spacer(Modifier.height(8.dp))
        },
    ) {
        when (tabs.getOrNull(tab)) {
            "Recipes" -> DesktopRecipesScreen(state)
            "Raw Materials" -> DesktopProductionMaterialsScreen(state)
            "Batches" -> DesktopProductionBatchesScreen(state)
            "Outputs" -> DesktopProductionOutputsScreen(state)
            "Waste" -> DesktopProductionWasteScreen(state)
            "Sales Handoff" -> DesktopProductionToSalesScreen(state)
        }
    }
}
