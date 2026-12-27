package com.vap.scorecounter.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PlayerProfileDao {

    @Query("SELECT * FROM player_profiles ORDER BY id")
    fun observeAll(): Flow<List<PlayerProfileEntity>>

    @Query("SELECT * FROM player_profiles WHERE id = :id")
    suspend fun getById(id: Long): PlayerProfileEntity?

    @Insert
    suspend fun insert(profile: PlayerProfileEntity): Long

    @Query("UPDATE player_profiles SET name = :name, colorHex = :colorHex, avatarResId = :avatarResId, customAvatarUri = :customAvatarUri WHERE id = :id")
    suspend fun update(id: Long, name: String, colorHex: String, avatarResId: Int, customAvatarUri: String?)

    @Query("DELETE FROM player_profiles WHERE id = :id")
    suspend fun deleteById(id: Long)
}
