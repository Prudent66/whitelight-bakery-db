package com.whitelight.bakery.desktop.lamp

import java.util.prefs.Preferences

/**
 * Local-only UI preference for the in-app lamp accent. Stores just the stage
 * index; it never touches auth, roles or Supabase.
 */
object LampUiPreferences {
    private const val KEY_STAGE = "lamp_stage"

    private fun node(): Preferences? = runCatching {
        Preferences.userRoot().node("com/whitelight/bakery/lamp")
    }.getOrNull()

    private fun valid(stage: Int): Int =
        if (stage in LAMP_OFF_STAGE..LampShades.lastIndex) stage else LAMP_DEFAULT_STAGE

    fun readStage(): Int = runCatching {
        node()?.getInt(KEY_STAGE, LAMP_DEFAULT_STAGE) ?: LAMP_DEFAULT_STAGE
    }.getOrDefault(LAMP_DEFAULT_STAGE).let(::valid)

    fun writeStage(stage: Int) {
        runCatching { node()?.putInt(KEY_STAGE, valid(stage)) }
    }
}
