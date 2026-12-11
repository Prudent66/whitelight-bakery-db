package com.whitelight.bakery.desktop

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier

/** Owner-only production tab host. */
@Composable
fun DesktopProductionScreen(state: DesktopAppState, initialTab: String? = null) {
    val tabs = listOf("Recipes", "Batches", "Outputs", "Waste")
    var tab by remember(initialTab) {
        mutableStateOf(tabs.indexOf(initialTab ?: "Recipes").takeIf { it >= 0 } ?: 0)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        DesktopSubTabRow(selectedTabIndex = tab, tabs = tabs, onSelect = { tab = it })
        Column(modifier = Modifier.weight(1f)) {
            when (tabs.getOrNull(tab)) {
                "Recipes" -> DesktopRecipesScreen(state)
                "Batches" -> DesktopProductionBatchesScreen(state)
                "Outputs" -> DesktopProductionOutputsScreen(state)
                "Waste" -> DesktopProductionWasteScreen(state)
            }
        }
    }
}
