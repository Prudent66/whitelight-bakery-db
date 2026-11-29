package com.whitelight.bakery.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

@Composable
fun DesktopSignInScreen(state: DesktopAppState) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxSize().padding(48.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(modifier = Modifier.width(420.dp)) {
            Text(
                text = "Whitelight Bakery",
                style = MaterialTheme.typography.headlineLarge,
                color = DesktopPrimary,
            )
            Spacer(Modifier.height(8.dp))
            Text("Owner desktop sign in", style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(24.dp))

            if (error != null) {
                Text(text = error ?: "", color = DesktopDanger, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(8.dp))
            }

            OutlinedTextField(
                value = email,
                onValueChange = { email = it },
                label = { Text("Email") },
                singleLine = true,
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Email),
                modifier = Modifier.width(420.dp),
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("Password") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.width(420.dp),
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
            ) {
                Text(if (busy) "Signing in..." else "Sign in")
            }
        }
    }
}

@Composable
fun DesktopConfigMissingScreen() {
    Column(
        modifier = Modifier.fillMaxSize().padding(48.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Configuration missing", style = MaterialTheme.typography.headlineMedium, color = DesktopPrimary)
        Spacer(Modifier.height(12.dp))
        Text(
            text = "Set SUPABASE_URL and SUPABASE_ANON_KEY in the environment (or as " +
                "whitelight.supabaseUrl / whitelight.supabaseAnonKey JVM properties) before starting the desktop app.",
            style = MaterialTheme.typography.bodyLarge,
            color = DesktopPrimary,
        )
    }
}
