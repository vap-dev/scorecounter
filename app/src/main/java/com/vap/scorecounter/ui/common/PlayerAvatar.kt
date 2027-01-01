package com.vap.scorecounter.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.Image
import com.vap.scorecounter.data.builtInAvatar
import com.vap.scorecounter.ui.theme.contrastingContentColor
import com.vap.scorecounter.ui.theme.toPlayerColor

/**
 * Аватар игрока: встроенный/импортированный рисунок, иначе инициалы.
 * Пользовательские изображения декодируются с downsampling и кэшем.
 */
@Composable
fun PlayerAvatar(
    name: String,
    colorHex: String,
    customAvatarUri: String?,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp
) {
    val background = colorHex.toPlayerColor()
    val contentColor = contrastingContentColor(background)
    val builtIn = builtInAvatar(customAvatarUri)
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(
        initialValue = if (builtIn == null && customAvatarUri != null) {
            AvatarImageCache.peek(customAvatarUri)
        } else {
            null
        },
        customAvatarUri
    ) {
        value = if (builtIn == null && customAvatarUri != null) {
            AvatarImageCache.load(context, customAvatarUri)
        } else {
            null
        }
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(background),
        contentAlignment = Alignment.Center
    ) {
        when {
            builtIn != null -> Icon(
                painter = painterResource(builtIn.builtInResId!!),
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(size * 0.6f)
            )

            bitmap != null -> Image(
                bitmap = bitmap!!,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )

            else -> Text(
                text = playerInitials(name),
                color = contentColor,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                fontSize = with(LocalDensity.current) { (size * 0.38f).toSp() },
                modifier = Modifier.align(Alignment.Center)
            )
        }
    }
}

internal fun playerInitials(name: String): String {
    val words = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (words.isEmpty()) return "?"
    return if (words.size == 1) {
        words.first().take(1).uppercase()
    } else {
        (words.first().take(1) + words.last().take(1)).uppercase()
    }
}
