package com.whitelight.bakery.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.whitelight.bakery.shared.AppModules
import com.whitelight.bakery.shared.ASSIGNABLE_ROLES
import com.whitelight.bakery.shared.BakeryRole
import com.whitelight.bakery.shared.UserProfileInfo
import com.whitelight.bakery.shared.label
import com.whitelight.bakery.state.BakeryAppState

/** Owner-only account approval and role assignment across all factories. */
@Composable
fun UsersScreen(state: BakeryAppState) {
    val pendingCount = state.manageableProfiles.count { !it.isApproved }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Text(
            text = "User approval & roles (${state.manageableProfiles.size}) - $pendingCount pending",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(vertical = 8.dp),
        )
        if (state.manageableProfiles.isEmpty()) {
            EmptyState("No registered accounts yet. New sign-ins appear here for approval.")
        } else {
            BakeryLazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(state.manageableProfiles, key = { it.id }) { profile ->
                    UserRow(state, profile, state.factories.filter { it.isActive }) { }
                }
            }
        }
    }
}

@Composable
private fun UserRow(
    state: BakeryAppState,
    profile: UserProfileInfo,
    factories: List<com.whitelight.bakery.shared.FactoryInfo>,
    onError: (String?) -> Unit,
) {
    var role by remember { mutableStateOf(profile.role) }
    var factoryId by remember { mutableStateOf<String?>(profile.factoryId) }
    var fullName by remember { mutableStateOf(profile.fullName.orEmpty()) }
    var restrictionModule by remember { mutableStateOf(AppModules.ALL_MODULES.first()) }
    var error by remember { mutableStateOf<String?>(null) }

    SurfaceCard(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(profile.email ?: "Unknown email", style = MaterialTheme.typography.titleMedium)
            Text(
                "Status: ${if (profile.isApproved) "Approved" else "Pending"}" +
                    (if (profile.isActive) " / Active" else " / Inactive"),
                style = MaterialTheme.typography.bodySmall,
            )
            profile.factoryCode?.let {
                Text("Current factory: $it", style = MaterialTheme.typography.bodySmall)
            }

            if (!profile.isApproved) {
                Spacer(Modifier.height(8.dp))
                PickerMenu(
                    label = "Role",
                    options = ASSIGNABLE_ROLES.map { it.name.lowercase() to it.label() },
                    selectedId = role.name.lowercase(),
                    onSelect = { id -> role = BakeryRole.entries.first { it.name.lowercase() == id } },
                )
                if (role != BakeryRole.OWNER) {
                    Spacer(Modifier.height(8.dp))
                    PickerMenu(
                        label = "Factory",
                        options = factories.map { it.id to "${it.code} - ${it.name}" },
                        selectedId = factoryId,
                        onSelect = { factoryId = it },
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = fullName,
                    onValueChange = { fullName = it },
                    label = { Text("Full name (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                ErrorBanner(error, onDismiss = { error = null })
                Button(
                    onClick = {
                        if (role != BakeryRole.OWNER && factoryId == null) {
                            error = "Choose a factory for this role."
                        } else {
                            state.approveUserAccount(
                                userId = profile.id,
                                role = role,
                                factoryId = if (role == BakeryRole.OWNER) null else factoryId,
                                fullName = fullName.takeIf { it.isNotBlank() },
                            ) { message ->
                                error = message
                                onError(message)
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Approve & assign") }
            } else {
                Row {
                    Text(
                        "Approved as ${role.label()}" +
                            (if (factoryId != null) " / ${factories.firstOrNull { it.id == factoryId }?.code ?: ""}" else ""),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = {
                        state.setUserAccountActive(profile.id, !profile.isActive) { message ->
                            error = message
                            onError(message)
                        }
                    }) { Text(if (profile.isActive) "Deactivate" else "Activate") }
                }
                if (profile.isRemoved) {
                    Text("Removed from app", style = MaterialTheme.typography.bodySmall)
                } else {
                    Spacer(Modifier.height(8.dp))
                    Text("Module restrictions", style = MaterialTheme.typography.labelLarge)
                    val restrictions = state.moduleRestrictions.filter { it.userId == profile.id }
                    restrictions.forEach { restriction ->
                        Text(
                            "${restriction.module}: ${if (restriction.isBlocked) "blocked" else "allowed"}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    PickerMenu(
                        label = "Module",
                        options = (listOf(AppModules.ALL) + AppModules.ALL_MODULES).map { it to it },
                        selectedId = restrictionModule,
                        onSelect = { restrictionModule = it },
                    )
                    Row {
                        TextButton(onClick = {
                            state.setModuleRestriction(profile.id, restrictionModule, true, "Restricted by owner") { message ->
                                error = message
                                onError(message)
                            }
                        }) { Text("Block") }
                        TextButton(onClick = {
                            state.setModuleRestriction(profile.id, restrictionModule, false, "Allowed by owner") { message ->
                                error = message
                                onError(message)
                            }
                        }) { Text("Allow") }
                    }
                    TextButton(onClick = {
                        state.removeUserFromApp(profile.id, "Removed by owner") { message ->
                            error = message
                            onError(message)
                        }
                    }) { Text("Remove from app") }
                }
                ErrorBanner(error, onDismiss = { error = null })
            }
        }
    }
}
