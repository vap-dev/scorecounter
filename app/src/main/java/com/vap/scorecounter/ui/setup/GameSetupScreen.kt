package com.vap.scorecounter.ui.setup

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vap.scorecounter.data.AvatarRepository
import com.vap.scorecounter.data.GamePlayerEntity
import com.vap.scorecounter.data.backup.GamesBackupException
import com.vap.scorecounter.ui.common.PlayerAvatar
import com.vap.scorecounter.ui.common.PlayerEditDialog
import com.vap.scorecounter.ui.games.GamesBackupFile
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GameSetupScreen(
    viewModel: GameSetupViewModel,
    avatarRepository: AvatarRepository,
    onBack: () -> Unit,
    onHistory: () -> Unit,
    onStarted: (Long) -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val content = uiState as? GameSetupUiState.Content
    val gameName = content?.gameName.orEmpty()
    val snackbarHostState = remember { SnackbarHostState() }
    var showCreateDialog by remember { mutableStateOf(false) }
    var editingPlayer by remember { mutableStateOf<GamePlayerEntity?>(null) }
    var backupBusy by remember { mutableStateOf(false) }
    val error = content?.error

    LaunchedEffect(error) {
        if (error != null) {
            // Диалог в отдельном окне перекрывает Snackbar — закрываем его,
            // чтобы ошибка (например, лимит 15 участников) была видна.
            if (showCreateDialog) showCreateDialog = false
            snackbarHostState.showSnackbar(error, duration = SnackbarDuration.Short)
            viewModel.clearError()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(gameName.ifBlank { "Настройка игры" })
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                    }
                },
                actions = {
                    IconButton(onClick = onHistory) {
                        Text(
                            text = "🕘",
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.semantics {
                                contentDescription = "История"
                            }
                        )
                    }
                    TextButton(
                        onClick = {
                            val name = gameName
                            scope.launch {
                                backupBusy = true
                                try {
                                    val json = viewModel.exportBackup()
                                    val file = GamesBackupFile.write(context, json, name)
                                    GamesBackupFile.share(context, file, name)
                                } catch (exception: GamesBackupException) {
                                    Toast.makeText(
                                        context,
                                        exception.message
                                            ?: "Не удалось сформировать файл экспорта",
                                        Toast.LENGTH_LONG
                                    ).show()
                                } catch (_: Exception) {
                                    Toast.makeText(
                                        context,
                                        "Не удалось сформировать файл экспорта",
                                        Toast.LENGTH_LONG
                                    ).show()
                                } finally {
                                    backupBusy = false
                                }
                            }
                        },
                        enabled = content != null && !backupBusy
                    ) {
                        Text("Экспорт")
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        // После закрытия диалога пересоздаём содержимое: иначе новая строка
        // участника может остаться отрисованной с затемнёнными элементами.
        key(showCreateDialog) {
            when (val state = uiState) {
                GameSetupUiState.Loading -> Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }

                is GameSetupUiState.Content -> GameSetupContent(
                    state = state,
                    modifier = Modifier.padding(padding),
                    onAddPlayer = { showCreateDialog = true },
                    onPlayerClick = { editingPlayer = it },
                    onActiveChange = viewModel::setActive,
                    onInitialScoreChange = viewModel::setInitialScore,
                    onStepSizeChange = viewModel::setStepSize,
                    onStart = { viewModel.start(onStarted) }
                )
            }
        }
    }

    if (showCreateDialog) {
        PlayerEditDialog(
            player = null,
            avatarRepository = avatarRepository,
            onDismiss = { showCreateDialog = false },
            onSave = { name, colorHex, avatarResId, customAvatarUri ->
                viewModel.addPlayer(name, colorHex, avatarResId, customAvatarUri) {
                    showCreateDialog = false
                }
            }
        )
    }

    editingPlayer?.let { player ->
        PlayerEditDialog(
            player = player,
            avatarRepository = avatarRepository,
            onDismiss = { editingPlayer = null },
            onSave = { name, colorHex, avatarResId, customAvatarUri ->
                viewModel.updatePlayer(
                    player.id,
                    name,
                    colorHex,
                    avatarResId,
                    customAvatarUri
                )
                editingPlayer = null
            },
            onDelete = {
                viewModel.removePlayer(player.id)
                editingPlayer = null
            }
        )
    }
}

@Composable
private fun GameSetupContent(
    state: GameSetupUiState.Content,
    modifier: Modifier,
    onAddPlayer: () -> Unit,
    onPlayerClick: (GamePlayerEntity) -> Unit,
    onActiveChange: (Long, Boolean) -> Unit,
    onInitialScoreChange: (Int) -> Unit,
    onStepSizeChange: (Int) -> Unit,
    onStart: () -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Участники",
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = "${state.players.size} из $MAX_PLAYERS",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(Modifier.height(8.dp))

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (state.players.isEmpty()) {
                item {
                    Text(
                        text = "Участников пока нет. Добавьте первого.",
                        modifier = Modifier.padding(vertical = 16.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            items(state.players, key = { it.id }) { player ->
                key(
                    player.id,
                    player.name,
                    player.colorHex,
                    player.avatarResId,
                    player.customAvatarUri,
                    player.isActive
                ) {
                    PlayerRow(
                        player = player,
                        onClick = { onPlayerClick(player) },
                        onActiveChange = { active -> onActiveChange(player.id, active) }
                    )
                }
            }
        }

        OutlinedButton(
            onClick = onAddPlayer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                imageVector = Icons.Default.Add,
                contentDescription = null
            )
            Spacer(Modifier.width(8.dp))
            Text("Добавить участника")
        }

        Spacer(Modifier.height(12.dp))

        NumberRow(
            label = "Стартовый счёт",
            value = state.initialScore,
            onValueChange = onInitialScoreChange
        )

        Spacer(Modifier.height(8.dp))

        NumberRow(
            label = "Шаг изменения",
            value = state.stepSize,
            onValueChange = onStepSizeChange
        )

        Spacer(Modifier.height(12.dp))

        Button(
            onClick = onStart,
            enabled = state.players.any { it.isActive },
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
        ) {
            Text(if (state.started) "Продолжить" else "Начать")
        }
    }
}

@Composable
private fun PlayerRow(
    player: GamePlayerEntity,
    onClick: () -> Unit,
    onActiveChange: (Boolean) -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PlayerAvatar(
                name = player.name,
                colorHex = player.colorHex,
                customAvatarUri = player.customAvatarUri,
                size = 40.dp,
                modifier = Modifier.alpha(if (player.isActive) 1f else 0.45f)
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = player.name,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier
                    .weight(1f)
                    .alpha(if (player.isActive) 1f else 0.45f)
            )
            Switch(
                checked = player.isActive,
                onCheckedChange = onActiveChange
            )
        }
    }
}

@Composable
private fun NumberRow(
    label: String,
    value: Int,
    onValueChange: (Int) -> Unit
) {
    var text by rememberSaveable { mutableStateOf(value.toString()) }
    LaunchedEffect(value) {
        if (text.toIntOrNull() != value) text = value.toString()
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f)
        )

        IconButton(
            onClick = { onValueChange(value - 1) },
            modifier = Modifier.size(40.dp)
        ) {
            Text("−", style = MaterialTheme.typography.titleLarge)
        }

        Spacer(Modifier.width(8.dp))

        OutlinedTextField(
            value = text,
            onValueChange = { raw ->
                val filtered = raw.filterIndexed { index, char ->
                    char.isDigit() || (index == 0 && char == '-')
                }
                text = filtered
                filtered.toIntOrNull()?.let(onValueChange)
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.width(80.dp),
            textStyle = MaterialTheme.typography.bodyLarge
        )

        Spacer(Modifier.width(8.dp))

        IconButton(
            onClick = { onValueChange(value + 1) },
            modifier = Modifier.size(40.dp)
        ) {
            Text("+", style = MaterialTheme.typography.titleLarge)
        }
    }
}

private const val MAX_PLAYERS = 15
