package com.vap.scorecounter.ui.setup

import com.vap.scorecounter.data.PlayerProfileEntity

sealed interface GameSetupUiState {
    data object Loading : GameSetupUiState

    data class Content(
        val gameName: String,
        val profiles: List<PlayerProfileEntity>,
        val selectedIds: Set<Long>,
        val initialScore: Int,
        val stepSize: Int,
        val error: String? = null,
        val hasPlayers: Boolean = false
    ) : GameSetupUiState
}
