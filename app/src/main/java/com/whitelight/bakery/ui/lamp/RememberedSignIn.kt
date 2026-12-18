package com.whitelight.bakery.ui.lamp

import android.content.Context

/**
 * Local, device-only memory of the last email address used to sign in.
 *
 * This is a convenience for the "Remember me" checkbox: it stores **only the
 * email string** in app-private preferences so the field can be prefilled next
 * time. No token, password or session is persisted, and nothing here touches
 * Supabase, roles or the repository.
 */
object RememberedSignIn {
    private const val PREFS = "whitelight.signin"
    private const val KEY_EMAIL = "remembered_email"

    fun email(context: Context): String =
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_EMAIL, "")
            .orEmpty()

    fun remember(context: Context, email: String) {
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_EMAIL, email.trim())
            .apply()
    }

    fun forget(context: Context) {
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_EMAIL)
            .apply()
    }
}
