package com.whitelight.bakery.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.PopupProperties
import com.whitelight.bakery.shared.FactoryInfo

/** Owner gets "All Factories" plus the 7 sites; other roles see only their site. */
@Composable
fun FactorySwitcher(
    factories: List<FactoryInfo>,
    selectedId: String?,
    isOwner: Boolean,
    onSelect: (String?) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val label = when {
        isOwner && selectedId == null -> "All Factories"
        else -> factories.firstOrNull { it.id == selectedId }
            ?.let { "${it.code} - ${it.name}" }
            ?: "No factory assigned"
    }

    Box(modifier = Modifier.fillMaxWidth()) {
        OutlinedButton(
            onClick = { expanded = true },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.fillMaxWidth(),
            properties = PopupProperties(focusable = false),
        ) {
            if (isOwner) {
                DropdownMenuItem(
                    text = { Text("All Factories") },
                    onClick = { onSelect(null); expanded = false },
                )
            }
            if (factories.isEmpty()) {
                DropdownMenuItem(
                    text = { Text(pickerEmptyMessage("Factory")) },
                    enabled = false,
                    onClick = {},
                )
            }
            factories.forEach { factory ->
                DropdownMenuItem(
                    text = { Text("${factory.code} - ${factory.name}") },
                    onClick = { onSelect(factory.id); expanded = false },
                )
            }
        }
    }
}
