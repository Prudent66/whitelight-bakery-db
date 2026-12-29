package com.whitelight.bakery.desktop.lamp

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.whitelight.bakery.desktop.DesktopDanger
import com.whitelight.bakery.desktop.desktopHighContrastContent
import com.whitelight.bakery.desktop.DesktopBakeryButton
import com.whitelight.bakery.desktop.lampGlassSheen
import com.whitelight.bakery.desktop.rememberLampSheenPhase

/**
 * Soft rounded glow drawn with a few expanding rounded rectangles instead of
 * `Modifier.shadow`. Skia's shadow layer is expensive to re-composite during
 * transitions and renders as a hard dark rectangle behind rounded glass on
 * Windows, so the login surfaces use this cheap layered falloff instead.
 */
private fun Modifier.lampSoftGlow(
    color: Color,
    cornerRadius: Dp,
    spread: Dp,
    layers: Int = 4,
    alpha: Float = 1f,
): Modifier = drawBehind {
    val width = size.width
    val height = size.height
    if (!width.isFinite() || !height.isFinite() || width <= 0f || height <= 0f) return@drawBehind
    val safeAlpha = if (alpha.isFinite()) alpha.coerceIn(0f, 1f) else 0f
    val baseAlpha = if (color.isSpecified) color.alpha else 0f
    if (safeAlpha <= 0.002f || baseAlpha <= 0.002f) return@drawBehind
    val maxSpread = spread.toPx().let { if (it.isFinite()) it.coerceIn(0f, 48.dp.toPx()) else 0f }
    if (maxSpread <= 0f) return@drawBehind
    val radius = cornerRadius.toPx().let { if (it.isFinite()) it.coerceIn(0f, 4096f) else 0f }
    val layerCount = layers.coerceIn(1, 6)
    repeat(layerCount) { layer ->
        val t = (layer + 1) / layerCount.toFloat()
        val grow = maxSpread * t
        val layerAlpha = (baseAlpha * safeAlpha * (1f - 0.72f * t) * 0.44f).coerceIn(0f, 1f)
        if (layerAlpha <= 0.002f) return@repeat
        drawRoundRect(
            color = color.copy(alpha = layerAlpha),
            topLeft = Offset(-grow, -grow),
            size = Size(width + grow * 2f, height + grow * 2f),
            cornerRadius = CornerRadius(radius + grow, radius + grow),
        )
    }
}

/**
 * Frosted login card matching `bakery_login.html`: 28dp corners, a ~150deg
 * translucent white wash, a 1dp white rim hairline, a lamp-tinted outer glow
 * and a soft dark drop shadow. Both the glow and the shadow are drawn as
 * layered rounded rectangles (no `Modifier.shadow` layer) so Windows never
 * shows a dark rectangular box behind the card and the reveal transition
 * stays cheap.
 */
@Composable
fun LampGlassCard(
    accent: Color,
    lit: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(28.dp)
    val sheenPhase = rememberLampSheenPhase("lamp-login-card-sheen")
    Column(
        modifier = modifier
            .lampSoftGlow(
                color = accent,
                cornerRadius = 28.dp,
                spread = 12.dp,
                layers = 4,
                alpha = if (lit) 0.34f else 0f,
            )
            .lampSoftGlow(
                color = Color.Black,
                cornerRadius = 28.dp,
                spread = 10.dp,
                layers = 4,
                alpha = if (lit) 0.55f else 0f,
            )
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.09f),
                        Color.White.copy(alpha = 0.045f),
                        Color.White.copy(alpha = 0.02f),
                    ),
                ),
                shape,
            )
            .lampGlassSheen(sheenPhase, alpha = 0.05f)
            .border(1.dp, Color.White.copy(alpha = 0.12f), shape),
    ) {
        content()
    }
}

/** Frosted segmented Login / Sign Up tabs on a recessed black glass track. */
@Composable
fun LampTabs(
    registerMode: Boolean,
    accent: Color,
    onSelectLogin: () -> Unit,
    onSelectSignUp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val trackShape = RoundedCornerShape(18.dp)
    val sheenPhase = rememberLampSheenPhase("lamp-tabs-sheen")
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(trackShape)
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color.Black.copy(alpha = 0.50f),
                        Color.Black.copy(alpha = 0.32f),
                    ),
                ),
                trackShape,
            )
            .border(1.dp, Color.White.copy(alpha = 0.06f), trackShape)
            .padding(5.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        LampTab(
            label = "Login",
            selected = !registerMode,
            accent = accent,
            sheenPhase = sheenPhase,
            onClick = onSelectLogin,
            modifier = Modifier.weight(1f),
        )
        LampTab(
            label = "Sign Up",
            selected = registerMode,
            accent = accent,
            sheenPhase = sheenPhase,
            onClick = onSelectSignUp,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun LampTab(
    label: String,
    selected: Boolean,
    accent: Color,
    sheenPhase: State<Float>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(14.dp)
    val rawActive by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = tween(durationMillis = 180),
        label = "lamp-tab-active",
    )
    val active = if (rawActive.isFinite()) rawActive.coerceIn(0f, 1f) else 0f

    val glassTop = Color.White.copy(alpha = 0.18f)
    val glassMid = Color.White.copy(alpha = 0.03f)
    val glassBottom = Color.White.copy(alpha = 0.11f)
    val accentTop = lerp(accent, Color.White, 0.08f).copy(alpha = 0.62f)
    val accentMid = accent.copy(alpha = 0.22f)
    val accentBottom = accent.copy(alpha = 0.42f)
    val borderColor = lerp(
        Color.White.copy(alpha = 0.33f),
        lerp(accent, Color.White, 0.25f),
        active,
    )

    Box(
        modifier = modifier
            .height(38.dp)
            .defaultMinSize(minHeight = 38.dp)
            .lampSoftGlow(
                color = accent,
                cornerRadius = 14.dp,
                spread = 6.dp,
                layers = 3,
                alpha = 0.42f * active,
            )
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(
                        lerp(glassTop, accentTop, active),
                        lerp(glassMid, accentMid, active),
                        lerp(glassBottom, accentBottom, active),
                    ),
                ),
                shape,
            )
            .lampGlassSheen(sheenPhase, alpha = (0.07f + 0.05f * active).coerceIn(0f, 0.2f))
            .border(1.dp, borderColor, shape)
            .toggleable(
                value = selected,
                role = Role.Tab,
                onValueChange = { if (it) onClick() },
            )
            .padding(horizontal = 8.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                letterSpacing = 0.sp,
                shadow = if (selected) {
                    Shadow(
                        color = Color.Black.copy(alpha = 0.75f),
                        offset = Offset(0f, 1f),
                        blurRadius = 4f,
                    )
                } else {
                    null
                },
            ),
            color = Color.White,
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Bold 12sp column label used above each input. */
@Composable
fun LampFieldLabel(
    text: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium.copy(
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.sp,
            ),
            color = LampRoom.LabelText,
            modifier = Modifier.weight(1f),
        )
        trailing?.invoke()
    }
}

/** Dark inset input with the accent focus ring that follows the lamp shade. */
@Composable
fun LampTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    accent: Color,
    modifier: Modifier = Modifier,
    label: String? = null,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    isError: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
    trailingDivider: Boolean = false,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(16.dp)
    val dividerColor = if (focused) {
        accent.copy(alpha = 0.90f)
    } else {
        Color.White.copy(alpha = 0.34f)
    }
    val trailingAction = trailing
    val trailingContent: (@Composable () -> Unit)? = if (trailingAction == null) {
        null
    } else {
        {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (trailingDivider) {
                    // Clear curved arc inside generous canvas insets so the
                    // lamp-tinted focus glow is never clipped and the trailing
                    // toggle keeps a comfortable gap from the stroke.
                    Canvas(
                        modifier = Modifier
                            .width(18.dp)
                            .height(40.dp),
                    ) {
                        val stroke = 1.2.dp.toPx()
                        val glowStroke = 4.dp.toPx()
                        val curve = Path().apply {
                            val edgeX = 3.dp.toPx()
                            val edgeY = 4.dp.toPx()
                            moveTo(edgeX, edgeY)
                            quadraticBezierTo(
                                x1 = size.width - 2.dp.toPx(),
                                y1 = size.height / 2f,
                                x2 = edgeX,
                                y2 = size.height - edgeY,
                            )
                        }
                        if (focused) {
                            drawPath(
                                path = curve,
                                color = accent.copy(alpha = 0.26f),
                                style = Stroke(width = glowStroke, cap = StrokeCap.Round),
                            )
                        }
                        drawPath(
                            path = curve,
                            color = dividerColor,
                            style = Stroke(width = stroke, cap = StrokeCap.Round),
                        )
                    }
                    Spacer(Modifier.width(2.dp))
                }
                trailingAction()
            }
        }
    }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .lampSoftGlow(
                color = accent,
                cornerRadius = 16.dp,
                spread = 7.dp,
                layers = 3,
                alpha = if (focused) 0.38f else 0f,
            ),
        label = label?.let { text -> { Text(text) } },
        placeholder = {
            Text(
                text = placeholder,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
            )
        },
        singleLine = true,
        isError = isError,
        visualTransformation = visualTransformation,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        trailingIcon = trailingContent,
        shape = shape,
        textStyle = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = Color.White,
            unfocusedTextColor = Color.White,
            focusedContainerColor = Color(0xCC05070A),
            unfocusedContainerColor = Color(0xCC05070A),
            cursorColor = accent,
            focusedBorderColor = accent,
            unfocusedBorderColor = Color.White.copy(alpha = 0.10f),
            errorBorderColor = DesktopDanger,
            focusedLabelColor = accent,
            unfocusedLabelColor = LampRoom.Muted,
            errorLabelColor = DesktopDanger,
            focusedPlaceholderColor = LampRoom.Placeholder,
            unfocusedPlaceholderColor = LampRoom.Placeholder,
            focusedTrailingIconColor = accent,
            unfocusedTrailingIconColor = LampRoom.Foreground.copy(alpha = 0.65f),
        ),
    )
}

/** Show / hide control for the password field. */
@Composable
fun LampPasswordToggle(
    visible: Boolean,
    accent: Color,
    onToggle: () -> Unit,
) {
    IconButton(
        onClick = onToggle,
        modifier = Modifier.size(40.dp),
    ) {
        Icon(
            imageVector = if (visible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
            contentDescription = if (visible) "Hide password" else "Show password",
            tint = if (visible) accent else LampRoom.Foreground.copy(alpha = 0.65f),
            modifier = Modifier.size(18.dp),
        )
    }
}

/** Accent-tinted glass primary action button with a periodic diagonal sheen. */
@Composable
fun LampPrimaryButton(
    text: String,
    accent: Color,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    interactionSource: MutableInteractionSource? = null,
) {
    val shape = RoundedCornerShape(18.dp)
    val sheenPhase = rememberLampSheenPhase("lamp-cta-sheen")
    val ctaBrush = Brush.linearGradient(
        colors = if (enabled) {
            listOf(
                lerp(accent, Color.White, 0.10f).copy(alpha = 0.64f),
                accent.copy(alpha = 0.24f),
                accent.copy(alpha = 0.46f),
            )
        } else {
            listOf(
                Color.White.copy(alpha = 0.07f),
                Color.White.copy(alpha = 0.035f),
                Color.White.copy(alpha = 0.055f),
            )
        },
    )
    val rim = lerp(accent, Color.White, 0.25f).copy(alpha = if (enabled) 0.84f else 0.22f)
    val ctaShadowAlpha = if (enabled) 1f else 0f
    DesktopBakeryButton(
        onClick = onClick,
        enabled = enabled,
        shape = shape,
        interactionSource = interactionSource,
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = Color.Transparent,
            contentColor = Color.White,
            disabledContainerColor = Color.Transparent,
            disabledContentColor = Color.White.copy(alpha = 0.55f),
        ),
        containerBrush = ctaBrush,
        lightShadow = accent.copy(alpha = 0.22f * ctaShadowAlpha),
        darkShadow = accent.copy(alpha = 0.42f * ctaShadowAlpha),
        focusRingColor = Color.White.copy(alpha = 0.88f),
        rimColor = rim,
        sheen = false,
        sheenPhase = if (enabled) sheenPhase else null,
        sheenAlpha = 0.52f,
        sheenHighlight = Color.White,
        glassHairline = Color.White.copy(alpha = 0.42f),
        contentPadding = PaddingValues(horizontal = 20.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.ExtraBold,
                fontSize = 16.sp,
                letterSpacing = 1.sp,
                shadow = if (enabled) {
                    Shadow(
                        color = Color.Black.copy(alpha = 0.7f),
                        offset = Offset(0f, 1.5f),
                        blurRadius = 4f,
                    )
                } else {
                    null
                },
            ),
            color = if (enabled) Color.White else Color.White.copy(alpha = 0.55f),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Accent checkbox row; host screens can place Forgot? in [trailing]. */
@Composable
fun LampRememberRow(
    checked: Boolean,
    accent: Color,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .toggleable(value = checked, role = Role.Checkbox, onValueChange = onCheckedChange)
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .background(
                        if (checked) accent else Color(0xFF05070A),
                        RoundedCornerShape(4.dp),
                    )
                    .border(
                        width = 1.dp,
                        color = if (checked) Color.Transparent else Color.White.copy(alpha = 0.25f),
                        shape = RoundedCornerShape(4.dp),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (checked) {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = null,
                        tint = desktopHighContrastContent(accent),
                        modifier = Modifier.size(13.dp),
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = "Remember me",
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                color = LampRoom.CheckText,
            )
        }
        trailing?.invoke()
    }
}

/** Rounded notice used for the forgot-password hint and inline confirmations. */
@Composable
fun LampNoticePill(
    text: String?,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        AnimatedVisibility(visible = text != null, enter = fadeIn(), exit = fadeOut()) {
            Text(
                text = text.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = LampRoom.Foreground,
                modifier = Modifier
                    .background(LampRoom.PanelTop, RoundedCornerShape(999.dp))
                    .border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(999.dp))
                    .padding(horizontal = 14.dp, vertical = 7.dp),
            )
        }
    }
}

/** Single glowing accent strength bar shown under the Sign Up password field. */
@Composable
fun LampPasswordStrengthMeter(
    password: String,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    val target = (password.length / 10f).coerceIn(0f, 1f)
    val rawFraction by animateFloatAsState(
        targetValue = if (target.isFinite()) target else 0f,
        animationSpec = tween(durationMillis = 300),
        label = "lamp-password-strength",
    )
    val fraction = if (rawFraction.isFinite()) rawFraction.coerceIn(0f, 1f) else 0f
    val shape = RoundedCornerShape(6.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(6.dp)
            .background(Color.Black, shape)
            .border(1.dp, Color.White.copy(alpha = 0.08f), shape),
    ) {
        if (fraction > 0.001f) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(fraction)
                    .lampSoftGlow(
                        color = accent,
                        cornerRadius = 6.dp,
                        spread = 4.dp,
                        layers = 2,
                        alpha = 0.5f,
                    )
                    .background(accent, shape),
            )
        }
    }
}

/** Floating accent-rimmed glass pill pinned below the login card. */
@Composable
fun LampFooterPill(
    accent: Color,
    text: String = "BAKERY MANAGEMENT",
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(30.dp)
    val sheenPhase = rememberLampSheenPhase("lamp-footer-sheen")
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                letterSpacing = 2.8.sp,
            ),
            color = Color.White.copy(alpha = 0.92f),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .lampSoftGlow(
                    color = accent,
                    cornerRadius = 30.dp,
                    spread = 9.dp,
                    layers = 3,
                    alpha = 0.42f,
                )
                .clip(shape)
                .background(
                    Brush.linearGradient(
                        listOf(
                            Color.White.copy(alpha = 0.20f),
                            Color.White.copy(alpha = 0.05f),
                        ),
                    ),
                    shape,
                )
                .lampGlassSheen(sheenPhase, alpha = 0.06f)
                .border(1.dp, lerp(accent, Color.White, 0.22f).copy(alpha = 0.85f), shape)
                .padding(horizontal = 26.dp, vertical = 12.dp),
        )
    }
}

/** Inline error copy, styled for the dark card. */
@Composable
fun LampErrorText(text: String?, modifier: Modifier = Modifier) {
    AnimatedVisibility(visible = text != null, enter = fadeIn(), exit = fadeOut()) {
        Text(
            text = text.orEmpty(),
            style = MaterialTheme.typography.bodySmall,
            color = DesktopDanger,
            modifier = modifier.fillMaxWidth(),
        )
    }
}
