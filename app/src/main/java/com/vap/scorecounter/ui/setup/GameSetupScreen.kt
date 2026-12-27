package com.vap.scorecounter.ui.setup

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vap.scorecounter.data.PlayerProfileEntity
import com.vap.scorecounter.ui.common.PlayerAvatar
import com.vap.scorecounter.ui.theme.AvatarResIds
import com.vap.scorecounter.ui.theme.DefaultPlayerHex
import com.vap.scorecounter.ui.theme.PlayerColors
import com.vap.scorecounter.ui.theme.contrastingContentColor

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GameSetupScreen(
    viewModel: GameSetupViewModel,
    onBack: () -> Unit,
    onStarted: (Long) -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var showCreateDialog by remember { mutableStateOf(false) }
    val error = (uiState as? GameSetupUiState.Content)?.error

    LaunchedEffect(error) {
        if (error != null) {
            snackbarHostState.showSnackbar(error, duration = SnackbarDuration.Short)
            viewModel.clearError()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    val name = (uiState as? GameSetupUiState.Content)?.gameName.orEmpty()
                    Text(name.ifBlank { "Настройка игры" })
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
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
                onToggleProfile = viewModel::toggleProfile,
                onAddProfile = { showCreateDialog = true },
                onInitialScoreChange = viewModel::setInitialScore,
                onStepSizeChange = viewModel::setStepSize,
                onStart = { viewModel.start(onStarted) }
            )
        }
    }

    if (showCreateDialog) {
        CreateProfileDialog(
            onDismiss = { showCreateDialog = false },
            onCreate = { name, colorHex, avatarResId ->
                viewModel.createProfile(name, colorHex, avatarResId)
                showCreateDialog = false
            }
        )
    }
}

@Composable
private fun GameSetupContent(
    state: GameSetupUiState.Content,
    modifier: Modifier,
    onToggleProfile: (Long) -> Unit,
    onAddProfile: () -> Unit,
    onInitialScoreChange: (Int) -> Unit,
    onStepSizeChange: (Int) -> Unit,
    onStart: () -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        // Заголовок с количеством выбранных участников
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
                text = "Выбрано: ${state.selectedIds.size} из $MAX_PLAYERS",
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
            if (state.profiles.isEmpty()) {
                item {
                    Text(
                        text = "Профилей пока нет. Добавьте первого участника.",
                        modifier = Modifier.padding(vertical = 16.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            items(state.profiles, key = { it.id }) { profile ->
                ProfileRow(
                    profile = profile,
                    selected = profile.id in state.selectedIds,
                    onToggle = { onToggleProfile(profile.id) }
                )
            }
        }

        // Кнопка добавления всегда видна
        OutlinedButton(
            onClick = onAddProfile,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                imageVector = Icons.Default.Person,
                contentDescription = null
            )
            Spacer(Modifier.width(8.dp))
            Text("Добавить нового участника")
            Spacer(Modifier.width(4.dp))
            Icon(
                imageVector = Icons.Default.Add,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
        }

        Spacer(Modifier.height(12.dp))

        // Поле "Стартовый счёт": надпись, −, поле, +
        NumberRow(
            label = "Стартовый счёт",
            value = state.initialScore,
            onValueChange = onInitialScoreChange
        )

        Spacer(Modifier.height(8.dp))

        // Поле "Шаг изменения": надпись, −, поле, +
        NumberRow(
            label = "Шаг изменения",
            value = state.stepSize,
            onValueChange = onStepSizeChange
        )

        Spacer(Modifier.height(12.dp))

        Button(
            onClick = onStart,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
        ) {
            Text(if (state.hasPlayers) "Продолжить" else "Начать")
        }
    }
}

@Composable
private fun ProfileRow(
    profile: PlayerProfileEntity,
    selected: Boolean,
    onToggle: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp)),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .toggleable(
                    value = selected,
                    role = Role.Switch,
                    onValueChange = { onToggle() }
                )
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PlayerAvatar(
                avatarResId = profile.avatarResId,
                colorHex = profile.colorHex,
                size = 40.dp
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = profile.name,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f)
            )
            // Переключение обрабатывает вся строка, чтобы тап по имени тоже работал.
            Switch(
                checked = selected,
                onCheckedChange = null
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
        // Надпись слева
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f)
        )

        // Кнопка "−"
        IconButton(
            onClick = { onValueChange(value - 1) },
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Text("−", style = MaterialTheme.typography.titleLarge)
        }

        Spacer(Modifier.width(8.dp))

        // Поле ввода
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

        // Кнопка "+"
        IconButton(
            onClick = { onValueChange(value + 1) },
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Text("+", style = MaterialTheme.typography.titleLarge)
        }
    }
}

@Composable
private fun CreateProfileDialog(
    onDismiss: () -> Unit,
    onCreate: (name: String, colorHex: String, avatarResId: Int) -> Unit
) {
    var name by rememberSaveable { mutableStateOf("") }
    var colorHex by rememberSaveable { mutableStateOf(DefaultPlayerHex) }
    var avatarResId by rememberSaveable { mutableStateOf(AvatarResIds.first()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Новый участник") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Имя") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Цвет", style = MaterialTheme.typography.titleSmall)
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
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AvatarResIds.forEach { resId ->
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
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onCreate(name, colorHex, avatarResId) },
                enabled = name.isNotBlank()
            ) {
                Text("Создать")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Отмена")
            }
        }
    )
}

private const val MAX_PLAYERS = 15