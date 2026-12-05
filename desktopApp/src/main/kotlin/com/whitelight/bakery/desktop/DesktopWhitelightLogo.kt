package com.whitelight.bakery.desktop

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Official Whitelight Bakery EST. 2019 circular emblem.
 *
 * The source PNG is square, so the box keeps a strict 1:1 aspect ratio. The
 * [showMonogram] parameter is retained for call-site compatibility.
 */
@Composable
fun WhitelightLogo(
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    showMonogram: Boolean = true,
) {
    Box(modifier = modifier.size(size)) {
        Image(
            painter = painterResource("whitelight_emblem.png"),
            contentDescription = "Whitelight Bakery EST. 2019 emblem",
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
        )
    }
}
