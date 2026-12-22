package com.whitelight.bakery.ui.lamp

import androidx.compose.ui.graphics.Color

/**
 * One step of the pull-cord colour cycle. The colour at the current step drives
 * the lamp bulb + glow, the light cone, the card accent, the tabs and the
 * primary button, exactly like the `--rgb` custom property in the prototype.
 */
data class LampShade(val key: String, val color: Color)

/** Blue, white, amber, cyan, pink, green — the pull order from the prototype. */
val LampShades: List<LampShade> = listOf(
    LampShade("blue", Color(0xFF4A96FF)),
    LampShade("white", Color(0xFFF0F6FF)),
    LampShade("amber", Color(0xFFFABE32)),
    LampShade("cyan", Color(0xFF22D3DC)),
    LampShade("pink", Color(0xFFF03E80)),
    LampShade("green", Color(0xFF46DE8C)),
)

/** Warm brass shown once the cord has been pulled past the last shade. */
val LampOffGold = Color(0xFFC4A656)

/** Blackout stage: no cone, bulb, floor glow or login card until the cord is pulled. */
const val LAMP_OFF_STAGE: Int = -1

/** Default lit stage for the in-app shell when no local preference exists yet. */
const val LAMP_DEFAULT_STAGE: Int = 0

/** Login starts in blackout; one pull lights the first blue shade. */
const val LAMP_START_STAGE: Int = LAMP_OFF_STAGE

/**
 * Index reached after one more pull from [stage]. The full cycle is
 * off (-1) -> blue -> white -> amber -> cyan -> pink -> green -> off.
 */
fun nextLampStage(stage: Int): Int = when {
    stage < LAMP_DEFAULT_STAGE -> LAMP_DEFAULT_STAGE
    stage >= LampShades.lastIndex -> LAMP_OFF_STAGE
    else -> stage + 1
}

/** Whether [stage] is one of the lit shades. */
fun lampIsLit(stage: Int): Boolean = stage in LampShades.indices

/** Accent for [stage]; the off state falls back to muted brass. */
fun lampAccent(stage: Int): Color =
    if (stage in LampShades.indices) LampShades[stage].color else LampOffGold

/**
 * Beam aim for [stage], in -1..1. Each lamp shade swivels the head and light
 * cone to a distinct direction so cycling shades visibly changes the lamp's
 * orientation as well as its colour:
 * blue -> far left, white -> straight down, amber -> far right,
 * cyan -> left, pink -> right, green -> slight right, off -> straight.
 */
fun lampBeamDirection(stage: Int): Float = when (stage) {
    0 -> -1f
    1 -> 0f
    2 -> 1f
    3 -> -0.55f
    4 -> 0.65f
    5 -> 0.25f
    else -> 0f
}

/** Dark-room palette ported from the prototype (single dark look by choice). */
object LampRoom {
    val Background = Color(0xFF04060A)
    val PanelTop = Color(0xFF0E131B)
    val Panel = Color(0xFF0B0F15)
    val Field = Color(0xFF070A0F)
    val Line = Color(0x14FFFFFF)
    val Foreground = Color(0xFFEEF2F8)
    val Muted = Color(0xFF7B8596)
    val Hint = Color(0xFF6B7384)
    val Placeholder = Color(0xFF566074)
    val LabelText = Color(0xFFDFE5EE)
    val CheckText = Color(0xFFCDD5E1)

    // Lamp metalwork.
    val MetalLight = Color(0xFF2B3633)
    val MetalMid = Color(0xFF151D1C)
    val MetalDark = Color(0xFF0C1211)
    val ArmDark = Color(0xFF1D2826)
    val JointFill = Color(0xFF080C0E)
    val KnobFill = Color(0xFF05080A)

    // Emblem.
    val DiscFill = Color(0xFF05080F)
    val DiscInner = Color(0xFF09101C)
    val WindowFill = Color(0xFF18202F)

    // Text painted on top of the accent button / emblem banner.
    val InkOnAccent = Color(0xFF050810)
    val InkOnButton = Color(0xFF0A0D12)
}
