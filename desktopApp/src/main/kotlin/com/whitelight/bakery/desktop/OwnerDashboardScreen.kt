package com.whitelight.bakery.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.text.NumberFormat
import java.util.Locale

/** Reached only through OwnerAccessGate for a signed-in owner. */
@Composable
fun OwnerDashboardScreen(state: DesktopAppState) {
    var expanded by remember { mutableStateOf(false) }
    val selected = state.factories.firstOrNull { it.id == state.selectedFactoryId }
    val scopeLabel = if (state.selectedFactoryId == null) {
        "All Factories"
    } else {
        "${selected?.code ?: ""} - ${selected?.name ?: "Unknown"}"
    }
    val latestPeriod = state.companyRuns.maxByOrNull { it.periodMonth }?.periodMonth?.take(7) ?: "no runs yet"
    val activeStaff = state.companyEmployees.count { it.status == "active" }
    val companyNet = state.companyItems.sumOf { it.netPay }

    Column(modifier = Modifier.fillMaxSize().padding(32.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "Owner Dashboard",
                style = MaterialTheme.typography.headlineLarge,
                color = DesktopPrimary,
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = "Signed in as ${state.email}",
                style = MaterialTheme.typography.bodyMedium,
                color = DesktopPrimary,
            )
            TextButton(onClick = { state.signOut {} }) { Text("Sign out") }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Company-wide view. Select a factory to focus the lists below.",
            style = MaterialTheme.typography.bodyMedium,
            color = DesktopPrimary,
        )

        Spacer(Modifier.height(12.dp))
        androidx.compose.foundation.layout.Box {
            OutlinedButton(onClick = { expanded = true }) { Text("Scope: $scopeLabel") }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                DropdownMenuItem(
                    text = { Text("All Factories") },
                    onClick = { state.selectFactory(null); expanded = false },
                )
                state.factories.forEach { factory ->
                    DropdownMenuItem(
                        text = { Text("${factory.code} - ${factory.name}") },
                        onClick = { state.selectFactory(factory.id); expanded = false },
                    )
                }
            }
        }

        if (state.message != null) {
            Spacer(Modifier.height(8.dp))
            Text(text = state.message ?: "", color = DesktopDanger, style = MaterialTheme.typography.bodyMedium)
        }
        if (state.isLoading) {
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        Spacer(Modifier.height(20.dp))
        Text("Company-wide summary", style = MaterialTheme.typography.titleLarge, color = DesktopPrimary)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            SummaryCard("Factories", "${state.factories.size}", "frozen sites")
            SummaryCard("Staff", "${state.companyEmployees.size}", "$activeStaff active")
            SummaryCard("Latest payroll", money(companyNet), latestPeriod)
            SummaryCard("Attendance today", "${state.attendance.size}", state.attendanceDate)
        }

        Spacer(Modifier.height(24.dp))
        Text("Factories (${state.factories.size})", style = MaterialTheme.typography.titleLarge, color = DesktopPrimary)
        Spacer(Modifier.height(8.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(state.factories, key = { it.id }) { factory ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = DesktopWhite),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                ) {
                    Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${factory.code} - ${factory.name}",
                                style = MaterialTheme.typography.titleMedium,
                                color = DesktopPrimary,
                            )
                            Text(
                                text = "${state.companyEmployees.count { it.factoryId == factory.id }} staff",
                                style = MaterialTheme.typography.bodySmall,
                                color = DesktopPrimary,
                            )
                        }
                        TextButton(onClick = { state.selectFactory(factory.id) }) { Text("View") }
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryCard(title: String, value: String, subtitle: String) {
    Card(
        modifier = Modifier.width(220.dp),
        colors = CardDefaults.cardColors(containerColor = DesktopWhite),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge, color = DesktopPrimary)
            Text(value, style = MaterialTheme.typography.headlineMedium, color = DesktopPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = DesktopPrimary)
        }
    }
}

internal fun money(value: Double): String {
    val format = NumberFormat.getNumberInstance(Locale.US)
    format.minimumFractionDigits = 2
    format.maximumFractionDigits = 2
    return format.format(value)
}
