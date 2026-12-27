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

    suspend fun addPlayers(gameId: Long, profiles: List<PlayerProfileEntity>, initialScore: Int) {
        gamePlayerDao.insertAll(
            profiles.map {
                GamePlayerEntity(
                    gameId = gameId,
                    profileId = it.id,
                    name = it.name,
                    colorHex = it.colorHex,
                    avatarResId = it.avatarResId,
                    score = initialScore,
                    initialScore = initialScore
                )
            }
        )
    }

    /**
     * Синхронизирует состав игры с выбранными профилями.
     * Новым игрокам ставится [initialScore], отсутствующие в выборе удаляются.
     */
    suspend fun syncPlayers(gameId: Long, profiles: List<PlayerProfileEntity>, initialScore: Int) {
        database.withTransaction {
            val existing = gamePlayerDao.getByGame(gameId)
            val wantedProfileIds = profiles.map { it.id }.toSet()
            existing
                .filter { it.profileId == null || it.profileId !in wantedProfileIds }
                .forEach { gamePlayerDao.deleteById(it.id) }

            val existingProfileIds = existing.mapNotNull { it.profileId }.toSet()
            val missing = profiles.filter { it.id !in existingProfileIds }
            if (missing.isNotEmpty()) addPlayers(gameId, missing, initialScore)
        }
    }

    suspend fun changeScore(playerId: Long, delta: Int) {
        val player = gamePlayerDao.getById(playerId) ?: return
        gamePlayerDao.updateScore(playerId, player.score + delta)
    }

    suspend fun setScore(playerId: Long, score: Int) = gamePlayerDao.updateScore(playerId, score)

    suspend fun updatePlayer(playerId: Long, name: String, colorHex: String, avatarResId: Int) =
        gamePlayerDao.updatePlayer(playerId, name, colorHex, avatarResId)

    suspend fun removePlayer(playerId: Long) = gamePlayerDao.deleteById(playerId)

    suspend fun count(gameId: Long): Int = gamePlayerDao.countByGame(gameId)

    /**
     * Сброс очков: снимок в history + сброс к initialScore — одной транзакцией (SPEC 3.3).
     */
    suspend fun resetAll(gameId: Long) {
        val game = gameDao.getById(gameId) ?: return
        val players = gamePlayerDao.getByGame(gameId)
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
            gamePlayerDao.resetScores(gameId)
        }
    }
}
