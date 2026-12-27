package com.vap.scorecounter.ui.setup

import com.vap.scorecounter.data.GamePlayerEntity

sealed interface GameSetupUiState {
    data object Loading : GameSetupUiState

    data class Content(
        val gameName: String,
        val players: List<GamePlayerEntity>,
        val initialScore: Int,
        val stepSize: Int,
        val started: Boolean,
        val error: String? = null
    ) : GameSetupUiState
}
