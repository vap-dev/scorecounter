package com.vap.scorecounter.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface GameDao {
    @Query(
        """
        SELECT g.id, g.name, g.lastPlayedAt,
               (SELECT COUNT(*) FROM game_players gp
                WHERE gp.gameId = g.id AND gp.isDeleted = 0) AS playerCount
        FROM games g
        ORDER BY g.lastPlayedAt DESC
        """
    )
    fun observeSummaries(): Flow<List<GameSummary>>

    @Query("SELECT * FROM games ORDER BY lastPlayedAt DESC")
    fun observeAll(): Flow<List<GameEntity>>

    @Query("SELECT * FROM games ORDER BY lastPlayedAt DESC")
    suspend fun getAll(): List<GameEntity>

    @Query("SELECT * FROM games WHERE id = :id")
    suspend fun getById(id: Long): GameEntity?

    @Insert
    suspend fun insert(game: GameEntity): Long

    /** Старт новой сессии: фиксирует начало, время и стартовый счёт игры. */
    @Query(
        "UPDATE games SET startedAt = :ts, " +
            "lastPlayedAt = :ts, initialScore = :initialScore, " +
            "stepSize = :stepSize WHERE id = :id"
    )
    suspend fun startSession(id: Long, ts: Long, initialScore: Int, stepSize: Int)

    /** Продолжение активной сессии: время и стартовый счёт, без перезапуска. */
    @Query(
        "UPDATE games SET lastPlayedAt = :ts, " +
            "initialScore = :initialScore, stepSize = :stepSize WHERE id = :id"
    )
    suspend fun continueSession(id: Long, ts: Long, initialScore: Int, stepSize: Int)

    /** Завершение сессии: после него setup снова показывает «Начать». */
    @Query("UPDATE games SET startedAt = NULL WHERE id = :id")
    suspend fun finishSession(id: Long)

    @Query("DELETE FROM games WHERE id = :id")
    suspend fun deleteById(id: Long)
}
