package com.whitelight.bakery.ui.lamp

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * Compact top-header lamp control + fixed WHITE LIGHT BAKERY emblem. Pulling
 * the cord cycles the same shade order as the login screen and updates the
 * local UI preference owned by the app shell.
 */
@Composable
fun LampHeaderControl(
    stage: Int,
    onStageChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = true,
    showEmblem: Boolean = true,
) {
    val accent = lampAccent(stage)
    val lit = lampIsLit(stage)
    val pull = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    // Prominent lamp silhouette: large enough to read as the hero lamp on the
    // top bar and drawer, while still fitting inside the header height.
    val lampHeight = if (compact) 64.dp else 86.dp
    // PullCordLamp is authored in a 64 x 80 viewBox; match it so the lamp never
    // squeezes or clips its own beam/cord artwork.
    val lampWidth = lampHeight * (64f / 80f)
    val emblemSize = if (compact) 52.dp else 64.dp
    val beamDirection by animateFloatAsState(
        targetValue = lampBeamDirection(stage),
        animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessLow),
        label = "lamp-header-beam-direction",
    )

    fun pullCord() {
        onStageChange(nextLampStage(stage))
        scope.launch {
            pull.animateTo(1f, tween(durationMillis = 110, easing = FastOutSlowInEasing))
            pull.animateTo(
                targetValue = 0f,
                animationSpec = spring(
                    dampingRatio = 0.28f,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            )
        }
    }

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 8.dp),
    ) {
        // Lamp first so the cone always shines rightwards toward the emblem/logo.
        PullCordLamp(
            accent = accent,
            lit = lit,
            pull = pull.value,
            onPull = { pullCord() },
            description = "Header lamp control",
            onClickLabel = "Cycle lamp accent",
            direction = beamDirection,
            beamColor = lampBeamColor(stage),
            modifier = Modifier
                .height(lampHeight)
                .width(lampWidth),
        )
        if (showEmblem) {
            WhitelightLampEmblem(
                accent = accent,
                lit = true,
                modifier = Modifier.size(emblemSize),
            )
        }
    }
}
