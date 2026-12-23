package com.whitelight.bakery.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExitToApp
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.whitelight.bakery.ui.lamp.LampHeaderControl
import com.whitelight.bakery.ui.lamp.WhitelightLampEmblem
import com.whitelight.bakery.ui.lamp.lampIsLit
import com.whitelight.bakery.ui.lamp.lampShade

private val DrawerShape = RoundedCornerShape(topEnd = 26.dp, bottomEnd = 26.dp)

/**
 * Lamp-reactive navigation drawer synced to the seven-token `bakery_ui.html`
 * shade table: a translucent header-tinted glass gradient (`--h` at 94%/82%),
 * 1dp rim border, `--ht` foreground, exact active accent/on pill and checkmark,
 * plus status/navigation safe-area padding. `--bg` sits behind the gradient so
 * the panel stays translucent as the shade changes.
 */
@Composable
internal fun LampNavigationDrawer(
    destinations: List<String>,
    currentModule: String,
    lampStage: Int,
    onStageChange: (Int) -> Unit,
    onSelect: (String) -> Unit,
    onSignOut: () -> Unit,
    onClose: () -> Unit,
) {
    val palette = lampShade(lampStage)
    val accent = palette.accent
    val background = palette.background
    val header = palette.header
    val onBackground = palette.headerText
    val accentFill = palette.accent
    val onAccent = palette.on
    val scrollState = rememberScrollState()
    val lightPanel = isLightPanel(onBackground)

    ModalDrawerSheet(
        drawerShape = DrawerShape,
        drawerContainerColor = background,
        drawerContentColor = onBackground,
        drawerTonalElevation = 0.dp,
        // We apply the vertical safe-area insets explicitly below so the
        // drawer gradient/rim also covers the status and navigation bar zones.
        windowInsets = WindowInsets(0, 0, 0, 0),
        modifier = Modifier
            .width(312.dp)
            .fillMaxHeight(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                // Translucent header tint over the lamp background, matching
                // the blurred `aside` gradient in bakery_ui.html.
                .background(
                    Brush.verticalGradient(
                        listOf(
                            header.copy(alpha = 0.94f),
                            header.copy(alpha = 0.88f),
                            header.copy(alpha = 0.82f),
                        ),
                    ),
                )
                // 1dp crisp rim around the drawer edge.
                .border(1.dp, onBackground.copy(alpha = 0.24f), DrawerShape)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                WhitelightLampEmblem(
                    accent = accent,
                    lit = lampIsLit(lampStage),
                    modifier = Modifier.size(76.dp),
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "White Light Bakery",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.4.sp,
                        ),
                        color = onBackground,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "BAKERY WORKSPACE",
                        style = MaterialTheme.typography.labelSmall,
                        letterSpacing = 1.8.sp,
                        color = onBackground.copy(alpha = 0.74f),
                    )
                }
                IconButton(onClick = onClose) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close navigation drawer",
                        tint = onBackground,
                    )
                }
            }

            DrawerRule(color = onBackground)

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "LAMP SHADE",
                        style = MaterialTheme.typography.labelSmall,
                        letterSpacing = 2.2.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = onBackground.copy(alpha = 0.78f),
                    )
                    Text(
                        text = "Pull the cord to cycle colors",
                        style = MaterialTheme.typography.bodySmall,
                        color = onBackground.copy(alpha = 0.68f),
                    )
                }
                LampHeaderControl(
                    stage = lampStage,
                    onStageChange = onStageChange,
                    compact = false,
                    showEmblem = false,
                )
            }

            DrawerRule(color = onBackground)

            Text(
                text = "DESTINATIONS",
                style = MaterialTheme.typography.labelSmall,
                letterSpacing = 2.4.sp,
                fontWeight = FontWeight.Bold,
                color = onBackground.copy(alpha = 0.80f),
                modifier = Modifier.padding(start = 6.dp, top = 2.dp, bottom = 8.dp),
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(scrollState),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                destinations.forEach { title ->
                    LampDrawerRow(
                        title = title,
                        active = title == currentModule,
                        palette = palette,
                        onClick = { onSelect(title) },
                    )
                }
            }

            DrawerRule(color = onBackground)

            Text(
                text = "ACCOUNT",
                style = MaterialTheme.typography.labelSmall,
                letterSpacing = 2.4.sp,
                fontWeight = FontWeight.Bold,
                color = onBackground.copy(alpha = 0.80f),
                modifier = Modifier.padding(start = 6.dp, bottom = 6.dp),
            )
            val signOutFill = Color.White.copy(alpha = if (lightPanel) 0.24f else 0.10f)
            BakeryButton(
                onClick = onSignOut,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = signOutFill,
                    contentColor = onBackground,
                    disabledContainerColor = signOutFill.copy(alpha = 0.5f),
                    disabledContentColor = onBackground.copy(alpha = 0.65f),
                ),
                lightShadow = Color.White.copy(alpha = rowLightShadow(onBackground)),
                darkShadow = Color.Black.copy(alpha = rowDarkShadow(onBackground)),
                focusRingColor = accent,
                rimColor = onBackground.copy(alpha = 0.18f),
                sheen = false,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Default.ExitToApp,
                        contentDescription = null,
                        tint = onBackground,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = "Sign out",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = onBackground,
                    )
                }
            }
        }
    }
}

@Composable
private fun DrawerRule(color: Color) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp)
            .height(1.dp)
            .background(color.copy(alpha = 0.16f)),
    )
}

/** Whether the panel sits behind light ink (dark header token). */
private fun isLightPanel(onBackground: Color): Boolean {
    val lum = onBackground.luminance()
    return lum.isFinite() && lum < 0.5f
}

private fun rowLightShadow(onBackground: Color): Float =
    if (isLightPanel(onBackground)) 0.28f else 0.84f

private fun rowDarkShadow(onBackground: Color): Float =
    if (isLightPanel(onBackground)) 0.44f else 0.24f

@Composable
private fun LampDrawerRow(
    title: String,
    active: Boolean,
    palette: com.whitelight.bakery.ui.lamp.LampShade,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    val onBackground = palette.headerText
    val lightPanel = isLightPanel(onBackground)
    // Idle rows mirror the translucent white gradient of `.item`, while the
    // active row fills with the exact lamp accent + `on` ink and a checkmark.
    val idleFill = Color.White.copy(alpha = if (lightPanel) 0.24f else 0.12f)
    val rowFill by animateColorAsState(
        targetValue = if (active) palette.accent else idleFill,
        animationSpec = tween(durationMillis = 220),
        label = "lamp-drawer-row-fill",
    )
    val contentColor by animateColorAsState(
        targetValue = if (active) palette.on else onBackground,
        animationSpec = tween(durationMillis = 220),
        label = "lamp-drawer-row-content",
    )
    val inset by animateFloatAsState(
        targetValue = if (active) 0f else 6f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow),
        label = "lamp-drawer-row-inset",
    )
    // A spring can briefly overshoot its target; keep the inset finite and
    // clamped so the row never feeds an invalid padding value.
    val safeInset = if (inset.isFinite()) inset.coerceIn(0f, 12f) else 0f
    BakeryButton(
        onClick = onClick,
        shape = shape,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = safeInset.dp),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = rowFill,
            contentColor = contentColor,
            disabledContainerColor = rowFill.copy(alpha = 0.55f),
            disabledContentColor = contentColor.copy(alpha = 0.55f),
        ),
        lightShadow = Color.White.copy(
            alpha = if (active) rowLightShadow(onBackground) else rowLightShadow(onBackground) * 0.8f,
        ),
        darkShadow = Color.Black.copy(
            alpha = if (active) rowDarkShadow(onBackground) else rowDarkShadow(onBackground) * 0.7f,
        ),
        focusRingColor = if (active) palette.on else palette.accent,
        rimColor = if (active) palette.on.copy(alpha = 0.30f) else onBackground.copy(alpha = 0.16f),
        sheen = false,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = moduleIcon(title),
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                color = contentColor,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (active) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = "Active destination",
                    tint = contentColor,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}
