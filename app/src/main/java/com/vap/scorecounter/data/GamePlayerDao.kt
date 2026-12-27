package com.vap.scorecounter.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface GamePlayerDao {

    @Query("SELECT * FROM game_players WHERE gameId = :gameId")
    fun observeByGame(gameId: Long): Flow<List<GamePlayerEntity>>

    @Query("SELECT * FROM game_players WHERE gameId = :gameId")
    suspend fun getByGame(gameId: Long): List<GamePlayerEntity>

    @Query("SELECT * FROM game_players WHERE id = :playerId")
    suspend fun getById(playerId: Long): GamePlayerEntity?

    @Insert
    suspend fun insertAll(players: List<GamePlayerEntity>)

    @Query("UPDATE game_players SET score = :score WHERE id = :playerId")
    suspend fun updateScore(playerId: Long, score: Int)

    @Query("UPDATE game_players SET name = :name, colorHex = :colorHex, avatarResId = :avatarResId WHERE id = :playerId")
    suspend fun updatePlayer(playerId: Long, name: String, colorHex: String, avatarResId: Int)

    @Query("DELETE FROM game_players WHERE id = :playerId")
    suspend fun deleteById(playerId: Long)

    /** Сброс к [GamePlayerEntity.initialScore] каждого игрока (SPEC 3.3). */
    @Query("UPDATE game_players SET score = initialScore WHERE gameId = :gameId")
    suspend fun resetScores(gameId: Long)

    @Query("SELECT COUNT(*) FROM game_players WHERE gameId = :gameId")
    suspend fun countByGame(gameId: Long): Int
}
