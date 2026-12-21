package com.whitelight.bakery.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.whitelight.bakery.state.BakeryAppState
import com.whitelight.bakery.theme.BakeryHeadingStyle
import com.whitelight.bakery.theme.BrandPrimary
import com.whitelight.bakery.theme.BrandPrimaryDark
import com.whitelight.bakery.theme.Golden
import com.whitelight.bakery.theme.GoldenDark
import com.whitelight.bakery.theme.MutedText
import com.whitelight.bakery.theme.White
import androidx.compose.ui.draw.alpha

/** Responsive staff sign-in: sky-blue field, white card, centred official EST. 2019 emblem. */
@Composable
fun SignInScreen(state: BakeryAppState) {
    var registerMode by remember { mutableStateOf(false) }
    var fullName by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var submitError by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var configNoticeDismissed by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val scrollState = rememberScrollState()
    val density = LocalDensity.current
    val imeVisible = WindowInsets.ime.getBottom(density) > 0

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(BrandPrimaryDark, BrandPrimary)))
            .imePadding(),
        contentAlignment = Alignment.Center,
    ) {
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            val compact = maxWidth < 600.dp
            val horizontalMargin = if (compact) 12.dp else 24.dp
            val availableWidth = (maxWidth - horizontalMargin * 2).coerceAtLeast(0.dp)
            val cardWidth = if (compact) availableWidth else minOf(460.dp, availableWidth)
            val cardPadding = if (compact) 20.dp else 32.dp
            // BoxWithConstraints sees the ime-padded area, so the card never hides behind the keyboard.
            val availableHeight = maxHeight
            val verticalMargin = if (compact) 12.dp else 32.dp
            val maxCardHeight = (availableHeight - verticalMargin * 2).coerceAtLeast(200.dp)
        val titleStyle = if (compact) MaterialTheme.typography.headlineSmall
        else MaterialTheme.typography.headlineMedium
        val bodyStyle = if (compact) MaterialTheme.typography.bodySmall
        else MaterialTheme.typography.bodyMedium

        fun attemptSignIn() {
            if (email.isBlank() || password.isBlank()) {
                submitError = "Enter your email and password to continue."
                return
            }
            if (!state.hasConfig) {
                submitError = "Sign-in is not configured. Contact your administrator."
                return
            }
            focusManager.clearFocus()
            busy = true
            submitError = null
            state.signIn(email.trim(), password) { error ->
                submitError = error
                busy = false
            }
        }

        fun attemptRegister() {
            if (fullName.isBlank() || email.isBlank() || password.isBlank()) {
                submitError = "Enter your full name, email and password to create an account."
                return
            }
            if (password.length < 6) {
                submitError = "Choose a password with at least 6 characters."
                return
            }
            if (!state.hasConfig) {
                submitError = "Registration is not configured. Contact your administrator."
                return
            }
            focusManager.clearFocus()
            busy = true
            submitError = null
            notice = null
            state.registerStaff(fullName.trim(), email.trim(), password) { error ->
                submitError = error
                busy = false
                if (error == null) {
                    notice = "Account created in pending approval. No email confirmation is needed; " +
                        "the owner approves it in Users."
                    password = ""
                }
            }
        }

            SurfaceCard(modifier = Modifier.width(cardWidth).heightIn(max = maxCardHeight)) {
                Box {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(scrollState)
                            .padding(cardPadding),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        // Blue-to-golden brand rule.
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(BrandPrimary, Golden, GoldenDark),
                                    ),
                                ),
                        )
                        Spacer(Modifier.height(if (imeVisible) 10.dp else 20.dp))

                        // Official EST. 2019 emblem, kept at a strict 1:1 aspect ratio.
                        WhitelightLogo(
                            size = when {
                                imeVisible && compact -> 56.dp
                                imeVisible -> 72.dp
                                compact -> 76.dp
                                else -> 92.dp
                            },
                        )
                        Spacer(Modifier.height(if (imeVisible) 8.dp else 14.dp))
                        Text(
                            text = "Whitelight Bakery",
                            style = BakeryHeadingStyle(
                                base = MaterialTheme.typography.titleLarge,
                                color = BrandPrimary,
                            ),
                        )
                        Spacer(Modifier.height(if (imeVisible) 3.dp else 6.dp))
                        Text(
                            text = if (registerMode) "Create staff account" else "Welcome back",
                            style = BakeryHeadingStyle(base = titleStyle, color = BrandPrimary),
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = if (registerMode) {
                                "Register for owner approval, then sign in"
                            } else {
                                "Sign in to continue to your bakery workspace"
                            },
                            style = bodyStyle,
                            color = MutedText,
                        )
                        Spacer(Modifier.height(if (imeVisible) 8.dp else 12.dp))
                        Box(
                            modifier = Modifier
                                .height(3.dp)
                                .width(56.dp)
                                .background(Golden, RoundedCornerShape(2.dp)),
                        )
                        Spacer(Modifier.height(if (imeVisible) 10.dp else 20.dp))

                        if (!state.hasConfig && !configNoticeDismissed) {
                            Box(Modifier.fillMaxWidth()) {
                                ErrorBanner(
                                    "Supabase is not configured. Set SUPABASE_URL and SUPABASE_ANON_KEY when building the app.",
                                    onDismiss = { configNoticeDismissed = true },
                                )
                            }
                            Spacer(Modifier.height(12.dp))
                        }

                        if (registerMode) {
                            OutlinedTextField(
                                value = fullName,
                                onValueChange = { fullName = it },
                                label = { Text("Full name") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                keyboardActions = KeyboardActions(
                                    onNext = { focusManager.moveFocus(FocusDirection.Down) },
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(12.dp))
                        }
                        OutlinedTextField(
                            value = email,
                            onValueChange = { email = it },
                            label = { Text("Email") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Email,
                                imeAction = ImeAction.Next,
                            ),
                            keyboardActions = KeyboardActions(
                                onNext = { focusManager.moveFocus(FocusDirection.Down) },
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(12.dp))
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text("Password") },
                            singleLine = true,
                            visualTransformation = if (passwordVisible) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Done,
                            ),
                            keyboardActions = KeyboardActions(
                                onDone = {
                                    focusManager.clearFocus()
                                    if (registerMode) attemptRegister() else attemptSignIn()
                                },
                            ),
                            trailingIcon = {
                                TextButton(onClick = { passwordVisible = !passwordVisible }) {
                                    Text(
                                        text = if (passwordVisible) "Hide" else "Show",
                                        color = BrandPrimary,
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(12.dp))

                        Box(Modifier.fillMaxWidth()) {
                            ErrorBanner(submitError, onDismiss = { submitError = null })
                        }
                        notice?.let { message ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                StatusPill("Pending approval", StatusTone.INFO)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = BrandPrimary,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                        }
                        if (busy) {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                                color = GoldenDark,
                                trackColor = White,
                            )
                            Spacer(Modifier.height(4.dp))
                        }

                        Button(
                            onClick = { if (registerMode) attemptRegister() else attemptSignIn() },
                            enabled = !busy && state.hasConfig,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = BrandPrimary,
                                contentColor = White,
                            ),
                        ) {
                            Text(
                                when {
                                    busy && registerMode -> "Creating account..."
                                    busy -> "Signing in..."
                                    registerMode -> "Create account"
                                    else -> "Sign in"
                                },
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = if (registerMode) {
                                "New accounts are reviewed by the owner before first sign-in."
                            } else {
                                "Authorized bakery staff only"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MutedText,
                        )
                        TextButton(
                            onClick = {
                                registerMode = !registerMode
                                submitError = null
                                notice = null
                                password = ""
                                if (!registerMode) fullName = ""
                            },
                        ) {
                            Text(
                                text = if (registerMode) {
                                    "Back to sign in"
                                } else {
                                    "Register / Create Account"
                                },
                                color = BrandPrimary,
                            )
                        }
                        // Bottom clearance lets the keyboard push the button into view.
                        Spacer(Modifier.height(24.dp))
                    }

                    val viewportPx = with(density) { availableHeight.toPx() }
                    val progress = if (scrollState.maxValue > 0) {
                        scrollState.value.toFloat() / scrollState.maxValue
                    } else 0f
                    VerticalScrollIndicator(
                        progress = progress,
                        viewportPx = viewportPx,
                        maxScrollPx = scrollState.maxValue,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .fillMaxHeight(),
                    )
                }
            }
        }
    }
}
