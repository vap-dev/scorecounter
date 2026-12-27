package com.vap.scorecounter.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vap.scorecounter.ui.theme.contrastingContentColor
import com.vap.scorecounter.ui.theme.toPlayerColor

@Composable
fun PlayerAvatar(
    avatarResId: Int,
    colorHex: String,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp
) {
    val background = colorHex.toPlayerColor()
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(background),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(avatarResId),
            contentDescription = null,
            tint = contrastingContentColor(background),
            modifier = Modifier.size(size * 0.6f)
        )
    }
}
