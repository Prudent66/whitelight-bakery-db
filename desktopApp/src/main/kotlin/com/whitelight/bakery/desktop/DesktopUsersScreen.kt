package com.whitelight.bakery.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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

private const val DESKTOP_ALL_FACTORIES_ID = "__all_factories__"

/** Below this card width, two-column rows stack vertically so labels never squeeze. */
private val COMPACT_CARD_WIDTH = 560.dp

private fun desktopFactoryOptions(
    factories: List<FactoryInfo>,
    allowAllFactories: Boolean,
): List<Pair<String, String>> =
    (if (allowAllFactories) listOf(DESKTOP_ALL_FACTORIES_ID to "All factories") else emptyList()) +
        factories.map { it.id to "${it.code} - ${it.name}" }

private fun desktopModuleLabel(module: String): String =
    if (module == AppModules.ALL) "All modules"
    else module.replaceFirstChar { it.uppercase() }

/** Owner-only account approval, recovery, role/factory reassignment and passwords. */
@Composable
fun DesktopUsersScreen(state: DesktopAppState) {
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

    BakeryLazyColumn(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Text(
                "User approval & roles ($totalCount) - $pendingCount pending, $removedCount removed",
                style = MaterialTheme.typography.titleLarge,
                color = DesktopPrimary,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "Roles and factories come from public.user_role and public.factories, so new factories appear automatically. " +
                    "Assigning All factories grants an approved staff member access to every factory.",
                style = MaterialTheme.typography.bodyMedium,
                color = DesktopPrimary,
            )
            Spacer(Modifier.height(12.dp))
            DesktopSubTabRow(
                selectedTabIndex = filterIndex,
                tabs = filters,
                onSelect = { filterIndex = it },
            )
            Spacer(Modifier.height(8.dp))
        }
        item { DesktopInviteStaffCard(state) }
        if (visibleProfiles.isEmpty()) {
            item {
                DesktopEmptyState(
                    when (filterIndex) {
                        3 -> "No removed users. Removed staff will appear here for one-tap restore."
                        else -> "No registered accounts in this filter yet."
                    },
                )
            }
        } else {
            items(visibleProfiles, key = { it.id }) { profile ->
                DesktopUserRow(state, profile, state.factories.filter { it.isActive })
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
    var allFactories by remember { mutableStateOf(false) }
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
            val detailsColumn: @Composable (Modifier) -> Unit = { columnModifier ->
                Column(modifier = columnModifier) {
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
            }
            val assignmentColumn: @Composable (Modifier) -> Unit = { columnModifier ->
                Column(modifier = columnModifier) {
                    DesktopPickerMenu(
                        "Role",
                        ASSIGNABLE_ROLES.map { it.name.lowercase() to it.label() },
                        role.name.lowercase(),
                        modifier = Modifier.fillMaxWidth(),
                    ) { id ->
                        role = BakeryRole.entries.first { it.name.lowercase() == id }
                        if (role == BakeryRole.OWNER) {
                            factoryId = null
                            allFactories = false
                        } else if (role == BakeryRole.FACTORY_MANAGER) {
                            allFactories = false
                        }
                    }
                    if (role != BakeryRole.OWNER) {
                        Spacer(Modifier.height(8.dp))
                        DesktopPickerMenu(
                            "Factory",
                            desktopFactoryOptions(
                                factories,
                                allowAllFactories = role != BakeryRole.FACTORY_MANAGER,
                            ),
                            if (allFactories && role != BakeryRole.FACTORY_MANAGER) {
                                DESKTOP_ALL_FACTORIES_ID
                            } else {
                                factoryId
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) { id ->
                            if (id == DESKTOP_ALL_FACTORIES_ID) {
                                allFactories = true
                                factoryId = null
                            } else {
                                allFactories = false
                                factoryId = id
                            }
                        }
                        Text(
                            when {
                                role == BakeryRole.FACTORY_MANAGER ->
                                    "Choose one factory for the Factory Manager."
                                allFactories -> "This staff member will access every factory."
                                else -> "Choose one factory or All factories."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = DesktopMuted,
                        )
                    }
                }
            }
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                if (maxWidth < COMPACT_CARD_WIDTH) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        detailsColumn(Modifier.fillMaxWidth())
                        assignmentColumn(Modifier.fillMaxWidth())
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        detailsColumn(Modifier.weight(1f))
                        assignmentColumn(Modifier.weight(1f))
                    }
                }
            }
            DesktopErrorCard(error, onDismiss = { error = null })
            notice?.let { message ->
                Spacer(Modifier.height(8.dp))
                Text(message, style = MaterialTheme.typography.bodySmall, color = DesktopSuccess)
            }
            Spacer(Modifier.height(10.dp))
            DesktopBakeryButton(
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
            ) {
                Text(if (busy) "Creating staff account..." else "Add staff")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DesktopUserRow(
    state: DesktopAppState,
    profile: UserProfileInfo,
    factories: List<FactoryInfo>,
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
                profile.id,
                role,
                if (role == BakeryRole.OWNER || (allFactories && role != BakeryRole.FACTORY_MANAGER)) {
                    null
                } else {
                    factoryId
                },
                fullName.takeIf { it.isNotBlank() },
            ) { message ->
                error = message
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

    DesktopSurfaceCard(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = DesktopWhite, contentColor = DesktopPrimary),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(profile.email ?: "Unknown email", style = MaterialTheme.typography.titleMedium, color = DesktopPrimary)
            val statusText = when {
                profile.isRemoved -> "Removed from app"
                profile.isApproved -> "Approved"
                else -> "Pending approval"
            }
            Text(
                "Status: $statusText" + (if (profile.isActive) " / Active" else " / Inactive"),
                style = MaterialTheme.typography.bodySmall,
                color = DesktopPrimary,
            )
            val currentFactory = when {
                profile.allFactories && profile.role != BakeryRole.FACTORY_MANAGER -> "All factories"
                profile.factoryCode != null -> profile.factoryCode
                else -> null
            }
            currentFactory?.let {
                Text("Current factory: $it", style = MaterialTheme.typography.bodySmall, color = DesktopPrimary)
            }
            if (profile.isRemoved) {
                Text(
                    "This account is blocked by the Access Removed screen. Restoring clears " +
                        "the removal flag and the all-modules block.",
                    style = MaterialTheme.typography.bodySmall,
                    color = DesktopDanger,
                )
            }

            Spacer(Modifier.height(8.dp))
            val roleColumn: @Composable (Modifier) -> Unit = { columnModifier ->
                Column(modifier = columnModifier) {
                    DesktopPickerMenu(
                        "Role",
                        ASSIGNABLE_ROLES.map { it.name.lowercase() to it.label() },
                        role.name.lowercase(),
                        modifier = Modifier.fillMaxWidth(),
                    ) { id ->
                        role = BakeryRole.entries.first { it.name.lowercase() == id }
                        if (role == BakeryRole.OWNER) {
                            factoryId = null
                            allFactories = false
                        } else if (role == BakeryRole.FACTORY_MANAGER) {
                            allFactories = false
                        }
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
                }
            }
            val factoryColumn: @Composable (Modifier) -> Unit = { columnModifier ->
                Column(modifier = columnModifier) {
                    if (role != BakeryRole.OWNER) {
                        DesktopPickerMenu(
                            "Factory",
                            desktopFactoryOptions(
                                factories,
                                allowAllFactories = role != BakeryRole.FACTORY_MANAGER,
                            ),
                            if (allFactories && role != BakeryRole.FACTORY_MANAGER) {
                                DESKTOP_ALL_FACTORIES_ID
                            } else {
                                factoryId
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) { id ->
                            if (id == DESKTOP_ALL_FACTORIES_ID) {
                                allFactories = true
                                factoryId = null
                            } else {
                                allFactories = false
                                factoryId = id
                            }
                        }
                        Text(
                            when {
                                role == BakeryRole.FACTORY_MANAGER ->
                                    "Choose one factory for the Factory Manager."
                                allFactories -> "This user will access every factory."
                                else -> "Choose one factory or All factories."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = DesktopMuted,
                        )
                    } else {
                        Text(
                            "Owner accounts always see all factories (no factory assignment).",
                            style = MaterialTheme.typography.bodySmall,
                            color = DesktopPrimary,
                        )
                    }
                }
            }
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                if (maxWidth < COMPACT_CARD_WIDTH) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        roleColumn(Modifier.fillMaxWidth())
                        factoryColumn(Modifier.fillMaxWidth())
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        roleColumn(Modifier.weight(1f))
                        factoryColumn(Modifier.weight(1f))
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            when {
                profile.isRemoved -> {
                    DesktopBakeryButton(onClick = { saveAccess() }) { Text("Restore / re-approve") }
                }
                !profile.isApproved -> {
                    DesktopBakeryButton(onClick = { saveAccess() }) { Text("Approve & assign") }
                }
                else -> {
                    val toggleActive: () -> Unit = {
                        state.setUserAccountActive(profile.id, !profile.isActive) { message ->
                            error = message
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
                    }
                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                        if (maxWidth < COMPACT_CARD_WIDTH) {
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                DesktopBakeryButton(onClick = { saveAccess() }) {
                                    Text("Update role / factory", maxLines = 1, softWrap = false)
                                }
                                TextButton(onClick = toggleActive) {
                                    Text(
                                        if (profile.isActive) "Deactivate" else "Activate",
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                DesktopBakeryButton(onClick = { saveAccess() }) {
                                    Text("Update role / factory", maxLines = 1, softWrap = false)
                                }
                                Spacer(Modifier.weight(1f))
                                TextButton(onClick = toggleActive) {
                                    Text(
                                        if (profile.isActive) "Deactivate" else "Activate",
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                            }
                        }
                    }
                }
            }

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
                DesktopBakeryButton(onClick = {
                    if (password.length < 6) {
                        error = "Choose a password with at least 6 characters."
                    } else {
                        error = null
                        notice = null
                        state.setUserPassword(profile.id, password) { message ->
                            error = message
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
                Text("Module restrictions", style = MaterialTheme.typography.labelLarge, color = DesktopPrimary)
                state.moduleRestrictions.filter { it.userId == profile.id }.forEach { restriction ->
                    Text(
                        "${desktopModuleLabel(restriction.module)}: " +
                            (if (restriction.isBlocked) "blocked" else "allowed"),
                        style = MaterialTheme.typography.bodySmall,
                        color = DesktopPrimary,
                    )
                }
                val modulePicker: @Composable (Modifier) -> Unit = { pickerModifier ->
                    DesktopPickerMenu(
                        "Module",
                        (listOf(AppModules.ALL) + AppModules.ALL_MODULES)
                            .map { it to desktopModuleLabel(it) },
                        restrictionModule,
                        modifier = pickerModifier,
                    ) { selected ->
                        restrictionModule = selected
                        error = null
                        notice = "Selected ${desktopModuleLabel(selected)}. Choose Block or Allow."
                    }
                }
                val blockAction: () -> Unit = {
                    state.setModuleRestriction(
                        profile.id, restrictionModule, true, "Restricted by owner",
                    ) { message ->
                        error = message
                        if (message == null) {
                            notice = "${desktopModuleLabel(restrictionModule)} blocked for this user."
                        } else {
                            notice = null
                        }
                    }
                }
                val allowAction: () -> Unit = {
                    state.setModuleRestriction(
                        profile.id, restrictionModule, false, "Allowed by owner",
                    ) { message ->
                        error = message
                        if (message == null) {
                            notice = "${desktopModuleLabel(restrictionModule)} allowed for this user."
                        } else {
                            notice = null
                        }
                    }
                }
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    if (maxWidth < COMPACT_CARD_WIDTH) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            modulePicker(Modifier.fillMaxWidth())
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                DesktopBakeryButton(onClick = blockAction) {
                                    Text("Block", maxLines = 1, softWrap = false)
                                }
                                DesktopBakeryButton(onClick = allowAction) {
                                    Text("Allow", maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            modulePicker(Modifier.weight(1f))
                            DesktopBakeryButton(onClick = blockAction) {
                                Text("Block", maxLines = 1, softWrap = false)
                            }
                            DesktopBakeryButton(onClick = allowAction) {
                                Text("Allow", maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                DesktopBakeryButton(onClick = {
                    state.removeUserFromApp(profile.id, "Removed by owner") { message ->
                        error = message
                        if (message == null) {
                            notice = "User removed. Find them under Removed."
                        } else {
                            notice = null
                        }
                    }
                }) { Text("Remove from app", maxLines = 1, softWrap = false) }
            }

            notice?.let { message ->
                Spacer(Modifier.height(8.dp))
                Text(message, style = MaterialTheme.typography.bodySmall, color = DesktopSuccess)
            }
            DesktopErrorCard(error, onDismiss = { error = null })
        }
    }
}
