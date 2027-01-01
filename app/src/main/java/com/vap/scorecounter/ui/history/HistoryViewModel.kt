package com.vap.scorecounter.ui.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vap.scorecounter.data.GamePlayerRepository
import com.vap.scorecounter.data.HistoryImportResult
import com.vap.scorecounter.data.HistoryRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class HistoryViewModel(
    private val gameId: Long,
    private val historyRepository: HistoryRepository,
    gamePlayerRepository: GamePlayerRepository
) : ViewModel() {

    val uiState: StateFlow<HistoryListUiState> = combine(
        historyRepository.observeByGame(gameId),
        gamePlayerRepository.observeAllPlayers(gameId)
    ) { records, players ->
        val playersById = players.associateBy { it.id }
        val items = records.map { it.toHistoryRecordUi(playersById) }
        if (items.isEmpty()) {
            HistoryListUiState.Empty
        } else {
            HistoryListUiState.Content(items)
        }
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HistoryListUiState.Loading)

    fun delete(historyId: Long) {
        viewModelScope.launch {
            historyRepository.delete(historyId)
        }
    }

    suspend fun importCsv(csv: String): HistoryImportResult = withContext(Dispatchers.IO) {
        historyRepository.importCsv(gameId, csv)
    }
}
