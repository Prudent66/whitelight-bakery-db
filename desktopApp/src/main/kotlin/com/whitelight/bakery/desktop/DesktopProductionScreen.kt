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
fun DesktopProductionScreen(state: DesktopAppState) {
    var tab by remember { mutableStateOf(0) }
    val tabs = listOf("Recipes", "Batches", "Outputs", "Waste")

    Column(modifier = Modifier.fillMaxSize()) {
        DesktopSubTabRow(selectedTabIndex = tab, tabs = tabs, onSelect = { tab = it })
        when (tabs.getOrNull(tab)) {
            "Recipes" -> DesktopRecipesScreen(state)
            "Batches" -> DesktopProductionBatchesScreen(state)
            "Outputs" -> DesktopProductionOutputsScreen(state)
            "Waste" -> DesktopProductionWasteScreen(state)
        }
    }
}
