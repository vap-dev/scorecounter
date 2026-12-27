package com.vap.scorecounter.ui.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vap.scorecounter.data.HistoryRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class HistoryDetailViewModel(
    private val historyId: Long,
    private val historyRepository: HistoryRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow<HistoryDetailUiState>(HistoryDetailUiState.Loading)
    val uiState: StateFlow<HistoryDetailUiState> = _uiState.asStateFlow()

    private var deleting = false

    init {
        viewModelScope.launch {
            val record = historyRepository.get(historyId)
            _uiState.value = if (record == null) {
                HistoryDetailUiState.NotFound
            } else {
                HistoryDetailUiState.Content(record.toHistoryRecordUi())
            }
        }
    }

    fun delete(onDeleted: () -> Unit) {
        if (deleting) return
        deleting = true
        viewModelScope.launch {
            try {
                historyRepository.delete(historyId)
                onDeleted()
            } finally {
                deleting = false
            }
        }
    }
}
