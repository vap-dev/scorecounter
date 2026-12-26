package com.vap.scorecounter.ui.games

import com.vap.scorecounter.data.GameSummary

sealed interface GameListUiState {
    data object Loading : GameListUiState
    data object Empty : GameListUiState
    data class Content(val games: List<GameSummary>) : GameListUiState
}
