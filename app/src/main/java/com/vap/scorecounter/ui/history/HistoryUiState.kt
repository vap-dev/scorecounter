package com.vap.scorecounter.ui.history

import com.vap.scorecounter.R
import com.vap.scorecounter.data.GamePlayerEntity
import com.vap.scorecounter.data.HistoryEntity
import com.vap.scorecounter.data.HistoryJson
import com.vap.scorecounter.data.HistoryPlayer
import com.vap.scorecounter.ui.theme.DefaultPlayerHex
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.decodeFromString

data class HistoryPlayerUi(
    val name: String,
    val colorHex: String,
    val avatarResId: Int,
    val customAvatarUri: String?,
    val score: Int
)

data class HistoryRecordUi(
    val id: Long,
    val gameName: String,
    val finishedAt: Long,
    val players: List<HistoryPlayerUi>
)

sealed interface HistoryListUiState {
    data object Loading : HistoryListUiState
    data object Empty : HistoryListUiState
    data class Content(val records: List<HistoryRecordUi>) : HistoryListUiState
}

sealed interface HistoryDetailUiState {
    data object Loading : HistoryDetailUiState
    data object NotFound : HistoryDetailUiState
    data class Content(val record: HistoryRecordUi) : HistoryDetailUiState
}

fun HistoryEntity.toHistoryRecordUi(
    currentPlayers: Map<Long, GamePlayerEntity> = emptyMap()
): HistoryRecordUi {
    val players = runCatching {
        HistoryJson.decodeFromString(
            ListSerializer(HistoryPlayer.serializer()),
            playersJson
        )
    }.getOrDefault(emptyList())

    return HistoryRecordUi(
        id = id,
        gameName = gameName,
        finishedAt = finishedAt,
        players = players.map {
            val current = it.playerId?.let(currentPlayers::get)
            HistoryPlayerUi(
                name = current?.name ?: it.name.ifBlank { "Игрок" },
                colorHex = current?.colorHex ?: it.colorHex.ifBlank { DefaultPlayerHex },
                avatarResId = current?.avatarResId ?: it.avatarResId.takeIf { id -> id != 0 }
                    ?: R.drawable.avatar_1,
                customAvatarUri = current?.customAvatarUri,
                score = it.score
            )
        }
    )
}
