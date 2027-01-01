package com.vap.scorecounter.ui.games

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vap.scorecounter.BuildConfig
import com.vap.scorecounter.R
import com.vap.scorecounter.data.GameSummary
import com.vap.scorecounter.data.backup.GamesBackupException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val SwipeRevealWidth = 80.dp
private val SwipeButtonWidth = 72.dp
private val GameCardShape = RoundedCornerShape(12.dp)
private val DeleteBackground = Color(0xFFF2546B)
private val HistoryBackground = Color(0xFF3B82F6)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GameListScreen(
    viewModel: GameListViewModel,
    onGameClick: (Long) -> Unit,
    onHistoryClick: (Long) -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showCreateDialog by remember { mutableStateOf(false) }
    var showInfoDialog by remember { mutableStateOf(false) }
    var gameName by remember { mutableStateOf("") }
    var pendingDelete by remember { mutableStateOf<GameSummary?>(null) }
    var openGameId by remember { mutableStateOf<Long?>(null) }
    var backupBusy by remember { mutableStateOf(false) }
    val hasGames = (uiState as? GameListUiState.Content)?.games?.isNotEmpty() == true

    val openBackup = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            backupBusy = true
            try {
                val json = GamesBackupFile.read(context, uri)
                val count = viewModel.importBackup(json)
                val message = if (count == 0) {
                    "В файле нет игр"
                } else {
                    "Импортировано игр: $count"
                }
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            } catch (exception: GamesBackupException) {
                Toast.makeText(
                    context,
                    exception.message ?: "Некорректный файл",
                    Toast.LENGTH_LONG
                ).show()
            } catch (_: Exception) {
                Toast.makeText(
                    context,
                    "Не удалось импортировать игры",
                    Toast.LENGTH_LONG
                ).show()
            } finally {
                backupBusy = false
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Игры") },
                actions = {
                    TextButton(
                        onClick = {
                            openBackup.launch(
                                arrayOf(
                                    "application/json",
                                    "text/plain",
                                    "application/octet-stream",
                                    "*/*"
                                )
                            )
                        },
                        enabled = !backupBusy
                    ) {
                        Text("Импорт")
                    }
                    TextButton(
                        onClick = {
                            scope.launch {
                                backupBusy = true
                                try {
                                    val json = viewModel.exportBackup()
                                    val file = GamesBackupFile.write(context, json)
                                    GamesBackupFile.share(context, file)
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
                        enabled = hasGames && !backupBusy
                    ) {
                        Text("Экспорт")
                    }
                    IconButton(onClick = { showInfoDialog = true }) {
                        Icon(Icons.Default.Info, contentDescription = "О приложении")
                    }
                }
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = { showCreateDialog = true }) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Новая игра")
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when (val state = uiState) {
                GameListUiState.Loading -> {}
                GameListUiState.Empty -> EmptyState(onCreateClick = { showCreateDialog = true })
                is GameListUiState.Content -> GameList(
                    games = state.games,
                    openGameId = openGameId,
                    onOpenGame = { openGameId = it },
                    onCloseGame = { gameId ->
                        if (openGameId == gameId) openGameId = null
                    },
                    onGameClick = { gameId ->
                        // Если кнопка удаления открыта у другой карточки,
                        // тап только закрывает её и не открывает игру.
                        if (openGameId != null) {
                            openGameId = null
                        } else {
                            onGameClick(gameId)
                        }
                    },
                    onHistoryClick = { gameId ->
                        openGameId = null
                        onHistoryClick(gameId)
                    },
                    onDeleteRequest = { pendingDelete = it }
                )
            }
        }
    }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = {
                showCreateDialog = false
                gameName = ""
            },
            title = { Text("Новая игра") },
            text = {
                OutlinedTextField(
                    value = gameName,
                    onValueChange = { gameName = it },
                    label = { Text("Название игры") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        // Пустое поле — клавиатура в верхнем регистре.
                        capitalization = if (gameName.isEmpty()) {
                            KeyboardCapitalization.Characters
                        } else {
                            KeyboardCapitalization.None
                        }
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.createGame(gameName) { id ->
                            showCreateDialog = false
                            gameName = ""
                            onGameClick(id)
                        }
                    }
                ) { Text("Создать") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showCreateDialog = false
                    gameName = ""
                }) { Text("Отмена") }
            }
        )
    }

    pendingDelete?.let { game ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Удалить игру?") },
            text = {
                Text(
                    "Игра «${game.name}» и вся её история будут удалены. " +
                        "Это действие нельзя отменить."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDelete = null
                        viewModel.deleteGame(game.id)
                    }
                ) {
                    Text("Удалить", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text("Отмена")
                }
            }
        )
    }

    if (showInfoDialog) {
        AlertDialog(
            onDismissRequest = { showInfoDialog = false },
            title = { Text("О приложении") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    InfoRow(label = "Приложение", value = stringResource(R.string.app_name))
                    InfoRow(label = "Разработчик", value = BuildConfig.DEVELOPER_NAME)
                    InfoRow(label = "Версия", value = BuildConfig.VERSION_NAME)
                    InfoRow(label = "Время сборки", value = formatBuildTime(BuildConfig.BUILD_TIME))
                }
            },
            confirmButton = {
                TextButton(onClick = { showInfoDialog = false }) {
                    Text("Закрыть")
                }
            }
        )
    }
}

@Composable
private fun EmptyState(onCreateClick: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text("Пока нет ни одной игры")
        Button(onClick = onCreateClick, modifier = Modifier.padding(top = 16.dp)) {
            Text("Создать игру")
        }
    }
}

@Composable
private fun GameList(
    games: List<GameSummary>,
    openGameId: Long?,
    onOpenGame: (Long) -> Unit,
    onCloseGame: (Long) -> Unit,
    onGameClick: (Long) -> Unit,
    onHistoryClick: (Long) -> Unit,
    onDeleteRequest: (GameSummary) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(games, key = { it.id }) { game ->
            SwipeRevealGameCard(
                game = game,
                isOpen = openGameId == game.id,
                onOpen = { onOpenGame(game.id) },
                onClose = { onCloseGame(game.id) },
                onGameClick = { onGameClick(game.id) },
                onHistoryClick = { onHistoryClick(game.id) },
                onDeleteRequest = { onDeleteRequest(game) }
            )
        }
    }
}

@Composable
private fun SwipeRevealGameCard(
    game: GameSummary,
    isOpen: Boolean,
    onOpen: () -> Unit,
    onClose: () -> Unit,
    onGameClick: () -> Unit,
    onHistoryClick: () -> Unit,
    onDeleteRequest: () -> Unit
) {
    val revealPx = with(LocalDensity.current) { SwipeRevealWidth.toPx() }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    var offsetX by remember { mutableFloatStateOf(0f) }
    var animationJob by remember { mutableStateOf<Job?>(null) }
    var suppressClick by remember { mutableStateOf(false) }
    var suppressClickJob by remember { mutableStateOf<Job?>(null) }

    val currentOnOpen by rememberUpdatedState(onOpen)
    val currentOnClose by rememberUpdatedState(onClose)
    val currentOnGameClick by rememberUpdatedState(onGameClick)
    val currentOnHistoryClick by rememberUpdatedState(onHistoryClick)
    val currentOnDeleteRequest by rememberUpdatedState(onDeleteRequest)

    fun animateOffsetTo(target: Float) {
        animationJob?.cancel()
        animationJob = scope.launch {
            animate(
                initialValue = offsetX,
                targetValue = target,
                animationSpec = tween(durationMillis = 180)
            ) { value, _ ->
                offsetX = value
            }
        }
    }

    fun settle() {
        val target = when {
            offsetX <= -revealPx / 2f -> -revealPx
            offsetX >= revealPx / 2f -> revealPx
            else -> 0f
        }
        animateOffsetTo(target)
        if (target == 0f) currentOnClose() else currentOnOpen()
    }

    fun suppressClickAfterLongPress() {
        suppressClickJob?.cancel()
        suppressClickJob = scope.launch {
            delay(250)
            suppressClick = false
        }
    }

    LaunchedEffect(isOpen) {
        if (!isOpen && offsetX != 0f) {
            animateOffsetTo(0f)
        }
    }

    Box(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .matchParentSize(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(SwipeButtonWidth)
                    .clip(GameCardShape)
                    .background(HistoryBackground)
                    .clickable(
                        role = Role.Button,
                        onClickLabel = "Открыть историю"
                    ) {
                        animateOffsetTo(0f)
                        currentOnClose()
                        currentOnHistoryClick()
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "🕘",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.semantics {
                        contentDescription = "История"
                    }
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(SwipeButtonWidth)
                    .clip(GameCardShape)
                    .background(DeleteBackground)
                    .clickable(
                        role = Role.Button,
                        onClickLabel = "Удалить игру"
                    ) { currentOnDeleteRequest() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = null,
                    tint = Color.White
                )
            }
        }

        Card(
            shape = GameCardShape,
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { translationX = offsetX }
                .pointerInput(game.id, revealPx) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = {
                            suppressClickJob?.cancel()
                            suppressClick = true
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        },
                        onDragEnd = {
                            settle()
                            suppressClickAfterLongPress()
                        },
                        onDragCancel = {
                            settle()
                            suppressClickAfterLongPress()
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            animationJob?.cancel()
                            offsetX = (offsetX + dragAmount.x)
                                .coerceIn(-revealPx, revealPx)
                            if (offsetX != 0f) currentOnOpen()
                        }
                    )
                }
                .clickable(
                    role = Role.Button,
                    onClickLabel = "Открыть игру"
                ) {
                    if (suppressClick) {
                        suppressClick = false
                        suppressClickJob?.cancel()
                    } else if (isOpen || offsetX != 0f) {
                        animateOffsetTo(0f)
                        currentOnClose()
                    } else {
                        currentOnGameClick()
                    }
                }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(game.name, style = MaterialTheme.typography.titleMedium)
                    Text(
                        formatLastPlayed(game.lastPlayedAt),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    if (game.playerCount == 0) "Игроков нет"
                    else "Игроков: ${game.playerCount}",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}

private fun formatLastPlayed(timestamp: Long): String =
    if (timestamp == 0L) "Ещё не играли"
    else SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(timestamp))

@Composable
private fun InfoRow(label: String, value: String) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyLarge
        )
    }
}

private fun formatBuildTime(timestamp: Long): String =
    SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(timestamp))
