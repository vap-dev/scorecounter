package com.vap.scorecounter.ui.counter

import com.vap.scorecounter.data.GamePlayerEntity

sealed interface ScoreCounterUiState {
    data object Loading : ScoreCounterUiState

    data class Content(
        val gameName: String,
        val players: List<GamePlayerEntity>,
        val stepSize: Int,
        val query: String = "",
        val error: String? = null
    ) : ScoreCounterUiState
}
