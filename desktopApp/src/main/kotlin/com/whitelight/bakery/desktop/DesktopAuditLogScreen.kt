package com.whitelight.bakery.desktop

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.whitelight.bakery.shared.AuditFormat
import com.whitelight.bakery.desktop.DesktopStatusTone.INFO

/** Owner-only, capped audit trail inspection with human-readable detail pills. */
@Composable
fun DesktopAuditLogScreen(state: DesktopAppState) {
    Column(modifier = Modifier.fillMaxSize().padding(32.dp)) {
        Text("Recent activity (${state.auditLogs.size})", style = MaterialTheme.typography.titleLarge, color = DesktopPrimary)
        Spacer(Modifier.height(12.dp))
        BakeryLazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(state.auditLogs, key = { it.id }) { entry ->
                DesktopSurfaceCard(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = DesktopWhite, contentColor = DesktopPrimary),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(AuditFormat.action(entry.action), style = MaterialTheme.typography.titleMedium, color = DesktopPrimary)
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
                        val details = AuditFormat.entries(entry.details)
                        if (details.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                details.forEach { (label, value) ->
                                    DesktopStatusPill("$label: $value", tone = INFO)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}