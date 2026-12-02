package com.whitelight.bakery.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.dp

@Composable
fun DesktopSignInScreen(state: DesktopAppState) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        DesktopSurfaceCard(modifier = Modifier.fillMaxWidth().widthIn(max = 480.dp)) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .background(Brush.horizontalGradient(listOf(DesktopPrimary, DesktopAccent))),
            )
            Column(Modifier.padding(32.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    WhitelightLogo(size = 28.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Whitelight Bakery",
                        style = DesktopScriptStyle(
                            base = MaterialTheme.typography.titleLarge,
                            color = DesktopAccent,
                        ),
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "Welcome back",
                    style = DesktopScriptStyle(
                        base = MaterialTheme.typography.headlineMedium,
                        color = DesktopPrimary,
                    ),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "Owner accounts only. Staff sign in on the Android app.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = DesktopMuted,
                )
                Spacer(Modifier.height(24.dp))

                DesktopErrorCard(error, onDismiss = { error = null })
                if (error != null) Spacer(Modifier.height(12.dp))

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
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(20.dp))
                Button(
                    onClick = {
                        busy = true
                        error = null
                        state.signIn(email, password) { message ->
                            error = message
                            busy = false
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) {
                    Text(if (busy) "Signing in..." else "Sign in")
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

