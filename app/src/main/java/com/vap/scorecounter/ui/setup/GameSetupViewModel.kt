package com.vap.scorecounter.ui.setup

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vap.scorecounter.data.GameEntity
import com.vap.scorecounter.data.GamePlayerRepository
import com.vap.scorecounter.data.GameRepository
import com.vap.scorecounter.data.SettingsRepository
import com.vap.scorecounter.data.backup.GamesBackupCodec
import com.vap.scorecounter.data.backup.GamesBackupRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class GameSetupViewModel(
    private val gameId: Long,
    private val gameRepository: GameRepository,
    private val gamePlayerRepository: GamePlayerRepository,
    private val settingsRepository: SettingsRepository,
    private val gamesBackupRepository: GamesBackupRepository
) : ViewModel() {

    private data class Inputs(
        val initialScore: Int?,
        val stepSize: Int?,
        val error: String?
    )

    private val game = MutableStateFlow<GameEntity?>(null)
    private val loaded = MutableStateFlow(false)
    private val initialScoreInput = MutableStateFlow<Int?>(null)
    private val stepSizeInput = MutableStateFlow<Int?>(null)
    private val error = MutableStateFlow<String?>(null)
    private var starting = false

    val uiState: StateFlow<GameSetupUiState> = combine(
        game,
        loaded,
        gamePlayerRepository.observePlayers(gameId),
        combine(
            settingsRepository.initialScore,
            settingsRepository.stepSize
        ) { initialScore, stepSize -> initialScore to stepSize },
        combine(
            initialScoreInput,
            stepSizeInput,
            error
        ) { initialScore, stepSize, errorMessage ->
            Inputs(initialScore, stepSize, errorMessage)
        }
    ) { game, loaded, players, settings, inputs ->
        if (!loaded) return@combine GameSetupUiState.Loading

        // У начатой игры показываем её сохранённый стартовый счёт.
        // Для игры, которая уже запускалась (в том числе после завершения) —
        // её сохранённый стартовый счёт, иначе значение из DataStore.
        val savedInitialScore = game
            ?.takeIf { it.startedAt != null || it.lastPlayedAt > 0L }
            ?.initialScore
        GameSetupUiState.Content(
            gameName = game?.name.orEmpty(),
            players = players,
            initialScore = inputs.initialScore ?: savedInitialScore ?: settings.first,
            stepSize = inputs.stepSize ?: game?.stepSize ?: settings.second,
            started = game?.startedAt != null,
            error = if (game == null) "Игра не найдена" else inputs.error
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        GameSetupUiState.Loading
    )

    init {
        viewModelScope.launch {
            game.value = gameRepository.getGame(gameId)
            loaded.value = true
        }
    }

    fun addPlayer(
        name: String,
        colorHex: String,
        avatarResId: Int,
        customAvatarUri: String?,
        onAdded: () -> Unit
    ) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        val content = uiState.value as? GameSetupUiState.Content ?: return

        viewModelScope.launch {
            if (gamePlayerRepository.count(gameId) >= MAX_PLAYERS) {
                error.value = MAX_PLAYERS_ERROR
                return@launch
            }
            gamePlayerRepository.addPlayer(
                gameId = gameId,
                name = trimmed,
                colorHex = colorHex,
                avatarResId = avatarResId,
                customAvatarUri = customAvatarUri,
                initialScore = content.initialScore
            )
            onAdded()
        }
    }

    fun updatePlayer(
        playerId: Long,
        name: String,
        colorHex: String,
        avatarResId: Int,
        customAvatarUri: String?
    ) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            gamePlayerRepository.updatePlayer(
                playerId,
                trimmed,
                colorHex,
                avatarResId,
                customAvatarUri
            )
        }
    }

    fun removePlayer(playerId: Long) {
        viewModelScope.launch {
            gamePlayerRepository.removePlayer(playerId)
        }
    }

    fun setActive(playerId: Long, isActive: Boolean) {
        viewModelScope.launch {
            gamePlayerRepository.setActive(playerId, isActive)
        }
    }

    fun setInitialScore(value: Int) {
        initialScoreInput.value = value
    }

    fun setStepSize(value: Int) {
        stepSizeInput.value = value
    }

    fun clearError() {
        error.value = null
    }

    suspend fun exportBackup(): String = withContext(Dispatchers.IO) {
        GamesBackupCodec.encode(gamesBackupRepository.export(gameId))
    }

    fun start(onStarted: (Long) -> Unit) {
        val content = uiState.value as? GameSetupUiState.Content ?: return
        if (game.value == null) {
            error.value = "Игра не найдена"
            return
        }
        if (content.players.isEmpty()) {
            error.value = "Добавьте хотя бы одного участника"
            return
        }
        if (content.players.none { it.isActive }) {
            error.value = "Включите хотя бы одного участника"
            return
        }
        if (content.players.size > MAX_PLAYERS) {
            error.value = MAX_PLAYERS_ERROR
            return
        }
        if (starting) return

        starting = true
        viewModelScope.launch {
            try {
                if (content.started) {
                    gameRepository.continueSession(gameId, content.initialScore, content.stepSize)
                } else {
                    // «Начать» — новая сессия, поэтому счета сбрасываются
                    // к стартовому значению. При «Продолжить» — нет.
                    gameRepository.startSession(gameId, content.initialScore, content.stepSize)
                }
                // setup остаётся в стеке под счётом, поэтому после старта
                // обновляем локальную копию игры, чтобы при возврате была
                // кнопка «Продолжить» и сохранённый стартовый счёт.
                game.value = gameRepository.getGame(gameId) ?: game.value
                // Шаг привязан к игре: в глобальные настройки его не пишем,
                // иначе он менялся бы и у других игр без своего значения.
                settingsRepository.setInitialScore(content.initialScore)
                onStarted(gameId)
            } finally {
                starting = false
            }
        }
    }

    private companion object {
        const val MAX_PLAYERS = 15
        const val MAX_PLAYERS_ERROR = "Максимум 15 участников"
    }
}
