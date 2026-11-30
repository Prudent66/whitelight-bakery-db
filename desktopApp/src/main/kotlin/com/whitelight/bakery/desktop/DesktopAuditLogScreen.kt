package com.whitelight.bakery.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Owner-only, capped audit trail inspection. */
@Composable
fun DesktopAuditLogScreen(state: DesktopAppState) {
    Column(modifier = Modifier.fillMaxSize().padding(32.dp)) {
        Text("Recent activity (${state.auditLogs.size})", style = MaterialTheme.typography.titleLarge, color = DesktopPrimary)
        Spacer(Modifier.height(12.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(state.auditLogs, key = { it.id }) { entry ->
                DesktopSurfaceCard(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = DesktopWhite, contentColor = DesktopPrimary),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(entry.action, style = MaterialTheme.typography.titleMedium, color = DesktopPrimary)
                        Text(
                            "${entry.entityType}${entry.entityId?.let { " / $it" } ?: ""}" +
                                (entry.factoryCode?.let { "  |  $it" } ?: ""),
                            style = MaterialTheme.typography.bodyMedium,
                            color = DesktopPrimary,
                        )
                        Text(
                            "${entry.actorLabel}  |  ${entry.createdAt ?: ""}",
                            style = MaterialTheme.typography.bodySmall,
                            color = DesktopPrimary,
                        )
                        entry.details?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = DesktopPrimary)
                        }
                    }
                }
            }
        }
    }
}
