package com.whitelight.bakery.desktop.lamp

import java.util.prefs.Preferences

/**
 * Local, machine-only memory of the last email address used to sign in.
 *
 * This backs the "Remember me" checkbox: it stores **only the email string** in
 * the user's Java preferences node so the field can be prefilled next launch.
 * No token, password or session is persisted, and nothing here touches Supabase,
 * roles or the shared repository.
 */
object RememberedSignIn {
    private const val KEY_EMAIL = "remembered_email"

    private fun node(): Preferences? = runCatching {
        Preferences.userRoot().node("com/whitelight/bakery/signin")
    }.getOrNull()

    fun email(): String = runCatching {
        node()?.get(KEY_EMAIL, "").orEmpty()
    }.getOrDefault("")

    fun remember(email: String) {
        runCatching { node()?.put(KEY_EMAIL, email.trim()) }
    }

    fun forget() {
        runCatching { node()?.remove(KEY_EMAIL) }
    }
}
