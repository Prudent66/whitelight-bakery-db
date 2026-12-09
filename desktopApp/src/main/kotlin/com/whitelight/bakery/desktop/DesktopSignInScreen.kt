package com.whitelight.bakery.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp

@Composable
fun DesktopSignInScreen(state: DesktopAppState) {
    var registerMode by remember { mutableStateOf(false) }
    var fullName by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun submit() {
        if (registerMode) {
            when {
                fullName.isBlank() || email.isBlank() || password.isBlank() -> {
                    error = "Enter your full name, email and password to create an account."
                    return
                }
                password.length < 6 -> {
                    error = "Choose a password with at least 6 characters."
                    return
                }
            }
            busy = true
            error = null
            notice = null
            state.registerStaff(fullName.trim(), email.trim(), password) { message ->
                busy = false
                error = message
                if (message == null) {
                    notice = "Account created in pending approval. No email confirmation is needed; " +
                        "the owner approves it in Users."
                    password = ""
                    passwordVisible = false
                }
            }
        } else {
            busy = true
            error = null
            notice = null
            state.signIn(email.trim(), password) { message ->
                busy = false
                error = message
            }
        }
    }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
        DesktopFormCard(modifier = Modifier.fillMaxWidth().widthIn(max = 520.dp)) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .background(Brush.horizontalGradient(listOf(DesktopPrimary, DesktopAccent))),
            )
            Column(Modifier.padding(32.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    WhitelightLogo(size = 44.dp)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            "Whitelight Bakery",
                            style = DesktopScriptStyle(
                                base = MaterialTheme.typography.titleLarge,
                                color = DesktopAccent,
                            ),
                        )
                        Text(
                            "EST. 2019",
                            style = MaterialTheme.typography.labelSmall,
                            color = DesktopGoldenDark,
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    if (registerMode) "Create staff account" else "Owner sign in",
                    style = DesktopScriptStyle(
                        base = MaterialTheme.typography.headlineMedium,
                        color = DesktopPrimary,
                    ),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    if (registerMode) {
                        "Register for owner approval, then use the Android staff app."
                    } else {
                        "Owner accounts use this desktop dashboard. Staff can register below."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = DesktopMuted,
                )
                Spacer(Modifier.height(20.dp))

                DesktopErrorCard(error, onDismiss = { error = null })
                if (error != null) Spacer(Modifier.height(12.dp))
                notice?.let { message ->
                    DesktopSurfaceCard(
                        modifier = Modifier.fillMaxWidth(),
                        colors = androidx.compose.material3.CardDefaults.cardColors(
                            containerColor = DesktopLightBlue,
                            contentColor = DesktopPrimary,
                        ),
                        elevation = androidx.compose.material3.CardDefaults.cardElevation(defaultElevation = 0.dp),
                    ) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            DesktopStatusPill("Pending approval", DesktopStatusTone.INFO)
                            Spacer(Modifier.width(10.dp))
                            Text(
                                message,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }

                if (registerMode) {
                    OutlinedTextField(
                        value = fullName,
                        onValueChange = { fullName = it },
                        label = { Text("Full name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(12.dp))
                }
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("Email") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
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
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        TextButton(onClick = { passwordVisible = !passwordVisible }) {
                            Text(
                                text = if (passwordVisible) "Hide" else "Show",
                                color = DesktopPrimary,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(20.dp))
                Button(
                    onClick = { submit() },
                    enabled = !busy && state.hasConfig,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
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
                Spacer(Modifier.height(8.dp))
                TextButton(
                    onClick = {
                        registerMode = !registerMode
                        error = null
                        notice = null
                        password = ""
                        passwordVisible = false
                        if (!registerMode) fullName = ""
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        if (registerMode) "Back to sign in" else "Register / Create Account",
                        color = DesktopPrimary,
                    )
                }
            }
        }
        }
    }
}

@Composable
fun DesktopConfigMissingScreen() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        DesktopSurfaceCard(modifier = Modifier.widthIn(max = 560.dp)) {
            Column(Modifier.padding(32.dp)) {
                DesktopStatusPill("Configuration", DesktopStatusTone.WARNING)
                Spacer(Modifier.height(16.dp))
                Text(
                    "Configuration missing",
                    style = MaterialTheme.typography.headlineMedium,
                    color = DesktopPrimary,
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "Supabase configuration was not found. Set SUPABASE_URL and SUPABASE_ANON_KEY " +
                        "as JVM properties (-Dwhitelight.supabaseUrl / -Dwhitelight.supabaseAnonKey), " +
                        "environment variables, or in whitelight.properties / .env next to the app " +
                        "or in the WhitelightBakery config folder, then restart. Use the publishable " +
                        "anon key only; never a service_role key.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = DesktopMuted,
                )
            }
        }
    }
}
