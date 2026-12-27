package com.vap.scorecounter.data

import kotlinx.coroutines.flow.Flow

class GameRepository(private val gameDao: GameDao) {
    fun observeSummaries(): Flow<List<GameSummary>> = gameDao.observeSummaries()

    fun observeGames(): Flow<List<GameEntity>> = gameDao.observeAll()

    suspend fun createGame(name: String): Long = gameDao.insert(
        GameEntity(
            name = name,
            createdAt = System.currentTimeMillis(),
            lastPlayedAt = 0L
        )
    )

    suspend fun touchLastPlayed(gameId: Long) = gameDao.updateLastPlayed(gameId, System.currentTimeMillis())

    suspend fun markStarted(gameId: Long) = gameDao.markStarted(gameId, System.currentTimeMillis())

    suspend fun getGame(id: Long): GameEntity? = gameDao.getById(id)

    /** Удаление игры: game_players и history удаляются CASCADE (SPEC 3.3). */
    suspend fun deleteGame(gameId: Long) = gameDao.deleteById(gameId)
}
