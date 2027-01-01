package com.vap.scorecounter.ui.games

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vap.scorecounter.data.GameRepository
import com.vap.scorecounter.data.backup.GamesBackupCodec
import com.vap.scorecounter.data.backup.GamesBackupRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class GameListViewModel(
    private val gameRepository: GameRepository,
    private val gamesBackupRepository: GamesBackupRepository
) : ViewModel() {
    val uiState: StateFlow<GameListUiState> = gameRepository.observeSummaries()
        .map { games ->
            if (games.isEmpty()) GameListUiState.Empty else GameListUiState.Content(games)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GameListUiState.Loading)

    fun createGame(name: String, onCreated: (Long) -> Unit) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            onCreated(gameRepository.createGame(trimmed))
        }
    }

    fun deleteGame(gameId: Long) {
        viewModelScope.launch {
            gameRepository.deleteGame(gameId)
        }
    }

    suspend fun exportBackup(): String = withContext(Dispatchers.IO) {
        GamesBackupCodec.encode(gamesBackupRepository.export())
    }

    suspend fun importBackup(json: String): Int = withContext(Dispatchers.IO) {
        gamesBackupRepository.import(GamesBackupCodec.decode(json))
    }
}
