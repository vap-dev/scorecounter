package com.vap.scorecounter.ui.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vap.scorecounter.data.HistoryRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class HistoryViewModel(
    gameId: Long,
    private val historyRepository: HistoryRepository
) : ViewModel() {

    val uiState: StateFlow<HistoryListUiState> = historyRepository.observeByGame(gameId)
        .map { records ->
            val items = records.map { it.toHistoryRecordUi() }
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
}
