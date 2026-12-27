package com.vap.scorecounter.data

import androidx.room.Database
import androidx.room.RoomDatabase

/**
 * v2: добавлены player_profiles и history, у game_players — FK и индекс (SPEC 3.3).
 * Миграции нет: dev-приложение, старые базы пересоздаются (см. AppContainer).
 */
@Database(
    entities = [GameEntity::class, GamePlayerEntity::class, PlayerProfileEntity::class, HistoryEntity::class],
    version = 2,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun gameDao(): GameDao
    abstract fun gamePlayerDao(): GamePlayerDao
    abstract fun playerProfileDao(): PlayerProfileDao
    abstract fun historyDao(): HistoryDao
}