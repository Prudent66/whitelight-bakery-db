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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import com.whitelight.bakery.theme.highContrastContent
import com.whitelight.bakery.theme.lampAccentSurface
import com.whitelight.bakery.ui.lamp.LampHeaderControl
import com.whitelight.bakery.ui.lamp.WhitelightLampEmblem
import com.whitelight.bakery.ui.lamp.lampAccent
import com.whitelight.bakery.ui.lamp.lampIsLit

private val DrawerShape = RoundedCornerShape(topEnd = 26.dp, bottomEnd = 26.dp)

/**
 * Lamp-reactive navigation drawer.
 *
 * Background, border, headers and row text all follow the active lamp shade:
 * dark shades (blue / pink / off brass) become deep saturated panels with
 * light ink, while bright shades (white / amber / cyan / green) stay vivid
 * with dark ink, so every label keeps strong contrast in both modes.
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
    val accent = lampAccent(lampStage)
    val background = lampAccentSurface(accent)
    val onBackground = highContrastContent(background)
    val accentFill = MaterialTheme.colorScheme.primary
    val onAccent = highContrastContent(accentFill)
    val scrollState = rememberScrollState()

    ModalDrawerSheet(
        drawerShape = DrawerShape,
        drawerContainerColor = background,
        drawerContentColor = onBackground,
        drawerTonalElevation = 0.dp,
        modifier = Modifier
            .width(312.dp)
            .fillMaxHeight(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = if (onBackground.luminance() > 0.5f) 0.10f else 0.24f),
                            Color.Transparent,
                            Color.Black.copy(alpha = 0.08f),
                        ),
                    ),
                )
                .border(2.dp, onBackground.copy(alpha = 0.22f), DrawerShape)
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
                        accentFill = accentFill,
                        onAccent = onAccent,
                        onBackground = onBackground,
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
            val signOutFill = onBackground.copy(alpha = 0.10f)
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
                focusRingColor = onBackground,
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

/** Whether the drawer panel behind [onBackground] is light (dark ink on it). */
private fun isLightPanel(onBackground: Color): Boolean {
    val lum = onBackground.luminance()
    return lum.isFinite() && lum < 0.5f
}

private fun rowLightShadow(onBackground: Color): Float =
    if (isLightPanel(onBackground)) 0.84f else 0.28f

private fun rowDarkShadow(onBackground: Color): Float =
    if (isLightPanel(onBackground)) 0.24f else 0.44f

@Composable
private fun LampDrawerRow(
    title: String,
    active: Boolean,
    accentFill: Color,
    onAccent: Color,
    onBackground: Color,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    val idleFill = onBackground.copy(alpha = if (isLightPanel(onBackground)) 0.10f else 0.12f)
    val rowFill by animateColorAsState(
        targetValue = if (active) accentFill else idleFill,
        animationSpec = tween(durationMillis = 220),
        label = "lamp-drawer-row-fill",
    )
    val contentColor by animateColorAsState(
        targetValue = if (active) onAccent else onBackground,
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
        focusRingColor = if (active) onAccent else onBackground,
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
