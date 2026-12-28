package com.vap.scorecounter.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Игрок в записи истории. Для новых снимков хранятся только playerId и score;
 * имя, цвет и аватар подтягиваются из текущей строки game_players.
 * Поля профиля оставлены только для совместимости со старыми снимками.
 */
@Serializable
data class HistoryPlayer(
    val playerId: Long? = null,
    val name: String = "",
    val colorHex: String = "",
    val avatarResId: Int = 0,
    val score: Int
)

val HistoryJson = Json { ignoreUnknownKeys = true }

fun List<GamePlayerEntity>.toHistoryPlayers(): List<HistoryPlayer> =
    map { HistoryPlayer(playerId = it.id, score = it.score) }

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
