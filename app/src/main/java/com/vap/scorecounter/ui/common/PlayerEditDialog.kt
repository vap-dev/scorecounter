package com.vap.scorecounter.ui.common

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.vap.scorecounter.data.GamePlayerEntity
import com.vap.scorecounter.ui.theme.AvatarResIds
import com.vap.scorecounter.ui.theme.DefaultPlayerHex
import com.vap.scorecounter.ui.theme.PlayerColors
import com.vap.scorecounter.ui.theme.contrastingContentColor
import com.vap.scorecounter.ui.theme.toPlayerColor
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/**
 * Единый диалог создания и редактирования участника игры (SPEC 2.2.2).
 * [player] == null — создание, иначе редактирование с удалением из текущей игры.
 */
@Composable
fun PlayerEditDialog(
    player: GamePlayerEntity?,
    onDismiss: () -> Unit,
    onSave: (name: String, colorHex: String, avatarResId: Int) -> Unit,
    onDelete: (() -> Unit)? = null
) {
    var name by rememberSaveable(player?.id) {
        mutableStateOf(player?.name.orEmpty())
    }
    var colorHex by rememberSaveable(player?.id) {
        mutableStateOf(player?.colorHex ?: DefaultPlayerHex)
    }
    var avatarResId by rememberSaveable(player?.id) {
        mutableStateOf(player?.avatarResId ?: AvatarResIds.first())
    }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    val selectedColor = remember(colorHex) { colorHex.toPlayerColor() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (player == null) "Новый участник" else "Изменить участника",
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Закрыть")
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Имя") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        // Пока поле пустое, клавиатура должна открыться в Caps;
                        // после первого символа возвращаем обычный регистр.
                        capitalization = if (name.isEmpty()) {
                            KeyboardCapitalization.Characters
                        } else {
                            KeyboardCapitalization.None
                        }
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Цвет",
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(selectedColor)
                            .border(
                                width = 1.dp,
                                color = MaterialTheme.colorScheme.outline,
                                shape = CircleShape
                            )
                    )
                }

                ColorWheel(
                    colorHex = colorHex,
                    onColorSelected = { colorHex = it },
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PlayerColors.chunked(5).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { option ->
                                val selected = option.hex == colorHex
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(option.color)
                                        .border(
                                            width = if (selected) 3.dp else 1.dp,
                                            color = if (selected) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.outline,
                                            shape = CircleShape
                                        )
                                        .clickable { colorHex = option.hex },
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (selected) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = null,
                                            tint = contrastingContentColor(option.color),
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Text("Аватар", style = MaterialTheme.typography.titleSmall)
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    items(AvatarResIds) { resId ->
                        val selected = resId == avatarResId
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .border(
                                    width = if (selected) 3.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outline,
                                    shape = CircleShape
                                )
                                .clickable { avatarResId = resId }
                                .padding(4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            PlayerAvatar(
                                avatarResId = resId,
                                colorHex = colorHex,
                                size = 32.dp
                            )
                        }
                    }
                    item {
                        // Камера — заглушка на будущее: визуально неактивна.
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .alpha(0.45f)
                                .semantics {
                                    contentDescription = "Камера, скоро"
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text("📷", style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (onDelete != null) {
                    TextButton(
                        onClick = { showDeleteConfirm = true },
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Удалить")
                    }
                }
                TextButton(
                    onClick = { onSave(name.trim(), colorHex, avatarResId) },
                    enabled = name.isNotBlank()
                ) {
                    Text("Сохранить")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Отмена")
            }
        }
    )

    if (showDeleteConfirm && onDelete != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Удалить игрока из игры?") },
            text = {
                Text(
                    "Игрок будет скрыт из состава игры и экрана счёта. " +
                        "Его результаты в истории сохранятся."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirm = false
                    onDelete()
                }) {
                    Text("Удалить")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("Отмена")
                }
            }
        )
    }
}

/**
 * Цветовой круг: угол задаёт hue, расстояние от центра — saturation.
 * В центре белый цвет, на краю — полностью насыщенный оттенок.
 */
@Composable
private fun ColorWheel(
    colorHex: String,
    onColorSelected: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val selected = remember(colorHex) { colorHex.toPlayerColor() }
    val hsv = remember(selected) {
        FloatArray(3).also {
            android.graphics.Color.colorToHSV(selected.toArgb(), it)
        }
    }

    Canvas(
        modifier = modifier
            .size(160.dp)
            .clip(CircleShape)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val radius = min(size.width, size.height) / 2f
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val dx = offset.x - center.x
                    val dy = offset.y - center.y
                    val distance = hypot(dx.toDouble(), dy.toDouble()).toFloat()
                    if (distance <= radius) {
                        var angle = Math.toDegrees(
                            atan2(dy.toDouble(), dx.toDouble())
                        ).toFloat()
                        if (angle < 0f) angle += 360f
                        val saturation = (distance / radius).coerceIn(0f, 1f)
                        onColorSelected(
                            Color.hsv(angle % 360f, saturation, 1f).toHexString()
                        )
                    }
                }
            }
    ) {
        drawCircle(
            brush = Brush.sweepGradient(
                listOf(
                    Color.Red,
                    Color.Yellow,
                    Color.Green,
                    Color.Cyan,
                    Color.Blue,
                    Color.Magenta,
                    Color.Red
                )
            )
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color.White, Color.Transparent),
                center = center,
                radius = size.minDimension / 2f
            )
        )
        if (hsv[1] > 0f) {
            val angle = Math.toRadians(hsv[0].toDouble())
            val markerDistance = size.minDimension / 2f * hsv[1]
            val marker = Offset(
                x = center.x + cos(angle).toFloat() * markerDistance,
                y = center.y + sin(angle).toFloat() * markerDistance
            )
            drawCircle(
                color = Color.Black,
                radius = 6.dp.toPx(),
                center = marker,
                style = Stroke(width = 3.dp.toPx())
            )
            drawCircle(
                color = Color.White,
                radius = 6.dp.toPx(),
                center = marker,
                style = Stroke(width = 1.5.dp.toPx())
            )
        }
    }
}

private fun Color.toHexString(): String =
    String.format(Locale.US, "#%06X", toArgb() and 0xFFFFFF)
