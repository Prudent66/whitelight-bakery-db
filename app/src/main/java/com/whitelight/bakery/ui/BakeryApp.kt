package com.whitelight.bakery.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Inventory
import androidx.compose.material.icons.filled.ManageAccounts
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material.icons.filled.PrecisionManufacturing
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.whitelight.bakery.shared.AppModules
import com.whitelight.bakery.shared.BakeryRole
import com.whitelight.bakery.state.BakeryAppState
import com.whitelight.bakery.theme.AppBackground
import com.whitelight.bakery.theme.BakeryHeadingStyle
import com.whitelight.bakery.theme.BrandPrimary
import com.whitelight.bakery.theme.Highlight
import com.whitelight.bakery.theme.MutedText
import com.whitelight.bakery.theme.WhitelightTheme
import com.whitelight.bakery.theme.highContrastContent
import com.whitelight.bakery.theme.lampAccentSurface
import com.whitelight.bakery.theme.lampWash
import com.whitelight.bakery.ui.lamp.LampHeaderControl
import com.whitelight.bakery.ui.lamp.LampUiPreferences
import com.whitelight.bakery.ui.lamp.lampAccent
import kotlinx.coroutines.launch

@Composable
fun BakeryApp() {
    val scope = rememberCoroutineScope()
    val state = remember(scope) { BakeryAppState(scope) }
    val context = LocalContext.current
    var lampStage by remember(context) {
        mutableStateOf(LampUiPreferences.readStage(context))
    }
    val updateLampStage: (Int) -> Unit = { stage ->
        lampStage = stage
        LampUiPreferences.writeStage(context, stage)
    }
    WhitelightTheme(accent = lampAccent(lampStage)) {
        Surface(modifier = Modifier.fillMaxSize(), color = AppBackground) {
            when {
                !state.isSignedIn -> SignInScreen(
                    state = state,
                    onLampStageChanged = updateLampStage,
                )
                state.isRemoved -> RemovedFromAppScreen(state)
                !state.isApproved -> AwaitingApprovalScreen(state)
                else -> BakeryShell(
                    state = state,
                    lampStage = lampStage,
                    onLampStageChanged = updateLampStage,
                )
            }
        }
    }
}

internal fun moduleIcon(title: String) = when (title) {
    "Home" -> Icons.Default.Home
    "Factories" -> Icons.Default.Business
    "Settings" -> Icons.Default.Settings
    "Staff" -> Icons.Default.People
    "Attendance" -> Icons.Default.EventAvailable
    "Payroll" -> Icons.Default.Payments
    "Stock" -> Icons.Default.Inventory
    "Ledger" -> Icons.Default.ReceiptLong
    "Transfers" -> Icons.Default.SwapHoriz
    "Purchasing" -> Icons.Default.ShoppingCart
    "Production" -> Icons.Default.PrecisionManufacturing
    "Sales" -> Icons.Default.PointOfSale
    "Reports" -> Icons.Default.BarChart
    "Users" -> Icons.Default.ManageAccounts
    "Compliance" -> Icons.Default.Gavel
    "Owner Controls" -> Icons.Default.AdminPanelSettings
    else -> Icons.Default.Home
}

@Composable
private fun BakeryShell(
    state: BakeryAppState,
    lampStage: Int,
    onLampStageChanged: (Int) -> Unit,
) {
    val modules = buildList {
        // A block always hides a module. Otherwise the role default OR an
        // explicit per-user `allowed` module restriction shows it (Issue 3).
        if (state.canAccessModule(AppModules.PAYROLL, state.canUseWorkforceTools)) {
            addAll(listOf("Staff", "Attendance", "Payroll"))
        }
        if (state.canUseStockModule) {
            addAll(listOf("Stock", "Ledger"))
        }
        if (state.canUseTransfersModule) {
            add("Transfers")
        }
        if (state.canAccessModule(AppModules.PURCHASING, state.canUsePurchasing)) add("Purchasing")
        if (state.canAccessModule(AppModules.PRODUCTION, state.canUseProduction)) add("Production")
        if (state.canAccessModule(AppModules.SALES, state.canUseSales)) add("Sales")
        if (state.canAccessModule(AppModules.REPORTS, true)) add("Reports")
        if (state.isOwner) {
            add("Users")
            add("Compliance")
            add("Owner Controls")
        }
    }
    val destinations = buildList {
        add("Home")
        // Production Supervisors only get Factories when they cover multiple sites.
        if (state.role != BakeryRole.PRODUCTION_SUPERVISOR || state.factories.size > 1) {
            add("Factories")
        }
        addAll(modules)
        add("Settings")
    }
    var selectedDestination by remember { mutableStateOf("Home") }
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    var salesInitialTab by remember { mutableStateOf<String?>(null) }
    var purchasingInitialTab by remember { mutableStateOf<String?>(null) }
    var productionInitialTab by remember { mutableStateOf<String?>(null) }
    val currentModule = destinations.firstOrNull { it == selectedDestination } ?: "Home"
    val headerSurface = lampAccentSurface(lampAccent(lampStage))
    val onHeader = highContrastContent(headerSurface)
    val accentFill = MaterialTheme.colorScheme.primary
    val onAccentFill = highContrastContent(accentFill)
    val navigateToModule: (String, String?) -> Unit = { module, subTab ->
        when (module) {
            "Sales" -> salesInitialTab = subTab
            "Purchasing" -> purchasingInitialTab = subTab
            "Production" -> productionInitialTab = subTab
        }
        if (module in destinations) selectedDestination = module
    }
    val selectDestination: (String) -> Unit = { title ->
        salesInitialTab = null
        purchasingInitialTab = null
        productionInitialTab = null
        selectedDestination = title
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            LampNavigationDrawer(
                destinations = destinations,
                currentModule = currentModule,
                lampStage = lampStage,
                onStageChange = onLampStageChanged,
                onSelect = { title ->
                    selectDestination(title)
                    scope.launch { drawerState.close() }
                },
                onSignOut = {
                    scope.launch { drawerState.close() }
                    state.signOut {}
                },
                onClose = { scope.launch { drawerState.close() } },
            )
        },
    ) {
        Scaffold(
            topBar = {
                Surface(color = headerSurface, shadowElevation = 4.dp) {
                    Column {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(82.dp)
                                .padding(horizontal = 8.dp),
                        ) {
                            // Menu sits at the top-left; it opens the lamp-themed drawer.
                            Box(modifier = Modifier.align(Alignment.CenterStart)) {
                                IconButton(onClick = { scope.launch { drawerState.open() } }) {
                                    Icon(
                                        imageVector = Icons.Default.Menu,
                                        contentDescription = "Open navigation drawer",
                                        tint = onHeader,
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.align(Alignment.Center).padding(horizontal = 68.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                // The old blue PNG is now the animated lamp emblem at a
                                // larger app-bar size; the header control keeps only the lamp.
                                WhitelightLogo(size = 54.dp, showMonogram = false)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "White Light Bakery",
                                    style = BakeryHeadingStyle(
                                        base = MaterialTheme.typography.titleMedium,
                                        color = onHeader,
                                    ),
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            LampHeaderControl(
                                stage = lampStage,
                                onStageChange = onLampStageChanged,
                                compact = true,
                                showEmblem = false,
                                modifier = Modifier.align(Alignment.CenterEnd),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(
                                            onHeader.copy(alpha = 0.12f),
                                            onHeader.copy(alpha = 0.55f),
                                            onHeader.copy(alpha = 0.12f),
                                        ),
                                    ),
                                ),
                        )
                    }
                }
            },
            bottomBar = {
                val barSurface = lampWash(lampAccent(lampStage), 0.55f)
                val onBar = highContrastContent(barSurface)
                Surface(color = barSurface, shadowElevation = 8.dp) {
                    Column {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(
                                            Color.Transparent,
                                            accentFill,
                                            Color.Transparent,
                                        ),
                                    ),
                                ),
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 6.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            destinations.forEach { title ->
                                val active = title == currentModule
                                TextButton(
                                    onClick = { selectDestination(title) },
                                    colors = ButtonDefaults.textButtonColors(
                                        containerColor = if (active) accentFill else Color.Transparent,
                                        contentColor = if (active) {
                                            onAccentFill
                                        } else {
                                            onBar.copy(alpha = 0.82f)
                                        },
                                    ),
                                    modifier = Modifier.padding(horizontal = 2.dp),
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Icon(
                                            imageVector = moduleIcon(title),
                                            contentDescription = null,
                                            modifier = Modifier.size(20.dp),
                                        )
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = title,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            containerColor = AppBackground,
        ) { padding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
            ) {
                // Only the company header remains pinned. The factory scope,
                // destination title, tab pills and every form/list item are
                // rendered as the first content of each screen's one page scroll.
                CompositionLocalProvider(
                    LocalPageHeader provides {
                        ShellPageHeader(state = state, currentModule = currentModule)
                    },
                ) {
                    when (currentModule) {
                        "Factories" -> FactoriesScreen(state)
                        "Settings" -> SettingsScreen(
                            state = state,
                            onSignOut = { state.signOut {} },
                        )
                        "Staff" -> StaffListScreen(state, onNavigate = navigateToModule)
                        "Attendance" -> AttendanceScreen(state, onNavigate = navigateToModule)
                        "Payroll" -> PayrollScreen(state, onNavigate = navigateToModule)
                        "Stock" -> StockScreen(state, onNavigate = navigateToModule)
                        "Ledger" -> LedgerScreen(state)
                        "Transfers" -> TransfersScreen(state, onNavigate = navigateToModule)
                        "Purchasing" -> PurchasingScreen(state, initialTab = purchasingInitialTab)
                        "Production" -> ProductionScreen(state, initialTab = productionInitialTab)
                        "Sales" -> SalesScreen(state, initialTab = salesInitialTab, onNavigate = navigateToModule)
                        "Reports" -> ReportsScreen(state)
                        "Users" -> UsersScreen(state)
                        "Compliance" -> ComplianceScreen(state)
                        "Owner Controls" -> OwnerControlsScreen(state)
                        else -> HomeScreen(
                            state = state,
                            onOpenModule = { module, subTab ->
                                when (module) {
                                    "Sales" -> salesInitialTab = subTab
                                    "Purchasing" -> purchasingInitialTab = subTab
                                    "Production" -> productionInitialTab = subTab
                                }
                                if (module in destinations) selectedDestination = module
                            },
                        )
                    }
                }
            }
        }
    }
}

/** Scrolls with the page so it never steals height above a focused text field. */
@Composable
private fun ShellPageHeader(state: BakeryAppState, currentModule: String) {
    SurfaceCard(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Factory scope",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(8.dp))
                StatusPill(
                    text = if (state.selectedFactoryId == null) "All factories"
                    else state.factories.firstOrNull { it.id == state.selectedFactoryId }?.code ?: "Assigned",
                    tone = StatusTone.INFO,
                )
            }
            Spacer(Modifier.height(8.dp))
            if (state.canSelectAllFactories) {
                FactorySwitcher(
                    factories = state.factories,
                    selectedId = state.selectedFactoryId,
                    isOwner = true,
                    onSelect = { state.selectFactory(it) },
                )
            } else {
                val factory = state.factories.firstOrNull { it.id == state.selectedFactoryId }
                Text(
                    text = "Factory: ${factory?.code ?: "Not assigned"}",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            ErrorBanner(state.message, onDismiss = { state.clearMessage() })
        }
    }

    if (state.isLoading) {
        Spacer(Modifier.height(8.dp))
        LoadingState()
    }

    // Home is already highlighted in the bottom navigation bar; only show the
    // extra destination heading on module screens.
    if (currentModule != "Home") {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = moduleIcon(currentModule),
                contentDescription = null,
                tint = BrandPrimary,
            )
            Spacer(Modifier.width(10.dp))
            Column {
                Text(
                    text = "CURRENT DESTINATION",
                    style = MaterialTheme.typography.labelSmall,
                    color = MutedText,
                )
                Text(
                    text = currentModule,
                    style = BakeryHeadingStyle(
                        base = MaterialTheme.typography.titleLarge,
                        color = BrandPrimary,
                    ),
                )
            }
        }
    }
}
