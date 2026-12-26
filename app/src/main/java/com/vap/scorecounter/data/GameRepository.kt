package com.vap.scorecounter.data

import kotlinx.coroutines.flow.Flow

class GameRepository(private val gameDao: GameDao) {
    fun observeSummaries(): Flow<List<GameSummary>> = gameDao.observeSummaries()

    suspend fun createGame(name: String): Long = gameDao.insert(
        GameEntity(
            name = name,
            createdAt = System.currentTimeMillis(),
            lastPlayedAt = 0L
        )
    )
}
