package com.vap.scorecounter.ui.setup

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vap.scorecounter.data.GameEntity
import com.vap.scorecounter.data.GamePlayerRepository
import com.vap.scorecounter.data.GameRepository
import com.vap.scorecounter.data.ProfileRepository
import com.vap.scorecounter.data.SettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class GameSetupViewModel(
    private val gameId: Long,
    private val gameRepository: GameRepository,
    private val profileRepository: ProfileRepository,
    private val gamePlayerRepository: GamePlayerRepository,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    private data class Inputs(
        val selectedIds: Set<Long>?,
        val initialScore: Int?,
        val stepSize: Int?,
        val error: String?
    )

    private val game = MutableStateFlow<GameEntity?>(null)
    private val loaded = MutableStateFlow(false)
    private val selectedIds = MutableStateFlow<Set<Long>?>(null)
    private val initialScoreInput = MutableStateFlow<Int?>(null)
    private val stepSizeInput = MutableStateFlow<Int?>(null)
    private val error = MutableStateFlow<String?>(null)
    private var starting = false

    val uiState: StateFlow<GameSetupUiState> = combine(
        game,
        loaded,
        combine(
            profileRepository.observeProfiles(),
            gamePlayerRepository.observePlayers(gameId)
        ) { profiles, players -> profiles to players },
        combine(
            settingsRepository.initialScore,
            settingsRepository.stepSize
        ) { initialScore, stepSize -> initialScore to stepSize },
        combine(
            selectedIds,
            initialScoreInput,
            stepSizeInput,
            error
        ) { selected, initialScore, stepSize, errorMessage ->
            Inputs(selected, initialScore, stepSize, errorMessage)
        }
    ) { game, loaded, profilesAndPlayers, settings, inputs ->
        if (!loaded) return@combine GameSetupUiState.Loading

        val (profiles, players) = profilesAndPlayers
        val existingIds = players.mapNotNull { it.profileId }.toSet()
        GameSetupUiState.Content(
            gameName = game?.name.orEmpty(),
            profiles = profiles,
            selectedIds = inputs.selectedIds ?: existingIds,
            initialScore = inputs.initialScore ?: settings.first,
            stepSize = inputs.stepSize ?: settings.second,
            error = if (game == null) "Игра не найдена" else inputs.error,
            hasPlayers = players.isNotEmpty()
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

    fun toggleProfile(profileId: Long) {
        val content = uiState.value as? GameSetupUiState.Content ?: return

        if (profileId in content.selectedIds) {
            selectedIds.value = content.selectedIds - profileId
            error.value = null
        } else if (content.selectedIds.size >= MAX_PLAYERS) {
            error.value = MAX_PLAYERS_ERROR
        } else {
            selectedIds.value = content.selectedIds + profileId
            error.value = null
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

    fun createProfile(name: String, colorHex: String, avatarResId: Int) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        val content = uiState.value as? GameSetupUiState.Content ?: return
        if (content.selectedIds.size >= MAX_PLAYERS) {
            error.value = MAX_PLAYERS_ERROR
            return
        }

        viewModelScope.launch {
            val id = profileRepository.createProfile(trimmed, colorHex, avatarResId)
            val current = (uiState.value as? GameSetupUiState.Content)?.selectedIds ?: emptySet()
            if (current.size < MAX_PLAYERS) {
                selectedIds.value = current + id
            }
        }
    }

    fun start(onStarted: (Long) -> Unit) {
        val content = uiState.value as? GameSetupUiState.Content ?: return
        if (game.value == null) {
            error.value = "Игра не найдена"
            return
        }
        if (starting) return

        val chosen = content.profiles.filter { it.id in content.selectedIds }
        if (chosen.isEmpty()) {
            error.value = "Выберите хотя бы одного участника"
            return
        }
        if (chosen.size > MAX_PLAYERS) {
            error.value = MAX_PLAYERS_ERROR
            return
        }

        starting = true
        viewModelScope.launch {
            try {
                // Для новой игры просто добавляем выбранных, для уже начатой —
                // приводим состав game_players к выбранным профилям (добавляем новых
                // и убираем отключённых).
                gamePlayerRepository.syncPlayers(gameId, chosen, content.initialScore)
                settingsRepository.setStepSize(content.stepSize)
                gameRepository.touchLastPlayed(gameId)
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
