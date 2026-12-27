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
               (SELECT COUNT(*) FROM game_players gp WHERE gp.gameId = g.id) AS playerCount
        FROM games g
        ORDER BY g.lastPlayedAt DESC
        """
    )
    fun observeSummaries(): Flow<List<GameSummary>>

    @Query("SELECT * FROM games ORDER BY lastPlayedAt DESC")
    fun observeAll(): Flow<List<GameEntity>>

    @Query("SELECT * FROM games WHERE id = :id")
    suspend fun getById(id: Long): GameEntity?

    @Insert
    suspend fun insert(game: GameEntity): Long

    @Query("UPDATE games SET lastPlayedAt = :ts WHERE id = :id")
    suspend fun updateLastPlayed(id: Long, ts: Long)

    @Query("UPDATE games SET startedAt = :ts, lastPlayedAt = :ts WHERE id = :id")
    suspend fun markStarted(id: Long, ts: Long)

    @Query("DELETE FROM games WHERE id = :id")
    suspend fun deleteById(id: Long)
}
