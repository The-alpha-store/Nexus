package com.willykez.nexusforge.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.willykez.nexusforge.R

/** The Nexus anvil, the same artwork as the launcher icon, used in headers and the drawer. */
@Composable
fun NexusMark(modifier: Modifier = Modifier, size: Dp = 32.dp) {
    Image(
        painter = painterResource(R.drawable.nexus_logo),
        contentDescription = "Nexus Forge",
        modifier = modifier.size(size).clip(RoundedCornerShape(size * 0.24f))
    )
}
