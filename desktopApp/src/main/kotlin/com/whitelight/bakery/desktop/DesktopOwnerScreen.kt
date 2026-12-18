package com.whitelight.bakery.desktop

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.TooltipArea
import androidx.compose.foundation.TooltipPlacement
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Inventory
import androidx.compose.material.icons.filled.ManageAccounts
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MenuOpen
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material.icons.filled.PrecisionManufacturing
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.whitelight.bakery.desktop.lamp.LampHeaderControl
import com.whitelight.bakery.desktop.lamp.lampAccent

private data class DesktopModule(
    val title: String,
    val icon: ImageVector,
)

private val DESKTOP_MODULES = listOf(
    DesktopModule("Overview", Icons.Default.Home),
    DesktopModule("Factories", Icons.Default.Business),
    DesktopModule("Staff", Icons.Default.People),
    DesktopModule("Attendance", Icons.Default.EventAvailable),
    DesktopModule("Payroll", Icons.Default.Payments),
    DesktopModule("Stock", Icons.Default.Inventory),
    DesktopModule("Ledger", Icons.Default.ReceiptLong),
    DesktopModule("Transfers", Icons.Default.SwapHoriz),
    DesktopModule("Purchasing", Icons.Default.ShoppingCart),
    DesktopModule("Production", Icons.Default.PrecisionManufacturing),
    DesktopModule("Sales", Icons.Default.PointOfSale),
    DesktopModule("Reports", Icons.Default.BarChart),
    DesktopModule("Users", Icons.Default.ManageAccounts),
    DesktopModule("Compliance", Icons.Default.Gavel),
    DesktopModule("Owner Controls", Icons.Default.AdminPanelSettings),
)

/** Owner-only host with a collapsible vertical navigation sidebar and a Back/Home top bar. */
@Composable
fun DesktopOwnerScreen(
    state: DesktopAppState,
    lampStage: Int,
    onLampStageChanged: (Int) -> Unit,
) {
    var tab by remember { mutableStateOf(0) }
    var collapsed by remember { mutableStateOf(false) }
    var salesInitialTab by remember { mutableStateOf<String?>(null) }
    var purchasingInitialTab by remember { mutableStateOf<String?>(null) }
    var productionInitialTab by remember { mutableStateOf<String?>(null) }
    val visibleModules = DESKTOP_MODULES.filter { state.canAccessDestination(it.title) }
    LaunchedEffect(visibleModules.size) {
        if (tab >= visibleModules.size) tab = 0
    }
    val navigateToModule: (String, String?) -> Unit = { module, subTab ->
        when (module) {
            "Sales" -> salesInitialTab = subTab
            "Purchasing" -> purchasingInitialTab = subTab
            "Production" -> productionInitialTab = subTab
        }
        val index = visibleModules.indexOfFirst { it.title == module }
        if (index >= 0) tab = index
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val compactWindow = maxWidth < 760.dp
        val autoCollapse = maxWidth < 980.dp
        LaunchedEffect(autoCollapse) {
            if (autoCollapse) collapsed = true
        }
        // autoCollapse only seeds the initial state; the toggle always wins so the
        // user can expand the sidebar again on a narrow window.
        val isCollapsed = collapsed
        val selectedModule = visibleModules.getOrNull(tab) ?: visibleModules.firstOrNull()
        val selectedTitle = selectedModule?.title ?: "Overview"
        val expandedSidebarWidth = when {
            maxWidth < 560.dp -> 200.dp
            compactWindow -> 220.dp
            else -> 252.dp
        }

        Column(modifier = Modifier.fillMaxSize()) {
            DesktopOwnerTopBar(
                selectedTitle = selectedTitle,
                lampStage = lampStage,
                onLampStageChanged = onLampStageChanged,
                onHome = {
                    salesInitialTab = null
                    purchasingInitialTab = null
                    productionInitialTab = null
                    tab = 0
                },
            )
            Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                DesktopSidebar(
                    modules = visibleModules,
                    selectedTab = tab,
                    collapsed = isCollapsed,
                    expandedWidth = expandedSidebarWidth,
                    onToggle = { collapsed = !collapsed },
                    onSelect = {
                        salesInitialTab = null
                        purchasingInitialTab = null
                        productionInitialTab = null
                        tab = it
                    },
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .background(DesktopBackground),
                ) {
                    // The content inset lives inside each screen's scroll
                    // container, so the right-hand scrollbar sits at the true
                    // window edge instead of being pushed inward by shell padding.
                    CompositionLocalProvider(
                        LocalDesktopContentInsets provides (if (compactWindow) 16.dp else 24.dp),
                    ) {
                        when (selectedModule?.title) {
                            "Factories" -> DesktopFactoriesScreen(state)
                            "Staff" -> DesktopStaffScreen(state, onNavigate = navigateToModule)
                            "Attendance" -> DesktopAttendanceScreen(state, onNavigate = navigateToModule)
                            "Payroll" -> DesktopPayrollScreen(state, onNavigate = navigateToModule)
                            "Stock" -> DesktopStockScreen(state, onNavigate = navigateToModule)
                            "Ledger" -> DesktopLedgerScreen(state)
                            "Transfers" -> DesktopTransferScreen(state, onNavigate = navigateToModule)
                            "Purchasing" -> DesktopPurchasingScreen(state, initialTab = purchasingInitialTab)
                            "Production" -> DesktopProductionScreen(state, initialTab = productionInitialTab)
                            "Sales" -> DesktopSalesScreen(state, initialTab = salesInitialTab, onNavigate = navigateToModule)
                            "Reports" -> DesktopReportsScreen(state)
                            "Users" -> DesktopUsersScreen(state)
                            "Compliance" -> DesktopComplianceScreen(state)
                            "Owner Controls" -> DesktopOwnerControlsScreen(state)
                            else -> OwnerDashboardScreen(
                                state = state,
                                onOpenModule = { module, subTab ->
                                    when (module) {
                                        "Sales" -> salesInitialTab = subTab
                                        "Purchasing" -> purchasingInitialTab = subTab
                                        "Production" -> productionInitialTab = subTab
                                    }
                                    val index = visibleModules.indexOfFirst { it.title == module }
                                    if (index >= 0) tab = index
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DesktopOwnerTopBar(
    selectedTitle: String,
    lampStage: Int,
    onLampStageChanged: (Int) -> Unit,
    onHome: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.primaryContainer, shadowElevation = 4.dp) {
        Column {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val compact = maxWidth < 900.dp
                val veryCompact = maxWidth < 760.dp
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (compact) 92.dp else 112.dp)
                        .padding(horizontal = if (compact) 12.dp else 24.dp),
                ) {
                    // Back navigation sits at the start so the centred brand owns the header.
                    Box(modifier = Modifier.align(Alignment.CenterStart)) {
                        if (selectedTitle != "Overview") {
                            if (veryCompact) {
                                IconButton(onClick = onHome) {
                                    Icon(
                                        imageVector = Icons.Default.ArrowBack,
                                        contentDescription = "Back to Overview",
                                        tint = DesktopPrimary,
                                    )
                                }
                            } else {
                                TextButton(onClick = onHome) {
                                    Icon(
                                        imageVector = Icons.Default.ArrowBack,
                                        contentDescription = "Back to Overview",
                                        tint = DesktopPrimary,
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        "Back / Home (Overview)",
                                        color = DesktopPrimary,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                            }
                        }
                    }

                    // Prominent, centred brand block at the top of the app shell.
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            WhitelightLogo(
                                size = when {
                                    veryCompact -> 44.dp
                                    compact -> 56.dp
                                    else -> 72.dp
                                },
                            )
                            Spacer(Modifier.width(if (compact) 10.dp else 14.dp))
                            Text(
                                "Whitelight Bakery",
                                style = when {
                                    veryCompact -> MaterialTheme.typography.titleMedium
                                    compact -> MaterialTheme.typography.headlineSmall
                                    else -> MaterialTheme.typography.headlineMedium
                                },
                                color = DesktopPrimary,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (!veryCompact) {
                            Text(
                                "EST. 2019 · Owner dashboard · $selectedTitle",
                                style = MaterialTheme.typography.labelMedium,
                                color = DesktopMuted,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    if (compact) {
                        LampHeaderControl(
                            stage = lampStage,
                            onStageChange = onLampStageChanged,
                            compact = true,
                            showEmblem = false,
                            modifier = Modifier.align(Alignment.CenterEnd),
                        )
                    } else {
                        Row(
                            modifier = Modifier.align(Alignment.CenterEnd),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            DesktopStatusPill("Owner access", DesktopStatusTone.INFO)
                            LampHeaderControl(
                                stage = lampStage,
                                onStageChange = onLampStageChanged,
                                compact = false,
                                showEmblem = false,
                            )
                        }
                    }
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(
                        Brush.horizontalGradient(
                            listOf(
                                Color.Transparent,
                                lampAccent(lampStage).copy(alpha = 1f),
                                Color.Transparent,
                            ),
                        ),
                    ),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DesktopSidebar(
    modules: List<DesktopModule>,
    selectedTab: Int,
    collapsed: Boolean,
    expandedWidth: Dp,
    onToggle: () -> Unit,
    onSelect: (Int) -> Unit,
) {
    val sidebarWidth by animateDpAsState(
        targetValue = if (collapsed) 84.dp else expandedWidth,
        animationSpec = tween(durationMillis = 180),
        label = "desktopSidebarWidth",
    )
    Box(
        modifier = Modifier
            .width(sidebarWidth)
            .fillMaxHeight()
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = if (collapsed) 8.dp else 14.dp, vertical = 14.dp),
    ) {
        BakeryScrollableColumn(modifier = Modifier.fillMaxSize()) {
            if (collapsed) {
                // The collapsed rail is only 68dp wide inside its padding, so the
                // toggle and brand mark are stacked instead of competing for width.
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    IconButton(onClick = onToggle) {
                        Icon(
                            imageVector = Icons.Default.Menu,
                            contentDescription = "Expand navigation",
                            tint = DesktopPrimary,
                        )
                    }
                    WhitelightLogo(size = 48.dp)
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        WhitelightLogo(size = 54.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Whitelight Bakery",
                                style = MaterialTheme.typography.titleSmall,
                                color = DesktopPrimary,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                "Owner dashboard",
                                style = MaterialTheme.typography.labelSmall,
                                color = DesktopMuted,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    IconButton(onClick = onToggle) {
                        Icon(
                            imageVector = Icons.Default.MenuOpen,
                            contentDescription = "Collapse navigation",
                            tint = DesktopPrimary,
                        )
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            modules.forEachIndexed { index, module ->
                val selected = index == selectedTab
                val itemContent: @Composable () -> Unit = {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (selected) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    Color.Transparent
                                },
                            )
                            .clickable { onSelect(index) }
                            .padding(horizontal = if (collapsed) 0.dp else 12.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = if (collapsed) Arrangement.Center else Arrangement.Start,
                    ) {
                        Icon(
                            imageVector = module.icon,
                            contentDescription = module.title,
                            tint = if (selected) MaterialTheme.colorScheme.primary else DesktopMuted,
                            modifier = Modifier.size(21.dp),
                        )
                        if (!collapsed) {
                            Spacer(Modifier.width(12.dp))
                            Text(
                                module.title,
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else DesktopMuted,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                if (collapsed) {
                    // A hover label keeps every destination discoverable without
                    // forcing the full drawer open.
                    TooltipArea(
                        tooltip = {
                            Surface(
                                color = DesktopPrimary,
                                contentColor = DesktopWhite,
                                shape = RoundedCornerShape(8.dp),
                                shadowElevation = 4.dp,
                            ) {
                                Text(
                                    module.title,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        },
                        delayMillis = 250,
                        tooltipPlacement = TooltipPlacement.CursorPoint(
                            offset = DpOffset(12.dp, 0.dp),
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        itemContent()
                    }
                } else {
                    itemContent()
                }
                Spacer(Modifier.height(3.dp))
            }
        }
    }
}
