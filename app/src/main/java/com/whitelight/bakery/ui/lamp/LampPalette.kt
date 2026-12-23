package com.whitelight.bakery.ui.lamp

import androidx.compose.ui.graphics.Color

/**
 * One lamp shade palette. The seven tokens mirror the shared `bakery_ui.html`
 * design table exactly: active accent, dark ink, app background, ink on the
 * accent, header/drawer surface, header/drawer text and the lamp beam colour.
 */
data class LampShade(
    val key: String,
    val accent: Color,
    val dark: Color,
    val background: Color,
    val on: Color,
    val header: Color,
    val headerText: Color,
    val lamp: Color,
) {
    /** Backwards-compatible alias for the raw accent colour. */
    val color: Color get() = accent
}

/** Blue, white, amber, cyan, pink, green, brass — the seven pull order shades. */
val LampShades: List<LampShade> = listOf(
    LampShade(
        key = "blue",
        accent = Color(0xFF3D86E8),
        dark = Color(0xFF27497F),
        background = Color(0xFFE9EEF7),
        on = Color(0xFFFFFFFF),
        header = Color(0xFF27497F),
        headerText = Color(0xFFFFFFFF),
        lamp = Color(0xFF6FB0FF),
    ),
    LampShade(
        key = "white",
        accent = Color(0xFF53627F),
        dark = Color(0xFF27344F),
        background = Color(0xFFEEF0F4),
        on = Color(0xFFFFFFFF),
        header = Color(0xFFE6E9EE),
        headerText = Color(0xFF1C2740),
        lamp = Color(0xFFFFFFFF),
    ),
    LampShade(
        key = "amber",
        accent = Color(0xFFD9A425),
        dark = Color(0xFF6E5012),
        background = Color(0xFFF7F1E2),
        on = Color(0xFF2B2000),
        header = Color(0xFFFAC658),
        headerText = Color(0xFF2B2000),
        lamp = Color(0xFFFFE9A0),
    ),
    LampShade(
        key = "cyan",
        accent = Color(0xFF14A3AF),
        dark = Color(0xFF0D555C),
        background = Color(0xFFE5F5F6),
        on = Color(0xFFFFFFFF),
        header = Color(0xFF55D9E0),
        headerText = Color(0xFF00363A),
        lamp = Color(0xFFD5FDFF),
    ),
    LampShade(
        key = "pink",
        accent = Color(0xFFD93D72),
        dark = Color(0xFF7E2444),
        background = Color(0xFFF8E9EE),
        on = Color(0xFFFFFFFF),
        header = Color(0xFF702A43),
        headerText = Color(0xFFFFFFFF),
        lamp = Color(0xFFFF5C9A),
    ),
    LampShade(
        key = "green",
        accent = Color(0xFF23995A),
        dark = Color(0xFF14603A),
        background = Color(0xFFE8F6EE),
        on = Color(0xFFFFFFFF),
        header = Color(0xFF69E399),
        headerText = Color(0xFF073B1E),
        lamp = Color(0xFFE0FFEC),
    ),
    LampShade(
        key = "brass",
        accent = Color(0xFFB59A48),
        dark = Color(0xFF54461F),
        background = Color(0xFFEFECE2),
        on = Color(0xFF1F1800),
        header = Color(0xFF5B5036),
        headerText = Color(0xFFFFFFFF),
        lamp = Color(0xFFE2CD88),
    ),
)

/** Warm brass used while the lamp is switched off. */
val LampOffGold = Color(0xFFB59A48)

/** Blackout stage: no cone, bulb, floor glow or login card until the cord is pulled. */
const val LAMP_OFF_STAGE: Int = -1

/** Default lit stage for the in-app shell when no local preference exists yet. */
const val LAMP_DEFAULT_STAGE: Int = 0

/** Login starts in blackout; one pull lights the first blue shade. */
const val LAMP_START_STAGE: Int = LAMP_OFF_STAGE

/**
 * Index reached after one more pull from [stage]. The full cycle is
 * off (-1) -> blue -> white -> amber -> cyan -> pink -> green -> brass -> off.
 */
fun nextLampStage(stage: Int): Int = when {
    stage < LAMP_DEFAULT_STAGE -> LAMP_DEFAULT_STAGE
    stage >= LampShades.lastIndex -> LAMP_OFF_STAGE
    else -> stage + 1
}

/** Whether [stage] is one of the seven lit shades. */
fun lampIsLit(stage: Int): Boolean = stage in LampShades.indices

/** Full token palette for [stage]; the off state reuses the muted brass palette. */
fun lampShade(stage: Int): LampShade =
    LampShades.getOrNull(stage) ?: LampShades.last()

/** Accent for [stage] (`--a`); the off state falls back to muted brass. */
fun lampAccent(stage: Int): Color = lampShade(stage).accent

/** Dark ink / default foreground token (`--d`). */
fun lampDark(stage: Int): Color = lampShade(stage).dark

/** App background token (`--bg`). */
fun lampBackground(stage: Int): Color = lampShade(stage).background

/** Ink painted on an accent fill (`--on`). */
fun lampOn(stage: Int): Color = lampShade(stage).on

/** Header and drawer surface token (`--h`). */
fun lampHeader(stage: Int): Color = lampShade(stage).header

/** Header and drawer foreground token (`--ht`). */
fun lampHeaderText(stage: Int): Color = lampShade(stage).headerText

/** Bulb, light cone and floor-pool colour token (`--l`). */
fun lampBeamColor(stage: Int): Color = lampShade(stage).lamp

/**
 * Beam aim for [stage], in -1..1. Each lamp shade swivels the head and light
 * cone to a distinct direction so cycling shades visibly changes the lamp's
 * orientation as well as its colour:
 * blue -> far left, white -> straight down, amber -> far right,
 * cyan -> left, pink -> right, green -> slight right, brass -> left, off -> straight.
 */
fun lampBeamDirection(stage: Int): Float = when (stage) {
    0 -> -1f
    1 -> 0f
    2 -> 1f
    3 -> -0.55f
    4 -> 0.65f
    5 -> 0.25f
    6 -> -0.78f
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
