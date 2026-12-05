package com.whitelight.bakery.desktop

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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.whitelight.bakery.shared.AppModules
import com.whitelight.bakery.shared.ASSIGNABLE_ROLES
import com.whitelight.bakery.shared.BakeryRole
import com.whitelight.bakery.shared.UserProfileInfo
import com.whitelight.bakery.shared.label

/** Owner-only account approval and role assignment across all factories. */
@Composable
fun DesktopUsersScreen(state: DesktopAppState) {
    val pendingCount = state.manageableProfiles.count { !it.isApproved }

    Column(modifier = Modifier.fillMaxSize().padding(32.dp)) {
        Text(
            "User approval & roles (${state.manageableProfiles.size}) - $pendingCount pending",
            style = MaterialTheme.typography.titleLarge,
            color = DesktopPrimary,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "Roles and factories come from public.user_role and public.factories, so new factories appear automatically.",
            style = MaterialTheme.typography.bodyMedium,
            color = DesktopPrimary,
        )
        Spacer(Modifier.height(12.dp))

        BakeryLazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { DesktopInviteStaffCard(state) }
            if (state.manageableProfiles.isEmpty()) {
                item {
                    DesktopEmptyState("No registered accounts yet. New sign-ins appear here for approval.")
                }
            } else {
                items(state.manageableProfiles, key = { it.id }) { profile ->
                    DesktopUserRow(state, profile, state.factories.filter { it.isActive })
                }
            }
        }
    }
}

/** Owner provisioning form: creates a pending auth account, then approves it immediately. */
@Composable
private fun DesktopInviteStaffCard(state: DesktopAppState) {
    var fullName by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var role by remember { mutableStateOf(BakeryRole.STORE_KEEPER) }
    var factoryId by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    val factories = state.factories.filter { it.isActive }

    DesktopSurfaceCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                "Add / Invite Staff",
                style = MaterialTheme.typography.titleMedium,
                color = DesktopPrimary,
            )
            Text(
                "Create a staff account and assign its role and factory immediately.",
                style = MaterialTheme.typography.bodySmall,
                color = DesktopMuted,
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    OutlinedTextField(
                        value = fullName,
                        onValueChange = { fullName = it },
                        label = { Text("Full name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = email,
                        onValueChange = { email = it },
                        label = { Text("Email") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Temporary password") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    DesktopPickerMenu(
                        "Role",
                        ASSIGNABLE_ROLES.map { it.name.lowercase() to it.label() },
                        role.name.lowercase(),
                        modifier = Modifier.fillMaxWidth(),
                    ) { id ->
                        role = BakeryRole.entries.first { it.name.lowercase() == id }
                        if (role == BakeryRole.OWNER) factoryId = null
                    }
                    if (role != BakeryRole.OWNER) {
                        Spacer(Modifier.height(8.dp))
                        DesktopPickerMenu(
                            "Factory",
                            factories.map { it.id to "${it.code} - ${it.name}" },
                            factoryId,
                            modifier = Modifier.fillMaxWidth(),
                        ) { factoryId = it }
                    }
                }
            }
            DesktopErrorCard(error, onDismiss = { error = null })
            notice?.let { message ->
                Spacer(Modifier.height(8.dp))
                Text(message, style = MaterialTheme.typography.bodySmall, color = DesktopSuccess)
            }
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = {
                    when {
                        fullName.isBlank() || email.isBlank() || password.isBlank() -> {
                            error = "Enter a full name, email and temporary password."
                        }
                        password.length < 6 -> {
                            error = "Choose a password with at least 6 characters."
                        }
                        role != BakeryRole.OWNER && factoryId == null -> {
                            error = "Choose a factory for this role."
                        }
                        else -> {
                            busy = true
                            error = null
                            notice = null
                            state.inviteStaff(
                                fullName = fullName.trim(),
                                email = email.trim(),
                                password = password,
                                role = role,
                                factoryId = if (role == BakeryRole.OWNER) null else factoryId,
                            ) { message ->
                                busy = false
                                error = message
                                if (message == null) {
                                    notice = "Staff account created and approved."
                                    fullName = ""
                                    email = ""
                                    password = ""
                                    factoryId = null
                                }
                            }
                        }
                    }
                },
                enabled = !busy,
            ) {
                Text(if (busy) "Creating staff account..." else "Add staff")
            }
        }
    }
}

@Composable
private fun DesktopUserRow(
    state: DesktopAppState,
    profile: UserProfileInfo,
    factories: List<com.whitelight.bakery.shared.FactoryInfo>,
) {
    var role by remember { mutableStateOf(profile.role) }
    var factoryId by remember { mutableStateOf<String?>(profile.factoryId) }
    var fullName by remember { mutableStateOf(profile.fullName.orEmpty()) }
    var restrictionModule by remember { mutableStateOf(AppModules.ALL_MODULES.first()) }
    var error by remember { mutableStateOf<String?>(null) }

    DesktopSurfaceCard(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = DesktopWhite, contentColor = DesktopPrimary),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(profile.email ?: "Unknown email", style = MaterialTheme.typography.titleMedium, color = DesktopPrimary)
            Text(
                "Status: ${if (profile.isApproved) "Approved" else "Pending"}" +
                    (if (profile.isActive) " / Active" else " / Inactive"),
                style = MaterialTheme.typography.bodySmall,
                color = DesktopPrimary,
            )
            profile.factoryCode?.let {
                Text("Current factory: $it", style = MaterialTheme.typography.bodySmall, color = DesktopPrimary)
            }

            if (!profile.isApproved) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(modifier = Modifier.weight(1f)) {
                        DesktopPickerMenu(
                            "Role",
                            ASSIGNABLE_ROLES.map { it.name.lowercase() to it.label() },
                            role.name.lowercase(),
                        ) { id -> role = BakeryRole.entries.first { it.name.lowercase() == id } }
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = fullName,
                            onValueChange = { fullName = it },
                            label = { Text("Full name (optional)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        if (role != BakeryRole.OWNER) {
                            DesktopPickerMenu(
                                "Factory",
                                factories.map { it.id to "${it.code} - ${it.name}" },
                                factoryId,
                            ) { factoryId = it }
                        } else {
                            Text("Owner accounts see all factories (no factory assignment).", color = DesktopPrimary)
                        }
                        Spacer(Modifier.height(8.dp))
                        Button(onClick = {
                            if (role != BakeryRole.OWNER && factoryId == null) {
                                error = "Choose a factory for this role."
                            } else {
                                state.approveUserAccount(
                                    profile.id, role,
                                    if (role == BakeryRole.OWNER) null else factoryId,
                                    fullName.takeIf { it.isNotBlank() },
                                ) { message -> error = message }
                            }
                        }) { Text("Approve & assign") }
                    }
                }
                DesktopErrorCard(error, onDismiss = { error = null })
            } else {
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text(
                        "Approved as ${role.label()}" +
                            (if (factoryId != null) " / ${factories.firstOrNull { it.id == factoryId }?.code ?: ""}" else ""),
                        style = MaterialTheme.typography.bodyMedium,
                        color = DesktopPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = {
                        state.setUserAccountActive(profile.id, !profile.isActive) { message -> error = message }
                    }) { Text(if (profile.isActive) "Deactivate" else "Activate") }
                }
                if (profile.isRemoved) {
                    Text("Removed from app", style = MaterialTheme.typography.bodyMedium, color = DesktopDanger)
                } else {
                    Spacer(Modifier.height(8.dp))
                    Text("Module restrictions", style = MaterialTheme.typography.labelLarge, color = DesktopPrimary)
                    state.moduleRestrictions.filter { it.userId == profile.id }.forEach { restriction ->
                        Text(
                            "${restriction.module}: ${if (restriction.isBlocked) "blocked" else "allowed"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = DesktopPrimary,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        DesktopPickerMenu(
                            "Module",
                            (listOf(AppModules.ALL) + AppModules.ALL_MODULES).map { it to it },
                            restrictionModule,
                        ) { restrictionModule = it }
                        Button(onClick = {
                            state.setModuleRestriction(profile.id, restrictionModule, true, "Restricted by owner") { message -> error = message }
                        }) { Text("Block") }
                        Button(onClick = {
                            state.setModuleRestriction(profile.id, restrictionModule, false, "Allowed by owner") { message -> error = message }
                        }) { Text("Allow") }
                        Button(onClick = {
                            state.removeUserFromApp(profile.id, "Removed by owner") { message -> error = message }
                        }) { Text("Remove from app") }
                    }
                }
                DesktopErrorCard(error, onDismiss = { error = null })
            }
        }
    }
}
