package com.vap.scorecounter.data.backup

import androidx.room.withTransaction
import com.vap.scorecounter.data.AppDatabase
import com.vap.scorecounter.data.GameEntity
import com.vap.scorecounter.data.GamePlayerEntity
import com.vap.scorecounter.data.HistoryEntity
import com.vap.scorecounter.data.HistoryJson
import com.vap.scorecounter.data.HistoryPlayer
import kotlinx.serialization.builtins.ListSerializer

/** Чтение и восстановление резервной копии игр (SPEC, итерация 12). */
class GamesBackupRepository(private val database: AppDatabase) {

    private val historyPlayersSerializer = ListSerializer(HistoryPlayer.serializer())

    suspend fun export(gameId: Long): GamesBackup = database.withTransaction {
        val game = database.gameDao().getById(gameId)
            ?: throw GamesBackupException("Игра не найдена")
        GamesBackup(
            format = GamesBackup.FORMAT,
            version = GamesBackup.VERSION,
            exportedAt = System.currentTimeMillis(),
            games = listOf(backupGame(game))
        )
    }

    private suspend fun backupGame(game: GameEntity): BackupGame {
        val players = database.gamePlayerDao().getAllByGame(game.id)
        val history = database.historyDao().getByGame(game.id)
        return BackupGame(
            id = game.id,
            name = game.name,
            createdAt = game.createdAt,
            lastPlayedAt = game.lastPlayedAt,
            startedAt = game.startedAt,
            initialScore = game.initialScore,
            stepSize = game.stepSize,
            players = players.map { player ->
                BackupPlayer(
                    id = player.id,
                    name = player.name,
                    colorHex = player.colorHex,
                    avatarResId = player.avatarResId,
                    customAvatarUri = player.customAvatarUri,
                    score = player.score,
                    initialScore = player.initialScore,
                    isActive = player.isActive,
                    isDeleted = player.isDeleted
                )
            },
            history = history.map { record ->
                BackupHistory(
                    gameName = record.gameName,
                    finishedAt = record.finishedAt,
                    players = HistoryJson.decodeFromString(
                        historyPlayersSerializer,
                        record.playersJson
                    )
                )
            }
        )
    }

    /** Импорт атомарный: либо все игры восстановлены, либо база не изменена. */
    suspend fun import(backup: GamesBackup): Int {
        GamesBackupCodec.validate(backup)
        return database.withTransaction {
            backup.games.forEach { game ->
                val newGameId = database.gameDao().insert(
                    GameEntity(
                        name = game.name,
                        createdAt = game.createdAt,
                        lastPlayedAt = game.lastPlayedAt,
                        startedAt = game.startedAt,
                        initialScore = game.initialScore,
                        stepSize = game.stepSize
                    )
                )

                val playerIdMap = mutableMapOf<Long, Long>()
                game.players.forEach { player ->
                    val newPlayerId = database.gamePlayerDao().insert(
                        GamePlayerEntity(
                            gameId = newGameId,
                            name = player.name,
                            colorHex = player.colorHex,
                            avatarResId = player.avatarResId,
                            customAvatarUri = player.customAvatarUri,
                            score = player.score,
                            initialScore = player.initialScore,
                            isActive = player.isActive,
                            isDeleted = player.isDeleted
                        )
                    )
                    playerIdMap[player.id] = newPlayerId
                }

                game.history.forEach { record ->
                    val players = record.players.map { snapshotPlayer ->
                        if (snapshotPlayer.playerId == null) {
                            snapshotPlayer
                        } else {
                            val newPlayerId = playerIdMap[snapshotPlayer.playerId]
                                ?: throw GamesBackupException(
                                    "История ссылается на отсутствующего игрока"
                                )
                            snapshotPlayer.copy(playerId = newPlayerId)
                        }
                    }
                    database.historyDao().insert(
                        HistoryEntity(
                            gameId = newGameId,
                            gameName = record.gameName,
                            finishedAt = record.finishedAt,
                            playersJson = HistoryJson.encodeToString(
                                historyPlayersSerializer,
                                players
                            )
                        )
                    )
                }
            }
            backup.games.size
        }
    }
}
