package com.vap.scorecounter.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Игрок в момент времени фиксирования истории (SPEC 1.5, 3.3). */
@Serializable
data class HistoryPlayer(
    val name: String,
    val colorHex: String,
    val avatarResId: Int,
    val score: Int
)

val HistoryJson = Json { ignoreUnknownKeys = true }

fun List<GamePlayerEntity>.toHistoryPlayers(): List<HistoryPlayer> =
    map { HistoryPlayer(name = it.name, colorHex = it.colorHex, avatarResId = it.avatarResId, score = it.score) }

/**
 * Снимок завершённой игры (SPEC 3.3): при удалении игры — CASCADE,
 * при удалении отдельной истории — только запись.
 */
@Entity(
    tableName = "history",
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
data class HistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val gameId: Long,
    val gameName: String,
    val finishedAt: Long,
    val playersJson: String
)
