package com.whitelight.bakery.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.whitelight.bakery.state.BakeryAppState

/** Host for Recipes, Production Batches, Outputs and Waste. */
@Composable
fun ProductionScreen(state: BakeryAppState, initialTab: String? = null) {
    val tabs = listOf("Recipes", "Batches", "Outputs", "Waste")
    var tab by remember(initialTab) {
        mutableStateOf(tabs.indexOf(initialTab ?: "Recipes").takeIf { it >= 0 } ?: 0)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        SubTabRow(selectedTabIndex = tab, tabs = tabs, onSelect = { tab = it })
        Column(modifier = Modifier.weight(1f)) {
            when (tabs.getOrNull(tab)) {
                "Recipes" -> RecipesScreen(state)
                "Batches" -> ProductionBatchesScreen(state)
                "Outputs" -> ProductionOutputsScreen(state)
                "Waste" -> ProductionWasteScreen(state)
            }
        }
    }
}
