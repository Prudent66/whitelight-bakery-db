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

/** Host for Recipes, Raw Materials, Batches, Outputs, Waste and the sales handoff. */
@Composable
fun ProductionScreen(state: BakeryAppState, initialTab: String? = null) {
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
    val inheritedHeader = LocalPageHeader.current

    CompositionLocalProvider(
        LocalPageHeader provides {
            inheritedHeader?.invoke()
            SubTabRow(selectedTabIndex = tab, tabs = tabs, onSelect = { tab = it })
            Spacer(Modifier.height(4.dp))
        },
    ) {
        when (tabs.getOrNull(tab)) {
            "Recipes" -> RecipesScreen(state)
            "Raw Materials" -> ProductionMaterialsScreen(state)
            "Batches" -> ProductionBatchesScreen(state)
            "Outputs" -> ProductionOutputsScreen(state)
            "Waste" -> ProductionWasteScreen(state)
            "Sales Handoff" -> ProductionToSalesScreen(state)
        }
    }
}
