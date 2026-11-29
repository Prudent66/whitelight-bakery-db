package com.whitelight.bakery.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** Mirrors the six roles of public.user_role / the Android app's UserRole enum. */
enum class DesktopRole(val value: String) {
    OWNER("owner"),
    FACTORY_MANAGER("factory_manager"),
    PRODUCTION_SUPERVISOR("production_supervisor"),
    STORE_KEEPER("store_keeper"),
    SALES_DELIVERY_OFFICER("sales_delivery_officer"),
    ACCOUNTS_PAYROLL_OFFICER("accounts_payroll_officer");

    companion object {
        fun from(value: String): DesktopRole? =
            values().firstOrNull { it.value.equals(value.trim(), ignoreCase = true) }
    }
}

/**
 * Supplies the signed-in role to the desktop gate. Until the Supabase desktop
 * client is added, set WHITELIGHT_ROLE=owner (env) or -Dwhitelight.role=owner
 * (JVM arg) for local testing. When absent, access is denied by default.
 */
object DesktopRoleProvider {
    private const val ENV_ROLE = "WHITELIGHT_ROLE"
    private const val PROP_ROLE = "whitelight.role"

    fun currentRole(): DesktopRole? {
        val raw = System.getenv(ENV_ROLE) ?: System.getProperty(PROP_ROLE)
        return raw?.takeIf { it.isNotBlank() }?.let { DesktopRole.from(it) }
    }
}

/** Desktop entry guard: only OWNER reaches the dashboard; everyone else is blocked. */
@Composable
fun OwnerAccessGate(role: DesktopRole?, content: @Composable () -> Unit) {
    if (role == DesktopRole.OWNER) {
        content()
    } else {
        AccessDeniedScreen(role)
    }
}

@Composable
private fun AccessDeniedScreen(role: DesktopRole?) {
    val roleLabel = role?.value ?: "not signed in / unknown"
    Surface(modifier = Modifier.fillMaxSize(), color = DesktopBackground) {
        Column(
            modifier = Modifier.fillMaxSize().padding(48.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "Owner access only",
                style = MaterialTheme.typography.headlineMedium,
                color = DesktopPrimary,
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = "The desktop dashboard is available to the owner role only. " +
                    "Your role ($roleLabel) can use the Whitelight Bakery Android app instead.",
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
                color = DesktopPrimary,
            )
        }
    }
}
