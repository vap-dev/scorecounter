package com.vap.scorecounter.data

import kotlinx.coroutines.flow.Flow

/** История завершённых игр (SPEC 3.3): снимок в playersJson при удалении игры. */
class HistoryRepository(private val historyDao: HistoryDao) {

    fun observeByGame(gameId: Long): Flow<List<HistoryEntity>> = historyDao.observeByGame(gameId)

    suspend fun snapshot(gameId: Long, gameName: String, players: List<GamePlayerEntity>): Long =
        historyDao.insert(
            HistoryEntity(
                gameId = gameId,
                gameName = gameName,
                finishedAt = System.currentTimeMillis(),
                playersJson = HistoryJson.encodeToString(
                    kotlinx.serialization.builtins.ListSerializer(HistoryPlayer.serializer()),
                    players.toHistoryPlayers()
                )
            )
        )

    suspend fun get(id: Long): HistoryEntity? = historyDao.getById(id)

    suspend fun delete(id: Long) = historyDao.deleteById(id)
}
