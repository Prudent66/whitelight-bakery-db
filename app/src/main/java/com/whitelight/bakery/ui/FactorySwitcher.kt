package com.whitelight.bakery.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties
import com.whitelight.bakery.shared.FactoryInfo
import com.whitelight.bakery.theme.Border
import com.whitelight.bakery.theme.BrandPrimary
import com.whitelight.bakery.theme.Highlight
import com.whitelight.bakery.theme.White

/** Owner gets "All Factories" plus the sites; other roles see only their site. */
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
    val orderedFactories = factories.sortedBy { it.code }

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
                FactoryOptionTile(
                    text = "All Factories",
                    selected = selectedId == null,
                    onClick = {
                        onSelect(null)
                        expanded = false
                    },
                )
            }
            if (orderedFactories.isEmpty()) {
                DropdownMenuItem(
                    text = { Text(pickerEmptyMessage("Factory")) },
                    enabled = false,
                    onClick = {},
                )
            }
            orderedFactories.forEach { factory ->
                FactoryOptionTile(
                    text = "${factory.code} - ${factory.name}",
                    selected = factory.id == selectedId,
                    onClick = {
                        onSelect(factory.id)
                        expanded = false
                    },
                )
            }
        }
    }
}

/** Boxed, near-square tile used for each factory option in the selector. */
@Composable
private fun FactoryOptionTile(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        onClick = onClick,
        text = {
            Surface(
                shape = RoundedCornerShape(4.dp),
                color = if (selected) MaterialTheme.colorScheme.primaryContainer else White,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = BrandPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (selected) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = "Selected factory",
                            tint = BrandPrimary,
                        )
                    }
                }
            }
        },
    )
}
