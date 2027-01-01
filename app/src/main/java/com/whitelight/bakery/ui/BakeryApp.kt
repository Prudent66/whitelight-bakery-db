package com.whitelight.bakery.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.whitelight.bakery.shared.AppModules
import com.whitelight.bakery.shared.BakeryRole
import com.whitelight.bakery.shared.isSalesManagerRole
import com.whitelight.bakery.state.BakeryAppState
import com.whitelight.bakery.theme.AppBackground
import com.whitelight.bakery.theme.BakeryHeadingStyle
import com.whitelight.bakery.theme.BrandPrimary
import com.whitelight.bakery.theme.Highlight
import com.whitelight.bakery.theme.MutedText
import com.whitelight.bakery.theme.WhitelightTheme
import com.whitelight.bakery.theme.highContrastContent
import com.whitelight.bakery.ui.lamp.LampHeaderControl
import com.whitelight.bakery.ui.lamp.LampUiPreferences
import com.whitelight.bakery.ui.lamp.lampAccent
import com.whitelight.bakery.ui.lamp.lampShade
import com.whitelight.bakery.ui.lamp.rememberReducedMotion
import kotlinx.coroutines.launch

@Composable
fun BakeryApp() {
    val scope = rememberCoroutineScope()
    val state = remember(scope) { BakeryAppState(scope) }
    val context = LocalContext.current
    val reducedMotion = rememberReducedMotion()
    val lockController = remember(scope, reducedMotion) {
        GlassDoorTransitionController(scope, reducedMotion)
    }
    DisposableEffect(lockController) {
        onDispose { lockController.cancel() }
    }
    val focusManager = LocalFocusManager.current
    // AppState marks `isSignedIn` before its data load finishes. Keep the
    // Login room composed while sign-in is pending so the enter transition
    // starts over the login frame, never over a flashed workspace.
    var signInPending by remember(state) { mutableStateOf(false) }
    var enterHandled by remember(state) { mutableStateOf(false) }
    val requestSignOut: () -> Unit = remember(lockController, focusManager, state) {
        {
            focusManager.clearFocus()
            signInPending = false
            enterHandled = false
            lockController.requestSignOut { onComplete -> state.signOut(onComplete) }
        }
    }
    // Start the glass-door enter as soon as AppState flips `isSignedIn` after
    // auth, before its suspended data load finishes. The Login room stays
    // composed until the doors are shut and the workspace is ready behind them.
    LaunchedEffect(state.isSignedIn, signInPending, state.isApproved, state.isRemoved) {
        if (state.isSignedIn && signInPending && state.isApproved && !state.isRemoved && !enterHandled) {
            enterHandled = true
            signInPending = false
            lockController.requestEnter()
        }
    }
    var lampStage by remember(context) {
        mutableStateOf(LampUiPreferences.readStage(context))
    }
    val updateLampStage: (Int) -> Unit = { stage ->
        lampStage = stage
        LampUiPreferences.writeStage(context, stage)
    }
    WhitelightTheme(palette = lampShade(lampStage)) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(modifier = Modifier.fillMaxSize()) {
                val showLogin = !state.isSignedIn ||
                    signInPending ||
                    (lockController.phase.isEnterPhase && !lockController.showSignedInContent)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val closed = lockController.doorClosed.value
                                .takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
                            val scale = 1f - 0.10f * closed
                            scaleX = scale
                            scaleY = scale
                            alpha = 1f - 0.60f * closed
                        },
                ) {
                    if (showLogin) {
                        key(lockController.loginResetKey) {
                            SignInScreen(
                                state = state,
                                onLampStageChanged = updateLampStage,
                                onSignedIn = {
                                    if (state.isApproved && !state.isRemoved && !enterHandled) {
                                        enterHandled = true
                                        lockController.requestEnter()
                                    }
                                },
                                onSignInStarted = {
                                    signInPending = true
                                    enterHandled = false
                                },
                                onSignInFinished = { signInPending = false },
                                hideHeroEmblem = lockController.hideLoginEmblem,
                                onEmblemBoundsChanged = lockController::updateLoginEmblemBounds,
                            )
                        }
                    } else {
                        when {
                            state.isRemoved -> RemovedFromAppScreen(state, onSignOut = requestSignOut)
                            !state.isApproved -> AwaitingApprovalScreen(state, onSignOut = requestSignOut)
                            else -> BakeryShell(
                                state = state,
                                lampStage = lampStage,
                                onLampStageChanged = updateLampStage,
                                onRequestSignOut = requestSignOut,
                                hideHeaderEmblem = lockController.hideHeaderEmblem,
                                onHeaderEmblemBoundsChanged = lockController::updateHeaderEmblemBounds,
                                revealToken = lockController.revealToken,
                                counterToken = lockController.counterToken,
                            )
                        }
                    }
                }
                if (lockController.phase != GlassDoorPhase.Idle) {
                    GlassDoorLockOverlay(
                        accent = lampShade(lampStage).accent,
                        title = { lockController.title },
                        status = { lockController.status },
                        doorClosed = { lockController.doorClosed.value },
                        arcProgress = { lockController.arcProgress.value },
                        ringAlpha = { lockController.ringAlpha.value },
                        titleAlpha = { lockController.titleAlpha.value },
                        dustAlpha = { lockController.dustAlpha.value },
                        emblemProgress = { lockController.emblemProgress.value },
                        emblemToTarget = { lockController.emblemToTarget },
                        emblemFrom = { lockController.emblemFrom },
                        emblemTo = { lockController.emblemTo },
                        reducedMotion = reducedMotion,
                        modifier = Modifier.matchParentSize().zIndex(2f),
                    )
                }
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
    onRequestSignOut: () -> Unit,
    hideHeaderEmblem: Boolean,
    onHeaderEmblemBoundsChanged: (Rect) -> Unit,
    revealToken: Int,
    counterToken: Int,
) {
    val salesManagerScope = isSalesManagerRole(state.role)
    val modules = buildList {
        if (salesManagerScope) {
            // Sales Manager: only the Sales dashboard (with the production
            // output balance and production -> sales receipts).
            if (state.canAccessModule(AppModules.SALES, state.canUseSales)) add("Sales")
        } else {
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
    }
    val destinations = buildList {
        add("Home")
        if (!salesManagerScope) {
            // Production Supervisors only get Factories when they cover multiple sites.
            if (state.role != BakeryRole.PRODUCTION_SUPERVISOR || state.factories.size > 1) {
                add("Factories")
            }
            addAll(modules)
            add("Settings")
        } else {
            addAll(modules)
        }
    }
    var selectedDestination by remember { mutableStateOf("Home") }
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    var salesInitialTab by remember { mutableStateOf<String?>(null) }
    var purchasingInitialTab by remember { mutableStateOf<String?>(null) }
    var productionInitialTab by remember { mutableStateOf<String?>(null) }
    val currentModule = destinations.firstOrNull { it == selectedDestination } ?: "Home"
    val palette = lampShade(lampStage)
    val headerSurface = palette.header
    val onHeader = palette.headerText
    val accentFill = palette.accent
    val lampBeam = palette.lamp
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
                    // Close any open drawer before starting the lock transition.
                    scope.launch {
                        drawerState.close()
                        onRequestSignOut()
                    }
                },
                onClose = { scope.launch { drawerState.close() } },
            )
        },
    ) {
        Scaffold(
            topBar = {
                val headerRim = onHeader.copy(alpha = 0.22f)
                val headerSheenPhase = rememberLampSheenPhase("lamp-header-sheen")
                val headerSheenHighlight = lerp(Color.White, accentFill, 0.35f)
                Surface(color = Color.Transparent, shadowElevation = 0.dp) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        headerSurface.copy(alpha = 0.96f),
                                        headerSurface.copy(alpha = 0.92f),
                                        headerSurface.copy(alpha = 0.88f),
                                    ),
                                ),
                            )
                            .lampGlassSheen(headerSheenPhase, highlight = headerSheenHighlight)
                            .statusBarsPadding(),
                    ) {
                        // Crisp 1dp top rim for the clean glass header.
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(headerRim),
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(88.dp)
                                .padding(horizontal = 8.dp),
                        ) {
                            // Menu sits at the top-left; it opens the lamp-themed drawer.
                            Box(modifier = Modifier.align(Alignment.CenterStart)) {
                                LampGlassIconButton(
                                    onClick = { scope.launch { drawerState.open() } },
                                    imageVector = Icons.Default.Menu,
                                    contentDescription = "Open navigation drawer",
                                    tint = onHeader,
                                    sheenPhase = headerSheenPhase,
                                    sheenHighlight = headerSheenHighlight,
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .fillMaxWidth()
                                    .padding(start = 50.dp, end = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Start,
                            ) {
                                // Lamp sits LEFT of the logo and aims right toward it,
                                // tucked next to the menu toggle like the glass header.
                                LampHeaderControl(
                                    stage = lampStage,
                                    onStageChange = onLampStageChanged,
                                    compact = true,
                                    showEmblem = false,
                                )
                                Spacer(Modifier.width(2.dp))
                                // The old blue PNG is now the animated lamp emblem at a
                                // larger app-bar size; the header control keeps only the lamp.
                                Box(
                                    modifier = Modifier
                                        .size(68.dp)
                                        .onGloballyPositioned {
                                            onHeaderEmblemBoundsChanged(it.boundsInRootUnscaled())
                                        }
                                        .graphicsLayer {
                                            alpha = if (hideHeaderEmblem) 0f else 1f
                                        },
                                ) {
                                    WhitelightLogo(size = 68.dp, showMonogram = false)
                                }
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "WHITE LIGHT BAKERY",
                                    style = BakeryHeadingStyle(
                                        base = MaterialTheme.typography.titleMedium.copy(
                                            fontSize = 18.sp,
                                            lineHeight = 20.sp,
                                        ),
                                        color = onHeader,
                                    ).copy(
                                        fontWeight = FontWeight.ExtraBold,
                                        letterSpacing = 0.6.sp,
                                    ),
                                    modifier = Modifier.weight(1f, fill = false),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        // 1dp bottom rim + lamp-beam accent line feeding the surface below.
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(headerRim),
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.dp)
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(
                                            Color.Transparent,
                                            lampBeam.copy(alpha = 0.80f),
                                            Color.Transparent,
                                        ),
                                    ),
                                ),
                        )
                    }
                }
            },
            bottomBar = {
                val onBar = palette.dark
                val barRim = palette.dark.copy(alpha = 0.20f)
                val activeBarContent = highContrastContent(accentFill)
                val barSheenPhase = rememberLampSheenPhase("lamp-bottom-bar-sheen")
                // Translucent lamp-tinted navigation shelf with 1dp top/bottom
                // rims, safe-area padding and a subtle periodic glass sweep.
                Surface(
                    color = Color.Transparent,
                    shadowElevation = 4.dp,
                ) {
                    Column(
                        modifier = Modifier
                            .background(palette.background.copy(alpha = 0.94f))
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        palette.header.copy(alpha = 0.18f),
                                        palette.header.copy(alpha = 0.06f),
                                        Color.Transparent,
                                    ),
                                ),
                            )
                            .lampGlassSheen(barSheenPhase),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(barRim),
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.dp)
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(
                                            Color.Transparent,
                                            palette.accent.copy(alpha = 0.85f),
                                            Color.Transparent,
                                        ),
                                    ),
                                ),
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 6.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            destinations.forEachIndexed { navIndex, title ->
                                val active = title == currentModule
                                StaggeredReveal(
                                    index = 3 + navIndex,
                                    trigger = revealToken,
                                ) {
                                    BakeryButton(
                                        onClick = { selectDestination(title) },
                                        shape = RoundedCornerShape(18.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = if (active) accentFill else Color.Transparent,
                                            contentColor = if (active) activeBarContent else onBar.copy(alpha = 0.80f),
                                            disabledContainerColor = if (active) {
                                                accentFill.copy(alpha = 0.5f)
                                            } else {
                                                Color.Transparent
                                            },
                                            disabledContentColor = if (active) {
                                                activeBarContent.copy(alpha = 0.55f)
                                            } else {
                                                onBar.copy(alpha = 0.4f)
                                            },
                                        ),
                                        lightShadow = Color.Transparent,
                                        darkShadow = if (active) {
                                            Color.Black.copy(alpha = 0.28f)
                                        } else {
                                            Color.Transparent
                                        },
                                        tightShadow = active,
                                        focusRingColor = if (active) activeBarContent else palette.accent,
                                        rimColor = if (active) {
                                            activeBarContent.copy(alpha = 0.32f)
                                        } else {
                                            Color.Transparent
                                        },
                                        sheen = false,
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
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(barRim),
                        )
                    }
                }
            },
            containerColor = MaterialTheme.colorScheme.background,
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
                            onSignOut = onRequestSignOut,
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
                            revealToken = revealToken,
                            counterToken = counterToken,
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
                tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.width(10.dp))
            Column {
                Text(
                    text = "CURRENT DESTINATION",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = currentModule,
                    style = BakeryHeadingStyle(
                        base = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                    ),
                )
            }
        }
    }
}
