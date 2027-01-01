package com.vap.scorecounter.ui.counter

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vap.scorecounter.data.AvatarRepository
import com.vap.scorecounter.data.GamePlayerEntity
import com.vap.scorecounter.ui.common.PlayerAvatar
import com.vap.scorecounter.ui.common.PlayerEditDialog
import com.vap.scorecounter.ui.common.ScoreInputDialog
import com.vap.scorecounter.ui.theme.contrastingContentColor
import com.vap.scorecounter.ui.theme.toPlayerColor

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScoreCounterScreen(
    viewModel: ScoreCounterViewModel,
    avatarRepository: AvatarRepository,
    onBack: () -> Unit,
    onFinished: () -> Unit,
    onHistory: () -> Unit
) {
    val view = LocalView.current
    LifecycleResumeEffect(view) {
        view.keepScreenOn = true
        onPauseOrDispose { view.keepScreenOn = false }
    }

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var showCreateDialog by remember { mutableStateOf(false) }
    var editingPlayer by remember { mutableStateOf<GamePlayerEntity?>(null) }
    var scoringPlayer by remember { mutableStateOf<GamePlayerEntity?>(null) }
    var showFinishDialog by remember { mutableStateOf(false) }
    val error = (uiState as? ScoreCounterUiState.Content)?.error

    LaunchedEffect(error) {
        if (error != null) {
            if (showCreateDialog) showCreateDialog = false
            snackbarHostState.showSnackbar(error, duration = SnackbarDuration.Short)
            viewModel.clearError()
        }
    }

    Scaffold(
        topBar = {
            val content = uiState as? ScoreCounterUiState.Content
            TopAppBar(
                title = {
                    Text(
                        text = content?.gameName.orEmpty().ifBlank { "Подсчёт очков" },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                    }
                },
                actions = {
                    IconButton(onClick = { showCreateDialog = true }) {
                        Icon(Icons.Default.Add, contentDescription = "Добавить участника")
                    }
                    IconButton(onClick = viewModel::resetScores) {
                        Icon(Icons.Default.Refresh, contentDescription = "Сбросить счётчики")
                    }
                    IconButton(onClick = onHistory) {
                        Text(
                            text = "🕘",
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.semantics {
                                contentDescription = "История"
                            }
                        )
                    }
                    IconButton(onClick = { showFinishDialog = true }) {
                        Text(
                            text = "🏁",
                            style = MaterialTheme.typography.titleLarge
                        )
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
                ScoreCounterUiState.Loading -> Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }

                is ScoreCounterUiState.Content -> ScoreCounterContent(
                    state = state,
                    modifier = Modifier.padding(padding),
                    onIncrease = { viewModel.changeScore(it.id, state.stepSize) },
                    onDecrease = { viewModel.changeScore(it.id, -state.stepSize) },
                    onEditPlayer = { editingPlayer = it },
                    onScoreClick = { scoringPlayer = it },
                    onQueryChange = viewModel::setQuery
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

    scoringPlayer?.let { player ->
        ScoreInputDialog(
            currentScore = player.score,
            stepSize = (uiState as? ScoreCounterUiState.Content)?.stepSize ?: 1,
            onDismiss = { scoringPlayer = null },
            onSave = { score ->
                viewModel.setScore(player.id, score)
                scoringPlayer = null
            }
        )
    }

    if (showFinishDialog) {
        AlertDialog(
            onDismissRequest = { showFinishDialog = false },
            title = { Text("Завершить игру?") },
            text = { Text("Текущие очки сохранятся в историю.") },
            confirmButton = {
                TextButton(onClick = {
                    showFinishDialog = false
                    viewModel.finishGame(onFinished)
                }) {
                    Text("Завершить")
                }
            },
            dismissButton = {
                TextButton(onClick = { showFinishDialog = false }) {
                    Text("Отмена")
                }
            }
        )
    }
}

@Composable
private fun ScoreCounterContent(
    state: ScoreCounterUiState.Content,
    modifier: Modifier,
    onIncrease: (GamePlayerEntity) -> Unit,
    onDecrease: (GamePlayerEntity) -> Unit,
    onEditPlayer: (GamePlayerEntity) -> Unit,
    onScoreClick: (GamePlayerEntity) -> Unit,
    onQueryChange: (String) -> Unit
) {
    // Изменившиеся карточки/строки пересоздаются по ключу: на целевом
    // устройстве переиспользованный Text после смены данных иногда
    // отрисовывается цветом темы вместо явно переданного цвета.
    when {
        state.players.isEmpty() -> Box(
            modifier = modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Нет активных участников. Включите игрока в настройке игры.",
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        state.players.size == 1 -> {
            val player = state.players.first()
            key(
                player.id,
                player.score,
                player.name,
                player.colorHex,
                player.avatarResId,
                player.customAvatarUri
            ) {
                PlayerCounterCard(
                    player = player,
                    modifier = modifier
                        .fillMaxSize()
                        .padding(12.dp),
                    scoreFontSize = 112.sp,
                    sideButtonWidth = 80.dp,
                    sideButtonHeight = 72.dp,
                    sideButtonFontSize = 42.sp,
                    showSideButtons = false,
                    showBottomButtons = true,
                    bottomButtonHeight = 208.dp,
                    bottomButtonFontSize = 96.sp,
                    onIncrease = { onIncrease(player) },
                    onDecrease = { onDecrease(player) },
                    onEdit = { onEditPlayer(player) },
                    onScoreClick = { onScoreClick(player) }
                )
            }
        }

        state.players.size == 2 -> Column(
            modifier = modifier
                .fillMaxSize()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            state.players.forEach { player ->
                key(
                    player.id,
                    player.score,
                    player.name,
                    player.colorHex,
                    player.avatarResId,
                    player.customAvatarUri
                ) {
                    PlayerCounterCard(
                        player = player,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        scoreFontSize = 72.sp,
                        sideButtonWidth = 80.dp,
                        sideButtonHeight = 72.dp,
                        sideButtonFontSize = 42.sp,
                        showSideButtons = true,
                        showBottomButtons = false,
                        onIncrease = { onIncrease(player) },
                        onDecrease = { onDecrease(player) },
                        onEdit = { onEditPlayer(player) },
                        onScoreClick = { onScoreClick(player) }
                    )
                }
            }
        }

        else -> PlayersListCounter(
            state = state,
            modifier = modifier,
            onIncrease = onIncrease,
            onDecrease = onDecrease,
            onEditPlayer = onEditPlayer,
            onScoreClick = onScoreClick,
            onQueryChange = onQueryChange
        )
    }
}

@Composable
private fun PlayerCounterCard(
    player: GamePlayerEntity,
    modifier: Modifier,
    scoreFontSize: TextUnit,
    sideButtonWidth: Dp,
    sideButtonHeight: Dp,
    sideButtonFontSize: TextUnit,
    showSideButtons: Boolean,
    showBottomButtons: Boolean,
    bottomButtonHeight: Dp = 104.dp,
    bottomButtonFontSize: TextUnit = 64.sp,
    onIncrease: () -> Unit,
    onDecrease: () -> Unit,
    onEdit: () -> Unit,
    onScoreClick: () -> Unit
) {
    val background = player.colorHex.toPlayerColor()
    val contentColor = contrastingContentColor(background)
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = background,
            contentColor = contentColor
        )
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            PlayerHeader(
                player = player,
                onEdit = onEdit
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (showSideButtons) {
                    ScoreActionButton(
                        symbol = "−",
                        contentColor = contentColor,
                        width = sideButtonWidth,
                        height = sideButtonHeight,
                        fontSize = sideButtonFontSize,
                        onClick = onDecrease
                    )
                }
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    ScoreValue(
                        score = player.score,
                        fontSize = scoreFontSize,
                        onClick = onScoreClick
                    )
                }
                if (showSideButtons) {
                    ScoreActionButton(
                        symbol = "+",
                        contentColor = contentColor,
                        width = sideButtonWidth,
                        height = sideButtonHeight,
                        fontSize = sideButtonFontSize,
                        onClick = onIncrease
                    )
                }
            }

            if (showBottomButtons) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(28.dp)
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        ScoreActionButton(
                            symbol = "−",
                            contentColor = contentColor,
                            height = bottomButtonHeight,
                            fontSize = bottomButtonFontSize,
                            onClick = onDecrease
                        )
                    }
                    Box(modifier = Modifier.weight(1f)) {
                        ScoreActionButton(
                            symbol = "+",
                            contentColor = contentColor,
                            height = bottomButtonHeight,
                            fontSize = bottomButtonFontSize,
                            onClick = onIncrease
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerHeader(
    player: GamePlayerEntity,
    onEdit: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color.White.copy(alpha = 0.14f))
            .clickable(onClick = onEdit)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PlayerAvatar(
            name = player.name,
            colorHex = player.colorHex,
            customAvatarUri = player.customAvatarUri,
            size = 42.dp
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = player.name,
            style = MaterialTheme.typography.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun PlayersListCounter(
    state: ScoreCounterUiState.Content,
    modifier: Modifier,
    onIncrease: (GamePlayerEntity) -> Unit,
    onDecrease: (GamePlayerEntity) -> Unit,
    onEditPlayer: (GamePlayerEntity) -> Unit,
    onScoreClick: (GamePlayerEntity) -> Unit,
    onQueryChange: (String) -> Unit
) {
    val filteredPlayers = state.players.filter {
        it.name.contains(state.query, ignoreCase = true)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp)
    ) {
        OutlinedTextField(
            value = state.query,
            onValueChange = onQueryChange,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            placeholder = { Text("Search players…") },
            leadingIcon = {
                Icon(Icons.Default.Search, contentDescription = null)
            },
            singleLine = true
        )

        if (filteredPlayers.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Никого не найдено",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filteredPlayers, key = { it.id }) { player ->
                    key(
                        player.id,
                        player.score,
                        player.name,
                        player.colorHex,
                        player.avatarResId,
                        player.customAvatarUri
                    ) {
                        PlayerListRow(
                            player = player,
                            onIncrease = { onIncrease(player) },
                            onDecrease = { onDecrease(player) },
                            onEdit = { onEditPlayer(player) },
                            onScoreClick = { onScoreClick(player) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerListRow(
    player: GamePlayerEntity,
    onIncrease: () -> Unit,
    onDecrease: () -> Unit,
    onEdit: () -> Unit,
    onScoreClick: () -> Unit
) {
    val background = player.colorHex.toPlayerColor()
    val contentColor = contrastingContentColor(background)
    // На целевом устройстве после пересоздания строки Text может взять
    // цвет темы вместо явно переданного. LocalContentColor задаёт
    // правильный цвет как минимум для этого пути.
    CompositionLocalProvider(LocalContentColor provides contentColor) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(background)
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onEdit)
                    .padding(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PlayerAvatar(
                    name = player.name,
                    colorHex = player.colorHex,
                    customAvatarUri = player.customAvatarUri,
                    size = 40.dp
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = player.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            ScoreActionButton(
                symbol = "−",
                contentColor = contentColor,
                width = 56.dp,
                height = 48.dp,
                fontSize = 30.sp,
                onClick = onDecrease
            )

            Box(
                modifier = Modifier
                    .width(72.dp)
                    .height(48.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onScoreClick),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = player.score.toString(),
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }

            ScoreActionButton(
                symbol = "+",
                contentColor = contentColor,
                width = 56.dp,
                height = 48.dp,
                fontSize = 30.sp,
                onClick = onIncrease
            )
        }
    }
}

@Composable
private fun ScoreActionButton(
    symbol: String,
    contentColor: Color,
    width: Dp? = null,
    height: Dp,
    fontSize: TextUnit,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .then(if (width != null) Modifier.width(width) else Modifier.fillMaxWidth())
            .height(height)
            .clip(RoundedCornerShape(18.dp))
            .background(contentColor.copy(alpha = 0.12f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = symbol,
            fontSize = fontSize,
            fontWeight = FontWeight.Light
        )
    }
}

@Composable
private fun ScoreValue(
    score: Int,
    fontSize: TextUnit,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = score.toString(),
            fontSize = fontSize,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}
