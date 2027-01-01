package com.vap.scorecounter.ui.common

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.vap.scorecounter.data.AvatarImportResult
import com.vap.scorecounter.data.AvatarRepository
import com.vap.scorecounter.data.SavedAvatar
import kotlinx.coroutines.launch

/**
 * Внутренний пикер «Сохранённые рисунки». Импорт идёт через SAF
 * OpenDocument с MIME-типом image, но файл сразу копируется в app storage.
 */
@Composable
fun AvatarPickerDialog(
    currentUri: String?,
    playerName: String,
    colorHex: String,
    avatarRepository: AvatarRepository,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit
) {
    var avatars by remember { mutableStateOf<List<SavedAvatar>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var importing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(avatarRepository) {
        loading = true
        avatars = avatarRepository.savedAvatars()
        loading = false
    }

    val openDocument = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            importing = true
            error = null
            when (val result = avatarRepository.import(uri)) {
                is AvatarImportResult.Success -> {
                    avatars = avatarRepository.savedAvatars()
                    importing = false
                    onSelect(result.uri)
                    onDismiss()
                }

                is AvatarImportResult.Failure -> {
                    error = result.message
                    importing = false
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Сохранённые рисунки") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (error != null) {
                    Text(
                        text = error.orEmpty(),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 150.dp, max = 340.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (loading) {
                        CircularProgressIndicator()
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(3),
                            modifier = Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(avatars, key = { it.uri }) { avatar ->
                                AvatarGridItem(
                                    avatar = avatar,
                                    playerName = playerName,
                                    colorHex = colorHex,
                                    selected = avatar.uri == currentUri,
                                    onClick = {
                                        onSelect(avatar.uri)
                                        onDismiss()
                                    }
                                )
                            }
                        }
                    }
                }
                OutlinedButton(
                    onClick = { openDocument.launch(arrayOf("image/*")) },
                    enabled = !importing,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (importing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Импорт…")
                    } else {
                        Text("Добавить рисунок")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Готово")
            }
        },
        dismissButton = {
            TextButton(onClick = {
                onSelect(null)
                onDismiss()
            }) {
                Text("Сбросить на стандартную")
            }
        }
    )
}

@Composable
private fun AvatarGridItem(
    avatar: SavedAvatar,
    playerName: String,
    colorHex: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .clip(CircleShape)
            .border(
                width = if (selected) 3.dp else 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.outline,
                shape = CircleShape
            )
            .clickable(onClick = onClick)
            .padding(6.dp)
            .semantics { contentDescription = "Выбрать рисунок: ${avatar.label}" },
        contentAlignment = Alignment.Center
    ) {
        PlayerAvatar(
            name = playerName,
            colorHex = colorHex,
            customAvatarUri = avatar.uri,
            size = 58.dp
        )
    }
}
