package com.whitelight.bakery.desktop.lamp

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.whitelight.bakery.desktop.DesktopBakeryButton
import com.whitelight.bakery.desktop.DesktopDanger
import com.whitelight.bakery.desktop.desktopHighContrastContent
import com.whitelight.bakery.desktop.lampGlassSheen
import com.whitelight.bakery.desktop.rememberLampSheenPhase

/**
 * Dark glass card that holds the login / sign-up form. The accent hairline on
 * top and the accent-tinted shadow follow the current lamp shade, so the card
 * lights up with the lamp.
 */
@Composable
fun LampGlassCard(
    accent: Color,
    lit: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
    val sheenPhase = rememberLampSheenPhase("lamp-login-card-sheen")
    Column(
        modifier = modifier
            .shadow(
                elevation = if (lit) 26.dp else 8.dp,
                shape = shape,
                ambientColor = accent.copy(alpha = 0.45f),
                spotColor = accent.copy(alpha = 0.45f),
            )
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(
                        LampRoom.PanelTop.copy(alpha = 0.88f),
                        LampRoom.Panel.copy(alpha = 0.80f),
                        LampRoom.Panel.copy(alpha = 0.74f),
                    ),
                ),
                shape,
            )
            .lampGlassSheen(sheenPhase, alpha = 0.07f)
            .border(1.dp, Color.White.copy(alpha = 0.14f), shape),
    ) {
        Box(
            Modifier
                .padding(horizontal = 44.dp)
                .height(1.dp)
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            Color.Transparent,
                            Color.White.copy(alpha = 0.18f),
                            accent.copy(alpha = 0.92f),
                            Color.White.copy(alpha = 0.18f),
                            Color.Transparent,
                        ),
                    ),
                ),
        )
        content()
    }
}

/** Frosted segmented Login / Sign Up tabs. */
@Composable
fun LampTabs(
    registerMode: Boolean,
    accent: Color,
    onSelectLogin: () -> Unit,
    onSelectSignUp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = 0.10f),
                        Color.White.copy(alpha = 0.035f),
                    ),
                ),
                shape,
            )
            .border(1.dp, Color.White.copy(alpha = 0.14f), shape)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        LampTab(
            label = "Login",
            selected = !registerMode,
            accent = accent,
            onClick = onSelectLogin,
            modifier = Modifier.weight(1f),
        )
        LampTab(
            label = "Sign Up",
            selected = registerMode,
            accent = accent,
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
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(9.dp)
    val activeFill by animateColorAsState(
        targetValue = if (selected) accent else Color.Transparent,
        animationSpec = tween(durationMillis = 180),
        label = "desktop-lamp-tab-fill",
    )
    val activeInk = desktopHighContrastContent(accent)
    val ink by animateColorAsState(
        targetValue = if (selected) activeInk else LampRoom.Muted,
        animationSpec = tween(durationMillis = 180),
        label = "desktop-lamp-tab-ink",
    )
    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 44.dp)
            .clip(shape)
            .background(activeFill, shape)
            .toggleable(
                value = selected,
                role = Role.Tab,
                onValueChange = { if (it) onClick() },
            )
            .padding(horizontal = 8.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = ink,
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Small caps field label, matching the prototype's `.lbl` row. */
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
            style = MaterialTheme.typography.labelMedium,
            color = LampRoom.LabelText,
            modifier = Modifier.weight(1f),
        )
        trailing?.invoke()
    }
}

/** Dark input with the accent focus ring that follows the lamp shade. */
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
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        label = label?.let { text -> { Text(text) } },
        placeholder = { Text(placeholder) },
        singleLine = true,
        isError = isError,
        visualTransformation = visualTransformation,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        trailingIcon = trailing,
        shape = RoundedCornerShape(12.dp),
        textStyle = MaterialTheme.typography.bodyMedium,
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = LampRoom.Foreground,
            unfocusedTextColor = LampRoom.Foreground,
            focusedContainerColor = LampRoom.Field.copy(alpha = 0.78f),
            unfocusedContainerColor = LampRoom.Field.copy(alpha = 0.72f),
            cursorColor = accent,
            focusedBorderColor = accent,
            unfocusedBorderColor = Color.White.copy(alpha = 0.16f),
            errorBorderColor = DesktopDanger,
            focusedLabelColor = accent,
            unfocusedLabelColor = LampRoom.Muted,
            errorLabelColor = DesktopDanger,
            focusedPlaceholderColor = LampRoom.Placeholder,
            unfocusedPlaceholderColor = LampRoom.Placeholder,
            focusedTrailingIconColor = accent,
            unfocusedTrailingIconColor = LampRoom.Muted,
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
    IconButton(onClick = onToggle) {
        Icon(
            imageVector = if (visible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
            contentDescription = if (visible) "Hide password" else "Show password",
            tint = if (visible) accent else LampRoom.Muted,
            modifier = Modifier.size(18.dp),
        )
    }
}

/** Accent filled primary action button. */
@Composable
fun LampPrimaryButton(
    text: String,
    accent: Color,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    interactionSource: MutableInteractionSource? = null,
) {
    // Shared desktop neumorphic button: bright accent face with a soft white
    // light cast, deep dark shadow, spring press, focus ring and flat disabled.
    DesktopBakeryButton(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(10.dp),
        interactionSource = interactionSource,
        modifier = modifier
            .fillMaxWidth()
            .height(46.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = accent,
            contentColor = LampRoom.InkOnButton,
            disabledContainerColor = accent.copy(alpha = 0.32f),
            disabledContentColor = LampRoom.InkOnButton.copy(alpha = 0.65f),
        ),
        lightShadow = Color.White.copy(alpha = 0.24f),
        darkShadow = Color.Black.copy(alpha = 0.62f),
        focusRingColor = Color.White.copy(alpha = 0.88f),
        glassHairline = Color.White.copy(alpha = 0.34f),
        sheen = true,
        sheenAlpha = 0.30f,
        // Near-white lamp shades need a dark glass highlight to stay visible.
        sheenHighlight = if (desktopHighContrastContent(accent).luminance() < 0.5f) {
            Color(0xFF0A0D12)
        } else {
            Color.White
        },
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/** Accent checkbox row. */
@Composable
fun LampRememberRow(
    checked: Boolean,
    accent: Color,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = onCheckedChange)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(17.dp)
                .background(
                    if (checked) accent else LampRoom.Field,
                    RoundedCornerShape(5.dp),
                )
                .border(
                    width = 1.dp,
                    color = if (checked) Color.Transparent else Color.White.copy(alpha = 0.2f),
                    shape = RoundedCornerShape(5.dp),
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = desktopHighContrastContent(accent),
                    modifier = Modifier.size(11.dp),
                )
            }
        }
        Spacer(Modifier.width(9.dp))
        Text(
            text = "Remember me",
            style = MaterialTheme.typography.bodySmall,
            color = LampRoom.CheckText,
        )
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

/** Four-bar password strength meter shown under the Sign Up password field. */
@Composable
fun LampPasswordStrengthMeter(
    password: String,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    val score = passwordStrengthScore(password)
    val fraction by animateFloatAsState(
        targetValue = (score / 4f).coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 180),
        label = "desktop-lamp-password-strength",
    )
    val safeFraction = if (fraction.isFinite()) fraction.coerceIn(0f, 1f) else 0f
    val label = when (score) {
        0 -> "Use 6+ characters"
        1 -> "Weak password"
        2 -> "Fair password"
        3 -> "Good password"
        else -> "Strong password"
    }
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            repeat(4) { index ->
                val active = index < score
                val alpha = if (active) (0.55f + 0.45f * safeFraction).coerceIn(0f, 1f) else 0.16f
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(4.dp)
                        .background(
                            color = if (active) accent.copy(alpha = alpha) else Color.White.copy(alpha = alpha),
                            shape = RoundedCornerShape(999.dp),
                        ),
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (score >= 3) accent else LampRoom.Muted,
        )
    }
}

private fun passwordStrengthScore(password: String): Int {
    if (password.isEmpty()) return 0
    var score = 0
    if (password.length >= 6) score++
    if (password.length >= 10) score++
    if (password.any { it.isLetter() } && password.any { it.isDigit() }) score++
    if (password.any { !it.isLetterOrDigit() }) score++
    return if (score == 0) 1 else score.coerceIn(0, 4)
}

/** Frosted glass footer pill for the login dashboard. */
@Composable
fun LampFooterPill(
    text: String = "BAKERY MANAGEMENT",
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(999.dp)
    val sheenPhase = rememberLampSheenPhase("desktop-lamp-footer-sheen")
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleSmall.copy(
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 3.2.sp,
            ),
            color = LampRoom.Foreground.copy(alpha = 0.82f),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .clip(shape)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = 0.13f),
                            Color.White.copy(alpha = 0.04f),
                        ),
                    ),
                    shape,
                )
                .lampGlassSheen(sheenPhase, alpha = 0.08f)
                .border(1.dp, Color.White.copy(alpha = 0.18f), shape)
                .padding(horizontal = 20.dp, vertical = 10.dp),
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
