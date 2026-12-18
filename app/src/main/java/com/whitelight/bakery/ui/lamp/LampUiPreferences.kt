package com.whitelight.bakery.ui.lamp

import android.content.Context

/**
 * Local-only UI preference for the in-app lamp accent. Stores just the stage
 * index; it never touches auth, roles or Supabase.
 */
object LampUiPreferences {
    private const val PREFS = "whitelight.lamp.ui"
    private const val KEY_STAGE = "stage"

    private fun valid(stage: Int): Int =
        if (stage in LAMP_OFF_STAGE..LampShades.lastIndex) stage else LAMP_DEFAULT_STAGE

    fun readStage(context: Context): Int = runCatching {
        val app = context.applicationContext ?: context
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getInt(KEY_STAGE, LAMP_DEFAULT_STAGE)
    }.getOrDefault(LAMP_DEFAULT_STAGE).let(::valid)

    fun writeStage(context: Context, stage: Int) {
        runCatching {
            val app = context.applicationContext ?: context
            app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putInt(KEY_STAGE, valid(stage))
                .apply()
        }
    }
}
