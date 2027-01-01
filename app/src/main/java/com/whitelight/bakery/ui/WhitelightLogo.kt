package com.whitelight.bakery.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.whitelight.bakery.theme.LocalLampAccent
import com.whitelight.bakery.ui.lamp.WhitelightLampEmblem

/**
 * Animated Whitelight Bakery EST. 2019 emblem used everywhere the old blue PNG
 * appeared. It renders the same Canvas emblem as the login screen, tinted with
 * the active in-app lamp accent and gently breathing while lit.
 *
 * The [showMonogram] parameter is retained for call-site compatibility.
 */
@Composable
fun WhitelightLogo(
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    showMonogram: Boolean = true,
) {
    Box(
        modifier = modifier
            .size(size)
            .semantics { contentDescription = "Whitelight Bakery EST. 2019 emblem" },
    ) {
        WhitelightLampEmblem(
            accent = LocalLampAccent.current,
            lit = true,
            modifier = Modifier.fillMaxSize(),
        )
    }
}
