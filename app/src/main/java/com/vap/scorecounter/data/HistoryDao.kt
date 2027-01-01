package com.vap.scorecounter.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface HistoryDao {

    @Query("SELECT * FROM history WHERE gameId = :gameId ORDER BY finishedAt DESC")
    fun observeByGame(gameId: Long): Flow<List<HistoryEntity>>

    @Query("SELECT * FROM history WHERE gameId = :gameId ORDER BY finishedAt DESC")
    suspend fun getByGame(gameId: Long): List<HistoryEntity>

    @Query("SELECT * FROM history WHERE id = :id")
    suspend fun getById(id: Long): HistoryEntity?

    @Insert
    suspend fun insert(snapshot: HistoryEntity): Long

    @Query("DELETE FROM history WHERE id = :id")
    suspend fun deleteById(id: Long)
}
