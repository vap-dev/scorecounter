package com.vap.scorecounter.ui.counter

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vap.scorecounter.data.GameEntity
import com.vap.scorecounter.data.GamePlayerRepository
import com.vap.scorecounter.data.GameRepository
import com.vap.scorecounter.data.SettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ScoreCounterViewModel(
    private val gameId: Long,
    private val gameRepository: GameRepository,
    private val gamePlayerRepository: GamePlayerRepository,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    private val game = MutableStateFlow<GameEntity?>(null)
    private val loaded = MutableStateFlow(false)
    private val query = MutableStateFlow("")
    private val error = MutableStateFlow<String?>(null)
    private var finishing = false

    val uiState: StateFlow<ScoreCounterUiState> = combine(
        game,
        loaded,
        gamePlayerRepository.observeActivePlayers(gameId),
        settingsRepository.stepSize,
        combine(query, error) { q, e -> q to e }
    ) { game, loaded, players, settingsStepSize, queryAndError ->
        if (!loaded) return@combine ScoreCounterUiState.Loading

        ScoreCounterUiState.Content(
            gameName = game?.name.orEmpty(),
            players = players,
            stepSize = game?.stepSize ?: settingsStepSize,
            query = queryAndError.first,
            error = if (game == null) "Игра не найдена" else queryAndError.second
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        ScoreCounterUiState.Loading
    )

    init {
        viewModelScope.launch {
            game.value = gameRepository.getGame(gameId)
            loaded.value = true
        }
    }

    fun changeScore(playerId: Long, delta: Int) {
        viewModelScope.launch {
            gamePlayerRepository.changeScore(playerId, delta)
        }
    }

    fun setScore(playerId: Long, score: Int) {
        viewModelScope.launch {
            gamePlayerRepository.setScore(playerId, score)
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

        viewModelScope.launch {
            if (gamePlayerRepository.count(gameId) >= MAX_PLAYERS) {
                error.value = MAX_PLAYERS_ERROR
                return@launch
            }
            // Берём стартовый счёт, сохранённый в этой игре; DataStore —
            // только запасной вариант, если игра ещё не загружена.
            val gameInitialScore = game.value?.initialScore
            val initialScore = gameInitialScore
                ?: settingsRepository.initialScore.first()
            gamePlayerRepository.addPlayer(
                gameId = gameId,
                name = trimmed,
                colorHex = colorHex,
                avatarResId = avatarResId,
                customAvatarUri = customAvatarUri,
                initialScore = initialScore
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

    fun setQuery(value: String) {
        query.value = value
    }

    fun resetScores() {
        viewModelScope.launch {
            gamePlayerRepository.resetAll(gameId)
        }
    }

    fun finishGame(onFinished: () -> Unit) {
        if (finishing) return
        finishing = true
        viewModelScope.launch {
            try {
                gamePlayerRepository.finishSession(gameId)
                onFinished()
            } finally {
                finishing = false
            }
        }
    }

    fun clearError() {
        error.value = null
    }

    private companion object {
        const val MAX_PLAYERS = 15
        const val MAX_PLAYERS_ERROR = "Максимум 15 участников"
    }
}
