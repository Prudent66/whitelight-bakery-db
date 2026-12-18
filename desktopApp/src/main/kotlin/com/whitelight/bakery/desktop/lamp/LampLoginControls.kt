package com.whitelight.bakery.desktop.lamp

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.whitelight.bakery.desktop.DesktopDanger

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
    Column(
        modifier = modifier
            .shadow(
                elevation = if (lit) 26.dp else 8.dp,
                shape = shape,
                ambientColor = accent.copy(alpha = 0.45f),
                spotColor = accent.copy(alpha = 0.45f),
            )
            .background(
                Brush.verticalGradient(listOf(LampRoom.PanelTop, LampRoom.Panel)),
                shape,
            )
            .border(1.dp, LampRoom.Line, shape),
    ) {
        Box(
            Modifier
                .padding(horizontal = 44.dp)
                .height(1.dp)
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        listOf(Color.Transparent, accent.copy(alpha = 0.9f), Color.Transparent),
                    ),
                ),
        )
        content()
    }
}

/** Login / Sign Up tabs with the accent underline used by the prototype. */
@Composable
fun LampTabs(
    registerMode: Boolean,
    accent: Color,
    onSelectLogin: () -> Unit,
    onSelectSignUp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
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
        HorizontalDivider(thickness = 1.dp, color = LampRoom.Line)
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
    Column(
        modifier = modifier
            .toggleable(
                value = selected,
                role = Role.Tab,
                onValueChange = { if (it) onClick() },
            )
            .padding(top = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) LampRoom.Foreground else LampRoom.Muted,
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(7.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(2.dp)
                .background(
                    if (selected) accent else Color.Transparent,
                    RoundedCornerShape(2.dp),
                ),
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
        shape = RoundedCornerShape(10.dp),
        textStyle = MaterialTheme.typography.bodyMedium,
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = LampRoom.Foreground,
            unfocusedTextColor = LampRoom.Foreground,
            focusedContainerColor = LampRoom.Field,
            unfocusedContainerColor = LampRoom.Field,
            cursorColor = accent,
            focusedBorderColor = accent,
            unfocusedBorderColor = Color.White.copy(alpha = 0.12f),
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
    val source = interactionSource ?: remember { MutableInteractionSource() }
    Box(modifier.fillMaxWidth().height(46.dp)) {
        Button(
            onClick = onClick,
            enabled = enabled,
            shape = RoundedCornerShape(10.dp),
            interactionSource = source,
            modifier = Modifier.matchParentSize(),
            colors = ButtonDefaults.buttonColors(
                containerColor = accent,
                contentColor = LampRoom.InkOnButton,
                disabledContainerColor = accent.copy(alpha = 0.32f),
                disabledContentColor = LampRoom.InkOnButton.copy(alpha = 0.65f),
            ),
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
            )
        }
        // Subtle top highlight that survives the rounded button shape.
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .padding(top = 1.dp, start = 12.dp, end = 12.dp)
                .fillMaxWidth()
                .height(1.dp)
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            Color.Transparent,
                            Color.White.copy(alpha = 0.46f),
                            Color.Transparent,
                        ),
                    ),
                ),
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
                    tint = LampRoom.InkOnButton,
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
