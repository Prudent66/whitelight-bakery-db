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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.whitelight.bakery.shared.AppModules
import com.whitelight.bakery.shared.ASSIGNABLE_ROLES
import com.whitelight.bakery.shared.BakeryRole
import com.whitelight.bakery.shared.FactoryInfo
import com.whitelight.bakery.shared.UserProfileInfo
import com.whitelight.bakery.shared.label
import com.whitelight.bakery.state.BakeryAppState
import com.whitelight.bakery.theme.Danger
import com.whitelight.bakery.theme.Success

private const val ALL_FACTORIES_ID = "__all_factories__"

private fun factoryOptions(
    factories: List<FactoryInfo>,
    allowAllFactories: Boolean,
): List<Pair<String, String>> =
    (if (allowAllFactories) listOf(ALL_FACTORIES_ID to "All factories") else emptyList()) +
        factories.map { it.id to "${it.code} - ${it.name}" }

private fun moduleLabel(module: String): String =
    if (module == AppModules.ALL) "All modules"
    else module.replaceFirstChar { it.uppercase() }

/** Owner-only account approval, recovery, role/factory reassignment and passwords. */
@Composable
fun UsersScreen(state: BakeryAppState) {
    val totalCount = state.manageableProfiles.size
    val pendingCount = state.manageableProfiles.count { !it.isApproved && !it.isRemoved }
    val approvedCount = state.manageableProfiles.count { it.isApproved && !it.isRemoved }
    val removedCount = state.manageableProfiles.count { it.isRemoved }
    val filters = listOf(
        "All ($totalCount)",
        "Pending ($pendingCount)",
        "Approved ($approvedCount)",
        "Removed ($removedCount)",
    )
    var filterIndex by remember { mutableStateOf(0) }
    val visibleProfiles = when (filterIndex) {
        1 -> state.manageableProfiles.filter { !it.isApproved && !it.isRemoved }
        2 -> state.manageableProfiles.filter { it.isApproved && !it.isRemoved }
        3 -> state.manageableProfiles.filter { it.isRemoved }
        else -> state.manageableProfiles
    }

    // One root list owns the heading, filter pills, invite form and rows so
    // there is no pinned block or inner scroll container on the page.
    BakeryLazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Text(
                text = "User approval & roles ($totalCount) - $pendingCount pending, $removedCount removed",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.secondary,
            )
        }
        item {
            SurfaceCard(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            ) {
                SubTabRow(
                    selectedTabIndex = filterIndex,
                    tabs = filters,
                    onSelect = { filterIndex = it },
                )
            }
        }
        item { InviteStaffCard(state) }
        if (visibleProfiles.isEmpty()) {
            item {
                EmptyState(
                    when (filterIndex) {
                        3 -> "No removed users. Removed staff will appear here for one-tap restore."
                        else -> "No registered accounts in this filter yet."
                    },
                )
            }
        } else {
            items(visibleProfiles, key = { it.id }) { profile ->
                UserRow(state, profile, state.factories.filter { it.isActive }) { }
            }
        }
    }
}

/** Owner provisioning form: creates a pending auth account, then approves it immediately. */
@Composable
private fun InviteStaffCard(state: BakeryAppState) {
    var fullName by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var role by remember { mutableStateOf(BakeryRole.STORE_KEEPER) }
    var factoryId by remember { mutableStateOf<String?>(null) }
    var allFactories by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    val factories = state.factories.filter { it.isActive }

    SurfaceCard(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Add / Invite Staff",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.secondary,
            )
            Text(
                text = "Create a staff account and assign its role and factory immediately.",
                style = MaterialTheme.typography.bodySmall,
            )
            Spacer(Modifier.height(10.dp))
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
            Spacer(Modifier.height(8.dp))
            PickerMenu(
                label = "Role",
                options = ASSIGNABLE_ROLES.map { it.name.lowercase() to it.label() },
                selectedId = role.name.lowercase(),
                onSelect = { id ->
                    role = BakeryRole.entries.first { it.name.lowercase() == id }
                    if (role == BakeryRole.OWNER) {
                        factoryId = null
                        allFactories = false
                    } else if (role == BakeryRole.FACTORY_MANAGER) {
                        allFactories = false
                    }
                },
            )
            if (role != BakeryRole.OWNER) {
                Spacer(Modifier.height(8.dp))
                PickerMenu(
                    label = "Factory",
                    options = factoryOptions(
                        factories,
                        allowAllFactories = role != BakeryRole.FACTORY_MANAGER,
                    ),
                    selectedId = if (allFactories && role != BakeryRole.FACTORY_MANAGER) {
                        ALL_FACTORIES_ID
                    } else {
                        factoryId
                    },
                    onSelect = { id ->
                        if (id == ALL_FACTORIES_ID) {
                            allFactories = true
                            factoryId = null
                        } else {
                            allFactories = false
                            factoryId = id
                        }
                    },
                )
                Text(
                    text = when {
                        role == BakeryRole.FACTORY_MANAGER -> "Choose one factory for the Factory Manager."
                        allFactories -> "This staff member will access every factory."
                        else -> "Choose one factory or All factories."
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            ErrorBanner(error, onDismiss = { error = null })
            notice?.let { message ->
                Spacer(Modifier.height(8.dp))
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = Success,
                )
            }
            Spacer(Modifier.height(10.dp))
            BakeryButton(
                onClick = {
                    when {
                        fullName.isBlank() || email.isBlank() || password.isBlank() -> {
                            error = "Enter a full name, email and temporary password."
                        }
                        password.length < 6 -> {
                            error = "Choose a password with at least 6 characters."
                        }
                        role == BakeryRole.FACTORY_MANAGER && factoryId == null -> {
                            error = "Choose one factory for the Factory Manager."
                        }
                        role != BakeryRole.OWNER && !allFactories && factoryId == null -> {
                            error = "Choose a factory or All factories for this role."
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
                                factoryId = if (
                                    role == BakeryRole.OWNER ||
                                    (allFactories && role != BakeryRole.FACTORY_MANAGER)
                                ) {
                                    null
                                } else {
                                    factoryId
                                },
                            ) { message ->
                                busy = false
                                error = message
                                if (message == null) {
                                    notice = "Staff account created and approved."
                                    fullName = ""
                                    email = ""
                                    password = ""
                                    factoryId = null
                                    allFactories = false
                                }
                            }
                        }
                    }
                },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (busy) "Creating staff account..." else "Add staff")
            }
        }
    }
}

@Composable
private fun UserRow(
    state: BakeryAppState,
    profile: UserProfileInfo,
    factories: List<FactoryInfo>,
    onError: (String?) -> Unit,
) {
    var role by remember(profile.id) { mutableStateOf(profile.role) }
    var factoryId by remember(profile.id) { mutableStateOf(profile.factoryId) }
    var allFactories by remember(profile.id) {
        mutableStateOf(profile.allFactories && profile.role != BakeryRole.FACTORY_MANAGER)
    }
    var fullName by remember(profile.id) { mutableStateOf(profile.fullName.orEmpty()) }
    var restrictionModule by remember(profile.id) { mutableStateOf(AppModules.ALL_MODULES.first()) }
    var error by remember(profile.id) { mutableStateOf<String?>(null) }
    var notice by remember(profile.id) { mutableStateOf<String?>(null) }
    var password by remember(profile.id) { mutableStateOf("") }
    var showPasswordReset by remember(profile.id) { mutableStateOf(false) }

    fun saveAccess() {
        if (role == BakeryRole.FACTORY_MANAGER && factoryId == null) {
            error = "Choose one factory for the Factory Manager."
        } else if (role != BakeryRole.OWNER && !allFactories && factoryId == null) {
            error = "Choose a factory or All factories for this role."
        } else {
            error = null
            notice = null
            state.approveUserAccount(
                userId = profile.id,
                role = role,
                factoryId = if (
                    role == BakeryRole.OWNER ||
                    (allFactories && role != BakeryRole.FACTORY_MANAGER)
                ) {
                    null
                } else {
                    factoryId
                },
                fullName = fullName.takeIf { it.isNotBlank() },
            ) { message ->
                error = message
                onError(message)
                if (message == null) {
                    notice = if (profile.isRemoved) {
                        "Access restored and re-approved."
                    } else {
                        "Access saved for ${profile.email ?: "this user"}."
                    }
                }
            }
        }
    }

    SurfaceCard(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(profile.email ?: "Unknown email", style = MaterialTheme.typography.titleMedium)
            val statusText = when {
                profile.isRemoved -> "Removed from app"
                profile.isApproved -> "Approved"
                else -> "Pending approval"
            }
            Text(
                "Status: $statusText" + (if (profile.isActive) " / Active" else " / Inactive"),
                style = MaterialTheme.typography.bodySmall,
            )
            val currentFactory = when {
                profile.allFactories && profile.role != BakeryRole.FACTORY_MANAGER -> "All factories"
                profile.factoryCode != null -> profile.factoryCode
                else -> null
            }
            currentFactory?.let {
                Text("Current factory: $it", style = MaterialTheme.typography.bodySmall)
            }
            if (profile.isRemoved) {
                Text(
                    "This account is blocked by the Access Removed screen. Restoring clears " +
                        "the removal flag and the all-modules block.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Danger,
                )
            }

            Spacer(Modifier.height(8.dp))
            PickerMenu(
                label = "Role",
                options = ASSIGNABLE_ROLES.map { it.name.lowercase() to it.label() },
                selectedId = role.name.lowercase(),
                onSelect = { id ->
                    role = BakeryRole.entries.first { it.name.lowercase() == id }
                    if (role == BakeryRole.OWNER) {
                        factoryId = null
                        allFactories = false
                    } else if (role == BakeryRole.FACTORY_MANAGER) {
                        allFactories = false
                    }
                },
            )
            if (role != BakeryRole.OWNER) {
                Spacer(Modifier.height(8.dp))
                PickerMenu(
                    label = "Factory",
                    options = factoryOptions(
                        factories,
                        allowAllFactories = role != BakeryRole.FACTORY_MANAGER,
                    ),
                    selectedId = if (allFactories && role != BakeryRole.FACTORY_MANAGER) {
                        ALL_FACTORIES_ID
                    } else {
                        factoryId
                    },
                    onSelect = { id ->
                        if (id == ALL_FACTORIES_ID) {
                            allFactories = true
                            factoryId = null
                        } else {
                            allFactories = false
                            factoryId = id
                        }
                    },
                )
                Text(
                    text = when {
                        role == BakeryRole.FACTORY_MANAGER -> "Choose one factory for the Factory Manager."
                        allFactories -> "This user will access every factory."
                        else -> "Choose one factory or All factories."
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
            } else {
                Text(
                    "Owner accounts always see all factories (no factory assignment).",
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            if (!profile.isApproved && !profile.isRemoved) {
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = fullName,
                    onValueChange = { fullName = it },
                    label = { Text("Full name (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Spacer(Modifier.height(8.dp))
            when {
                profile.isRemoved -> {
                    BakeryButton(onClick = { saveAccess() }, modifier = Modifier.fillMaxWidth()) {
                        Text("Restore / re-approve")
                    }
                }
                !profile.isApproved -> {
                    BakeryButton(onClick = { saveAccess() }, modifier = Modifier.fillMaxWidth()) {
                        Text("Approve & assign")
                    }
                }
                else -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BakeryButton(onClick = { saveAccess() }) { Text("Update role / factory") }
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = {
                            state.setUserAccountActive(profile.id, !profile.isActive) { message ->
                                error = message
                                onError(message)
                                if (message == null) {
                                    notice = if (profile.isActive) {
                                        "Account deactivated."
                                    } else {
                                        "Account activated."
                                    }
                                } else {
                                    notice = null
                                }
                            }
                        }) { Text(if (profile.isActive) "Deactivate" else "Activate") }
                    }
                }
            }

            // Password reset works for pending, approved and removed accounts.
            TextButton(onClick = { showPasswordReset = !showPasswordReset }) {
                Text(if (showPasswordReset) "Hide password reset" else "Reset / set new password")
            }
            if (showPasswordReset) {
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("New password (min 6 characters)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                BakeryButton(onClick = {
                    if (password.length < 6) {
                        error = "Choose a password with at least 6 characters."
                    } else {
                        error = null
                        notice = null
                        state.setUserPassword(profile.id, password) { message ->
                            error = message
                            onError(message)
                            if (message == null) {
                                notice = "Password updated. Share it with the staff member securely."
                                password = ""
                            }
                        }
                    }
                }) { Text("Save new password") }
            }

            if (profile.isApproved && !profile.isRemoved) {
                Spacer(Modifier.height(8.dp))
                Text("Module restrictions", style = MaterialTheme.typography.labelLarge)
                state.moduleRestrictions.filter { it.userId == profile.id }.forEach { restriction ->
                    Text(
                        "${moduleLabel(restriction.module)}: " +
                            (if (restriction.isBlocked) "blocked" else "allowed"),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                PickerMenu(
                    label = "Module",
                    options = (listOf(AppModules.ALL) + AppModules.ALL_MODULES)
                        .map { it to moduleLabel(it) },
                    selectedId = restrictionModule,
                    onSelect = { selected ->
                        restrictionModule = selected
                        error = null
                        notice = "Selected ${moduleLabel(selected)}. Choose Block or Allow."
                    },
                )
                Row {
                    TextButton(onClick = {
                        state.setModuleRestriction(
                            profile.id, restrictionModule, true, "Restricted by owner",
                        ) { message ->
                            error = message
                            onError(message)
                            if (message == null) {
                                notice = "${moduleLabel(restrictionModule)} blocked for this user."
                            } else {
                                notice = null
                            }
                        }
                    }) { Text("Block") }
                    TextButton(onClick = {
                        state.setModuleRestriction(
                            profile.id, restrictionModule, false, "Allowed by owner",
                        ) { message ->
                            error = message
                            onError(message)
                            if (message == null) {
                                notice = "${moduleLabel(restrictionModule)} allowed for this user."
                            } else {
                                notice = null
                            }
                        }
                    }) { Text("Allow") }
                }
                TextButton(onClick = {
                    state.removeUserFromApp(profile.id, "Removed by owner") { message ->
                        error = message
                        onError(message)
                        if (message == null) {
                            notice = "User removed. Find them under Removed."
                        } else {
                            notice = null
                        }
                    }
                }) { Text("Remove from app") }
            }

            notice?.let { message ->
                Spacer(Modifier.height(8.dp))
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = Success,
                )
            }
            ErrorBanner(error, onDismiss = { error = null })
        }
    }
}
