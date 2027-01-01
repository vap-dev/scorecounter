package com.vap.scorecounter.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface GamePlayerDao {

    @Query("SELECT * FROM game_players WHERE gameId = :gameId AND isDeleted = 0")
    fun observeByGame(gameId: Long): Flow<List<GamePlayerEntity>>

    /** Для истории: удалённые игроки тоже нужны, чтобы подтянуть их профиль. */
    @Query("SELECT * FROM game_players WHERE gameId = :gameId")
    fun observeAllByGame(gameId: Long): Flow<List<GamePlayerEntity>>

    @Query("SELECT * FROM game_players WHERE gameId = :gameId AND isActive = 1 AND isDeleted = 0")
    fun observeActiveByGame(gameId: Long): Flow<List<GamePlayerEntity>>

    @Query("SELECT * FROM game_players WHERE gameId = :gameId AND isDeleted = 0")
    suspend fun getByGame(gameId: Long): List<GamePlayerEntity>

    @Query("SELECT * FROM game_players WHERE gameId = :gameId AND isActive = 1 AND isDeleted = 0")
    suspend fun getActiveByGame(gameId: Long): List<GamePlayerEntity>

    /** Для резервной копии: все строки состава, включая мягко удалённых игроков. */
    @Query("SELECT * FROM game_players WHERE gameId = :gameId ORDER BY id")
    suspend fun getAllByGame(gameId: Long): List<GamePlayerEntity>

    @Query("SELECT * FROM game_players WHERE id = :playerId")
    suspend fun getById(playerId: Long): GamePlayerEntity?

    @Insert
    suspend fun insert(player: GamePlayerEntity): Long

    @Query("UPDATE game_players SET score = :score WHERE id = :playerId")
    suspend fun updateScore(playerId: Long, score: Int)

    @Query("UPDATE game_players SET score = score + :delta WHERE id = :playerId")
    suspend fun addScore(playerId: Long, delta: Int)

    @Query(
        "UPDATE game_players SET name = :name, colorHex = :colorHex, " +
            "avatarResId = :avatarResId, customAvatarUri = :customAvatarUri " +
            "WHERE id = :playerId"
    )
    suspend fun updatePlayer(
        playerId: Long,
        name: String,
        colorHex: String,
        avatarResId: Int,
        customAvatarUri: String?
    )

    @Query("UPDATE game_players SET isActive = :isActive WHERE id = :playerId")
    suspend fun updateActive(playerId: Long, isActive: Boolean)

    /** Мягкое удаление: строка остаётся для истории и удаляется только с игрой. */
    @Query(
        "UPDATE game_players SET isDeleted = 1, isActive = 0 WHERE id = :playerId"
    )
    suspend fun softDeleteById(playerId: Long)

    /** Сброс к стартовому счёту, сохранённому в самой игре (SPEC 3.3). */
    @Query(
        "UPDATE game_players SET score = :initialScore, initialScore = :initialScore " +
            "WHERE gameId = :gameId AND isDeleted = 0"
    )
    suspend fun resetScores(gameId: Long, initialScore: Int)

    @Query("SELECT COUNT(*) FROM game_players WHERE gameId = :gameId AND isDeleted = 0")
    suspend fun countByGame(gameId: Long): Int
}
