package com.whitelight.bakery.desktop

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollbarStyle
import androidx.compose.foundation.TooltipArea
import androidx.compose.foundation.TooltipPlacement
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.Check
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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.whitelight.bakery.desktop.lamp.LampHeaderControl
import com.whitelight.bakery.desktop.lamp.lampShade

/** Lamp-tinted translucent glass fill used by every sidebar row and button. */
private fun sidebarGlassFill(onPanel: Color, accent: Color): Brush {
    val lightPanel = onPanel.red < 0.5f
    return Brush.verticalGradient(
        colors = listOf(
            Color.White.copy(alpha = if (lightPanel) 0.44f else 0.16f),
            accent.copy(alpha = if (lightPanel) 0.10f else 0.08f),
            Color.White.copy(alpha = if (lightPanel) 0.16f else 0.045f),
        ),
    )
}

/** Active accent glass gradient that only moves away from the chosen ink. */
private fun sidebarActiveGlassFill(accent: Color, ink: Color): Brush {
    val away = if (ink.luminance() < 0.5f) Color.White else Color.Black
    val bottom = lerp(accent, away, 0.10f)
    return Brush.verticalGradient(listOf(accent, bottom))
}

/** Crisp 1dp inner hairline tuned for dark and light lamp headers. */
private fun sidebarGlassHairline(onPanel: Color): Color =
    desktopHighContrastContent(onPanel).copy(alpha = if (onPanel.red < 0.5f) 0.22f else 0.28f)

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
    onSignOut: () -> Unit,
    hideHeaderEmblem: Boolean = false,
    onHeaderEmblemBoundsChanged: (Rect) -> Unit = {},
    revealToken: Int = 0,
    counterToken: Int = 0,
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
            maxWidth < 560.dp -> 208.dp
            compactWindow -> 232.dp
            else -> 268.dp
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
                hideHeaderEmblem = hideHeaderEmblem,
                onHeaderEmblemBoundsChanged = onHeaderEmblemBoundsChanged,
            )
            Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                DesktopSidebar(
                    modules = visibleModules,
                    selectedTab = tab,
                    lampStage = lampStage,
                    onLampStageChange = onLampStageChanged,
                    collapsed = isCollapsed,
                    expandedWidth = expandedSidebarWidth,
                    onToggle = { collapsed = !collapsed },
                    onSelect = {
                        salesInitialTab = null
                        purchasingInitialTab = null
                        productionInitialTab = null
                        tab = it
                    },
                    revealToken = revealToken,
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .background(MaterialTheme.colorScheme.background),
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
                                onSignOut = onSignOut,
                                revealToken = revealToken,
                                counterToken = counterToken,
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
    hideHeaderEmblem: Boolean,
    onHeaderEmblemBoundsChanged: (Rect) -> Unit,
) {
    val palette = lampShade(lampStage)
    val barSurface = palette.header
    val onBar = palette.headerText
    val headerRim = onBar.copy(alpha = 0.22f)
    val headerSheenPhase = rememberLampSheenPhase("desktop-header-sheen")
    val headerSheenHighlight = lerp(Color.White, palette.accent, 0.35f)
    Surface(color = Color.Transparent, shadowElevation = 0.dp) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            barSurface.copy(alpha = 0.96f),
                            barSurface.copy(alpha = 0.92f),
                            barSurface.copy(alpha = 0.88f),
                        ),
                    ),
                )
                .lampGlassSheen(headerSheenPhase, highlight = headerSheenHighlight),
        ) {
            // Crisp 1dp top rim for the clean glass header.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(headerRim),
            )
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val compact = maxWidth < 940.dp
                val veryCompact = maxWidth < 760.dp
                val showBackLabel = maxWidth >= 1120.dp
                val showBadge = maxWidth >= 620.dp
                val sidePadding = if (compact) 12.dp else 24.dp
                // Reserve the left (back + lamp) and right (role badge) zones
                // so the centered brand lockup can grow without ever colliding
                // with either edge, even on standard desktop window sizes.
                val lampReserved = if (compact) 66.dp else 88.dp
                val backReserved = if (selectedTitle != "Overview") {
                    (if (showBackLabel) 208.dp else 56.dp)
                } else {
                    0.dp
                }
                val leftReserved = backReserved + lampReserved + 12.dp
                val rightReserved = if (showBadge) 128.dp else 16.dp
                val brandMaxWidth = (maxWidth - sidePadding * 2 - maxOf(leftReserved, rightReserved) * 2)
                    .coerceAtLeast(180.dp)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (compact) 112.dp else 134.dp)
                        .padding(horizontal = sidePadding),
                ) {
                    // Top-left stays untouched: back navigation plus the pull-cord
                    // lamp control, whose beam aims right toward the centered brand.
                    Row(
                        modifier = Modifier.align(Alignment.CenterStart),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (selectedTitle != "Overview") {
                            if (showBackLabel) {
                                TextButton(onClick = onHome) {
                                    Icon(
                                        imageVector = Icons.Default.ArrowBack,
                                        contentDescription = "Back to Overview",
                                        tint = onBar,
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        "Back / Home (Overview)",
                                        color = onBar,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                            } else {
                                LampGlassIconButton(
                                    onClick = onHome,
                                    imageVector = Icons.Default.ArrowBack,
                                    contentDescription = "Back to Overview",
                                    tint = onBar,
                                    sheenPhase = headerSheenPhase,
                                    sheenHighlight = headerSheenHighlight,
                                )
                            }
                            Spacer(Modifier.width(if (compact) 6.dp else 12.dp))
                        }
                        LampHeaderControl(
                            stage = lampStage,
                            onStageChange = onLampStageChanged,
                            compact = compact,
                            showEmblem = false,
                        )
                    }

                    // Circular logo + bold all-caps title centered horizontally
                    // across the whole header bar, sized up cleanly and capped so
                    // the right-side role badge is never overlapped.
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .widthIn(max = brandMaxWidth),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            val logoSize = when {
                                veryCompact -> 68.dp
                                compact -> 82.dp
                                else -> 108.dp
                            }
                            Box(
                                modifier = Modifier
                                    .size(logoSize)
                                    .onGloballyPositioned {
                                        onHeaderEmblemBoundsChanged(it.boundsInRootUnscaled())
                                    }
                                    .graphicsLayer {
                                        alpha = if (hideHeaderEmblem) 0f else 1f
                                    },
                            ) {
                                WhitelightLogo(size = logoSize)
                            }
                            val titleGap = if (compact) 8.dp else 12.dp
                            Spacer(Modifier.width(titleGap))
                            Text(
                                "WHITE LIGHT BAKERY",
                                modifier = Modifier.widthIn(max = (brandMaxWidth - logoSize - titleGap).coerceAtLeast(80.dp)),
                                style = when {
                                    veryCompact -> MaterialTheme.typography.headlineSmall.copy(
                                        fontSize = 22.sp,
                                        lineHeight = 26.sp,
                                    )
                                    compact -> MaterialTheme.typography.headlineMedium.copy(
                                        fontSize = 30.sp,
                                        lineHeight = 36.sp,
                                    )
                                    else -> MaterialTheme.typography.headlineLarge.copy(
                                        fontSize = 38.sp,
                                        lineHeight = 44.sp,
                                    )
                                },
                                color = onBar,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 1.sp,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (!veryCompact) {
                            Text(
                                "EST. 2019 · Owner dashboard · $selectedTitle",
                                style = MaterialTheme.typography.labelMedium,
                                color = onBar.copy(alpha = 0.78f),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    // Role badge stays pinned to the far right edge.
                    if (showBadge) {
                        Box(modifier = Modifier.align(Alignment.CenterEnd)) {
                            DesktopStatusPill("Owner access", DesktopStatusTone.INFO)
                        }
                    }
                }
            }
            // 1dp bottom rim + lamp-beam accent line separating header from content.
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
                                palette.lamp.copy(alpha = 0.80f),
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
    lampStage: Int,
    onLampStageChange: (Int) -> Unit,
    collapsed: Boolean,
    expandedWidth: Dp,
    onToggle: () -> Unit,
    onSelect: (Int) -> Unit,
    revealToken: Int = 0,
) {
    val sidebarWidth by animateDpAsState(
        targetValue = if (collapsed) 84.dp else expandedWidth,
        animationSpec = tween(durationMillis = 180),
        label = "desktopSidebarWidth",
    )
    val palette = lampShade(lampStage)
    val panelBase = palette.background
    val panelHeader = palette.header
    val onPanel = palette.headerText
    val panelIsLight = onPanel.red < 0.5f
    val accentFill = palette.accent
    val onAccentFill = palette.on
    val selectedRowInk = desktopHighContrastContent(accentFill)
    val sidebarSheenPhase = rememberLampSheenPhase("desktop-sidebar-sheen")
    val sidebarSheenHighlight = lerp(Color.White, accentFill, 0.35f)
    val itemFill = sidebarGlassFill(onPanel, accentFill)
    val itemHairline = sidebarGlassHairline(onPanel)
    // High-contrast, fully opaque rail scrollbar: the thumb and track read
    // clearly against both dark and light lamp shades and sit in their own
    // right-edge gutter, so they never overlap menu buttons or labels.
    val sidebarScrollbarStyle = ScrollbarStyle(
        minimalHeight = 44.dp,
        thickness = 10.dp,
        shape = RoundedCornerShape(5.dp),
        hoverDurationMillis = 150,
        unhoverColor = lerp(panelHeader, onPanel, 0.78f),
        hoverColor = onPanel,
    )
    val sidebarScrollbarTrack = lerp(panelHeader, onPanel, 0.24f)
    Row(
        modifier = Modifier
            .width(sidebarWidth)
            .fillMaxHeight()
            .clipToBounds()
            .background(panelBase),
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                // Translucent header gradient matching the Android drawer and
                // the prototype `aside`, with a 1dp rim.
                .background(
                    Brush.verticalGradient(
                        listOf(
                            panelHeader.copy(alpha = 0.94f),
                            panelHeader.copy(alpha = 0.88f),
                            panelHeader.copy(alpha = 0.82f),
                        ),
                    ),
                )
                .lampGlassSheen(sidebarSheenPhase, highlight = sidebarSheenHighlight)
                .border(1.dp, onPanel.copy(alpha = 0.18f)),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Pinned header: only the brand card (logo, title/subtitle and
                // the collapse/expand toggle) stays fixed at the top of the
                // rail. The lamp card lives inside the scroll container so it
                // scrolls out of view with the navigation list.
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = if (collapsed) 8.dp else 14.dp,
                            end = if (collapsed) 12.dp else 18.dp,
                            top = 14.dp,
                        ),
                ) {
                if (collapsed) {
                    // The collapsed rail shows only the expand toggle; the brand
                    // mark and lamp live in the expanded header and in the top bar.
                    val collapsedHeaderShape = RoundedCornerShape(16.dp)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(itemFill, collapsedHeaderShape)
                            .border(1.dp, itemHairline, collapsedHeaderShape)
                            .lampGlassSheen(sidebarSheenPhase, highlight = sidebarSheenHighlight, alpha = 0.14f)
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        LampGlassIconButton(
                            onClick = onToggle,
                            imageVector = Icons.Default.Menu,
                            contentDescription = "Expand navigation",
                            tint = onPanel,
                            sheenPhase = sidebarSheenPhase,
                            sheenHighlight = sidebarSheenHighlight,
                        )
                    }
                } else {
                    val headerShape = RoundedCornerShape(18.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(itemFill, headerShape)
                            .border(1.dp, itemHairline, headerShape)
                            .lampGlassSheen(sidebarSheenPhase, highlight = sidebarSheenHighlight, alpha = 0.14f)
                            .padding(horizontal = 10.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            WhitelightLogo(size = 68.dp)
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "White Light Bakery",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = onPanel,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    "Owner dashboard",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = onPanel.copy(alpha = 0.74f),
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        LampGlassIconButton(
                            onClick = onToggle,
                            imageVector = Icons.Default.MenuOpen,
                            contentDescription = "Collapse navigation",
                            tint = onPanel,
                            sheenPhase = sidebarSheenPhase,
                            sheenHighlight = sidebarSheenHighlight,
                        )
                    }
                }
                }
                // Keep the rail's content insets inside the scroll container so
                // the scrollbar docks at the rail's right edge instead of sitting
                // over menu buttons and labels. Expanded content keeps its
                // original 14dp inset, leaving a clear 4dp gutter beside the
                // 10dp scrollbar.
                BakeryScrollableColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = if (collapsed) 8.dp else 14.dp,
                            end = if (collapsed) 12.dp else 18.dp,
                            top = 14.dp,
                            bottom = 14.dp,
                        ),
                    scrollbarStyle = sidebarScrollbarStyle,
                    scrollbarTrackColor = sidebarScrollbarTrack,
                ) {
                if (!collapsed) {
                    val lampRowShape = RoundedCornerShape(14.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(itemFill, lampRowShape)
                            .border(1.dp, itemHairline, lampRowShape)
                            .lampGlassSheen(sidebarSheenPhase, highlight = sidebarSheenHighlight, alpha = 0.12f)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LampHeaderControl(
                            stage = lampStage,
                            onStageChange = onLampStageChange,
                            compact = false,
                            showEmblem = false,
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "LAMP SHADE",
                                style = MaterialTheme.typography.labelSmall,
                                color = onPanel.copy(alpha = 0.82f),
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false,
                            )
                            Text(
                                "Pull the cord to cycle colors",
                                style = MaterialTheme.typography.bodySmall,
                                color = onPanel.copy(alpha = 0.72f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }
                modules.forEachIndexed { index, module ->
                    val selected = index == selectedTab
                    val itemContent: @Composable () -> Unit = {
                        val rowContent by animateColorAsState(
                            targetValue = if (selected) selectedRowInk else onPanel,
                            animationSpec = tween(durationMillis = 200),
                            label = "desktop-sidebar-row-content",
                        )
                        DesktopBakeryButton(
                            onClick = { onSelect(index) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(
                                horizontal = if (collapsed) 0.dp else 12.dp,
                                vertical = 11.dp,
                            ),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.Transparent,
                                contentColor = rowContent,
                                disabledContainerColor = Color.Transparent,
                                disabledContentColor = rowContent.copy(alpha = 0.55f),
                            ),
                            containerBrush = if (selected) {
                                sidebarActiveGlassFill(accentFill, selectedRowInk)
                            } else {
                                itemFill
                            },
                            lightShadow = Color.Transparent,
                            darkShadow = Color.Black.copy(alpha = if (panelIsLight) 0.26f else 0.36f),
                            tightShadow = true,
                            glassHairline = if (selected) {
                                selectedRowInk.copy(alpha = 0.32f)
                            } else {
                                itemHairline
                            },
                            focusRingColor = if (selected) selectedRowInk else accentFill,
                            rimColor = Color.Transparent,
                            sheen = true,
                            sheenPhase = sidebarSheenPhase,
                            sheenAlpha = 0.22f,
                            sheenHighlight = if (selected) {
                                Color.White
                            } else {
                                sidebarSheenHighlight
                            },
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement =
                                    if (collapsed) Arrangement.Center else Arrangement.Start,
                            ) {
                                Icon(
                                    imageVector = module.icon,
                                    contentDescription = module.title,
                                    tint = rowContent,
                                    modifier = Modifier.size(21.dp),
                                )
                                if (!collapsed) {
                                    Spacer(Modifier.width(12.dp))
                                    Text(
                                        module.title,
                                        modifier = Modifier.weight(1f),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = rowContent,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (selected) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = "Active destination",
                                            tint = rowContent,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                    StaggeredReveal(
                        index = 5 + index,
                        trigger = revealToken,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (collapsed) {
                            // A hover label keeps every destination discoverable without
                            // forcing the full drawer open.
                            TooltipArea(
                                tooltip = {
                                    Surface(
                                        color = accentFill,
                                        contentColor = onAccentFill,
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
                    }
                    Spacer(Modifier.height(3.dp))
                }
                }
            }
        }
        // 1dp lamp-tinted rim along the sidebar's inner edge.
        Box(
            modifier = Modifier
                .width(1.dp)
                .fillMaxHeight()
                .background(onPanel.copy(alpha = 0.30f)),
        )
    }
}
