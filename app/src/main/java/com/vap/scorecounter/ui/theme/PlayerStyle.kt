package com.vap.scorecounter.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.vap.scorecounter.R

/** Фиксированные оттенки игроков: 5 светлых и 5 тёмных (SPEC 2.3). */
data class PlayerColorOption(val color: Color, val hex: String)

val PlayerColors: List<PlayerColorOption> = listOf(
    PlayerColorOption(Color(0xFFFFCDD2), "#FFCDD2"),
    PlayerColorOption(Color(0xFFFFF9C4), "#FFF9C4"),
    PlayerColorOption(Color(0xFFC8E6C9), "#C8E6C9"),
    PlayerColorOption(Color(0xFFBBDEFB), "#BBDEFB"),
    PlayerColorOption(Color(0xFFE1BEE7), "#E1BEE7"),
    PlayerColorOption(Color(0xFFC62828), "#C62828"),
    PlayerColorOption(Color(0xFFF9A825), "#F9A825"),
    PlayerColorOption(Color(0xFF2E7D32), "#2E7D32"),
    PlayerColorOption(Color(0xFF1565C0), "#1565C0"),
    PlayerColorOption(Color(0xFF6A1B9A), "#6A1B9A")
)

val AvatarResIds: List<Int> = listOf(
    R.drawable.avatar_1,
    R.drawable.avatar_2,
    R.drawable.avatar_3,
    R.drawable.avatar_4,
    R.drawable.avatar_5,
    R.drawable.avatar_6
)

const val DefaultPlayerHex = "#BBDEFB"

fun String.toPlayerColor(): Color = Color(android.graphics.Color.parseColor(this))

/** Контрастный текст/иконка на фоне игрока (SPEC 2.2.3). */
fun contrastingContentColor(background: Color): Color =
    if (background.luminance() > 0.5f) Color(0xFF1C1B1F) else Color.White
