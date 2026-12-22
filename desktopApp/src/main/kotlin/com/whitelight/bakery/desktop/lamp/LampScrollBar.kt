package com.whitelight.bakery.desktop.lamp

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Slim vertical scrollbar for the dark glass card: a fixed-height thumb that
 * slides with [progress] (0..1). Compose Desktop has no scrollbar of its own,
 * so the lamp card draws one to keep long forms discoverable.
 */
@Composable
fun LampScrollBar(
    progress: Float,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier) {
        val thumbHeight = (maxHeight * 0.28f).coerceAtLeast(28.dp)
        val travel = (maxHeight - thumbHeight).coerceAtLeast(0.dp)
        val safeProgress = if (progress.isFinite()) progress.coerceIn(0f, 1f) else 0f
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .offset(y = travel * safeProgress)
                .width(6.dp)
                .height(thumbHeight)
                .background(LampRoom.Muted.copy(alpha = 0.35f), RoundedCornerShape(3.dp)),
        )
    }
}
