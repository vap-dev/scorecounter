package com.vap.scorecounter.data

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.builtins.ListSerializer

/** Игроки внутри игры и сброс с фиксацией истории (SPEC 3.3). */
class GamePlayerRepository(
    private val database: AppDatabase,
    private val gamePlayerDao: GamePlayerDao,
    private val historyDao: HistoryDao,
    private val gameDao: GameDao
) {

    fun observePlayers(gameId: Long): Flow<List<GamePlayerEntity>> = gamePlayerDao.observeByGame(gameId)

    fun observeActivePlayers(gameId: Long): Flow<List<GamePlayerEntity>> =
        gamePlayerDao.observeActiveByGame(gameId)

    /** Для истории: включая мягко удалённых игроков. */
    fun observeAllPlayers(gameId: Long): Flow<List<GamePlayerEntity>> =
        gamePlayerDao.observeAllByGame(gameId)

    suspend fun addPlayer(
        gameId: Long,
        name: String,
        colorHex: String,
        avatarResId: Int,
        customAvatarUri: String?,
        initialScore: Int
    ): Long =
        gamePlayerDao.insert(
            GamePlayerEntity(
                gameId = gameId,
                name = name,
                colorHex = colorHex,
                avatarResId = avatarResId,
                customAvatarUri = customAvatarUri,
                score = initialScore,
                initialScore = initialScore
            )
        )

    suspend fun changeScore(playerId: Long, delta: Int) {
        gamePlayerDao.addScore(playerId, delta)
    }

    suspend fun setScore(playerId: Long, score: Int) = gamePlayerDao.updateScore(playerId, score)

    suspend fun updatePlayer(
        playerId: Long,
        name: String,
        colorHex: String,
        avatarResId: Int,
        customAvatarUri: String?
    ) = gamePlayerDao.updatePlayer(
        playerId,
        name,
        colorHex,
        avatarResId,
        customAvatarUri
    )

    suspend fun setActive(playerId: Long, isActive: Boolean) =
        gamePlayerDao.updateActive(playerId, isActive)

    suspend fun removePlayer(playerId: Long) = gamePlayerDao.softDeleteById(playerId)

    suspend fun count(gameId: Long): Int = gamePlayerDao.countByGame(gameId)

    /**
     * Сброс очков: снимок в history + сброс к стартовому счёту, сохранённому
     * в самой игре, — одной транзакцией (SPEC 3.3).
     */
    suspend fun resetAll(gameId: Long) {
        val game = gameDao.getById(gameId) ?: return
        val players = gamePlayerDao.getActiveByGame(gameId)
        database.withTransaction {
            historyDao.insert(
                HistoryEntity(
                    gameId = gameId,
                    gameName = game.name,
                    finishedAt = System.currentTimeMillis(),
                    playersJson = HistoryJson.encodeToString(
                        ListSerializer(HistoryPlayer.serializer()),
                        players.toHistoryPlayers()
                    )
                )
            )
            gamePlayerDao.resetScores(gameId, game.initialScore)
        }
    }

    /**
     * Завершение игры: снимок текущих очков в историю и снятие активной
     * сессии одной транзакцией. Счета не меняются.
     */
    suspend fun finishSession(gameId: Long) {
        val game = gameDao.getById(gameId) ?: return
        val players = gamePlayerDao.getActiveByGame(gameId)
        val finishedAt = System.currentTimeMillis()
        database.withTransaction {
            historyDao.insert(
                HistoryEntity(
                    gameId = gameId,
                    gameName = game.name,
                    finishedAt = finishedAt,
                    playersJson = HistoryJson.encodeToString(
                        ListSerializer(HistoryPlayer.serializer()),
                        players.toHistoryPlayers()
                    )
                )
            )
            gameDao.finishSession(gameId)
        }
    }
}
