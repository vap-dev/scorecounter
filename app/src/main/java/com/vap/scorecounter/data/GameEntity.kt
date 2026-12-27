package com.vap.scorecounter.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "games")
data class GameEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long,
    val lastPlayedAt: Long
)

@Entity(
    tableName = "game_players",
    foreignKeys = [
        ForeignKey(
            entity = GameEntity::class,
            parentColumns = ["id"],
            childColumns = ["gameId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("gameId")]
)
data class GamePlayerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val gameId: Long,
    val profileId: Long? = null,
    val name: String,
    val colorHex: String,
    val avatarResId: Int,
    val customAvatarUri: String? = null,
    val score: Int,
    val initialScore: Int
)

data class GameSummary(
    val id: Long,
    val name: String,
    val lastPlayedAt: Long,
    val playerCount: Int
)
