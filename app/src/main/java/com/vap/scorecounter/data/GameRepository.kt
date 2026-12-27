package com.vap.scorecounter.data

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow

class GameRepository(
    private val database: AppDatabase,
    private val gameDao: GameDao,
    private val gamePlayerDao: GamePlayerDao
) {
    fun observeSummaries(): Flow<List<GameSummary>> = gameDao.observeSummaries()

    fun observeGames(): Flow<List<GameEntity>> = gameDao.observeAll()

    suspend fun createGame(name: String): Long = gameDao.insert(
        GameEntity(
            name = name,
            createdAt = System.currentTimeMillis(),
            lastPlayedAt = 0L
        )
    )

    /**
     * Старт новой сессии: сбрасываем счета к стартовому счёту и фиксируем
     * начало сессии одной транзакцией. История здесь не создаётся.
     */
    suspend fun startSession(gameId: Long, initialScore: Int, stepSize: Int) {
        val now = System.currentTimeMillis()
        database.withTransaction {
            gamePlayerDao.resetScores(gameId, initialScore)
            gameDao.startSession(gameId, now, initialScore, stepSize)
        }
    }

    /** Продолжение активной сессии: текущие счета не изменяются. */
    suspend fun continueSession(gameId: Long, initialScore: Int, stepSize: Int) =
        gameDao.continueSession(gameId, System.currentTimeMillis(), initialScore, stepSize)

    suspend fun getGame(id: Long): GameEntity? = gameDao.getById(id)

    /** Удаление игры: game_players и history удаляются CASCADE (SPEC 3.3). */
    suspend fun deleteGame(gameId: Long) = gameDao.deleteById(gameId)
}
