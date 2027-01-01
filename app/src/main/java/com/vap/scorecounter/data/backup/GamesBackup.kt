package com.vap.scorecounter.data.backup

import com.vap.scorecounter.data.HistoryPlayer
import kotlinx.serialization.Serializable

/**
 * Формат полной резервной копии игр (SPEC, итерация 12).
 *
 * Идентификаторы внутри файла — только локальные ссылки: при импорте все
 * игры, игроки и записи истории получают новые id в базе.
 */
@Serializable
data class GamesBackup(
    val format: String,
    val version: Int,
    val exportedAt: Long,
    val games: List<BackupGame>
) {
    companion object {
        const val FORMAT = "scorecounter-games"
        const val VERSION = 1
    }
}

@Serializable
data class BackupGame(
    val id: Long,
    val name: String,
    val createdAt: Long,
    val lastPlayedAt: Long,
    val startedAt: Long? = null,
    val initialScore: Int = 0,
    val stepSize: Int? = null,
    val players: List<BackupPlayer>,
    val history: List<BackupHistory>
)

@Serializable
data class BackupPlayer(
    val id: Long,
    val name: String,
    val colorHex: String,
    val avatarResId: Int,
    val customAvatarUri: String? = null,
    val score: Int,
    val initialScore: Int,
    val isActive: Boolean,
    val isDeleted: Boolean
)

@Serializable
data class BackupHistory(
    val gameName: String,
    val finishedAt: Long,
    val players: List<HistoryPlayer>
)

class GamesBackupException(message: String) : Exception(message)
