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

    @Insert
    suspend fun insert(game: GameEntity): Long
}
