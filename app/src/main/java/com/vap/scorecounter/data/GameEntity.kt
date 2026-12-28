package com.vap.scorecounter.data

import androidx.room.Entity
import androidx.room.ColumnInfo
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "games")
data class GameEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long,
    val lastPlayedAt: Long,
    val startedAt: Long? = null,
    /** Стартовый счёт, сохранённый для этой игры при «Начать/Продолжить». */
    val initialScore: Int = 0,
    /**
     * Шаг изменения очков для этой игры. null — значение ещё не задавали,
     * используется общий шаг из настроек приложения.
     */
    val stepSize: Int? = null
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
    val name: String,
    val colorHex: String,
    val avatarResId: Int,
    val customAvatarUri: String? = null,
    val score: Int,
    val initialScore: Int,
    /** Участвует ли игрок в текущей партии. Выключенный остаётся в составе игры. */
    @ColumnInfo(defaultValue = "1")
    val isActive: Boolean = true,
    /** Удалён из состава игры; строка остаётся для истории и удаляется только вместе с игрой. */
    @ColumnInfo(defaultValue = "0")
    val isDeleted: Boolean = false
)

data class GameSummary(
    val id: Long,
    val name: String,
    val lastPlayedAt: Long,
    val playerCount: Int
)
