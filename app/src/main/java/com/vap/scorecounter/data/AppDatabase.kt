package com.vap.scorecounter.data

import androidx.room.Database
import androidx.room.migration.Migration
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * v2: профили и история; v3: профили удалены, состав игроков только в game_players,
 * добавлен games.startedAt; v4: в game_players добавлен isActive (SPEC 2.2.2);
 * v5: в games добавлен initialScore — стартовый счёт конкретной игры для сброса.
 * v6: в games добавлен stepSize — шаг изменения очков конкретной игры.
 * Полная цепочка миграций 1→2→3→4→5→6 сохраняет данные установленных сборок.
 */
@Database(
    entities = [GameEntity::class, GamePlayerEntity::class, HistoryEntity::class],
    version = 6,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun gameDao(): GameDao
    abstract fun gamePlayerDao(): GamePlayerDao
    abstract fun historyDao(): HistoryDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `player_profiles` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`name` TEXT NOT NULL, " +
                        "`colorHex` TEXT NOT NULL, " +
                        "`avatarResId` INTEGER NOT NULL, " +
                        "`customAvatarUri` TEXT)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `history` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`gameId` INTEGER NOT NULL, " +
                        "`gameName` TEXT NOT NULL, " +
                        "`finishedAt` INTEGER NOT NULL, " +
                        "`playersJson` TEXT NOT NULL, " +
                        "FOREIGN KEY(`gameId`) REFERENCES `games`(`id`) " +
                        "ON UPDATE NO ACTION ON DELETE CASCADE )"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_history_gameId` " +
                        "ON `history` (`gameId`)"
                )
                db.execSQL(
                    "CREATE TABLE `game_players_new` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`gameId` INTEGER NOT NULL, " +
                        "`profileId` INTEGER, " +
                        "`name` TEXT NOT NULL, " +
                        "`colorHex` TEXT NOT NULL, " +
                        "`avatarResId` INTEGER NOT NULL, " +
                        "`customAvatarUri` TEXT, " +
                        "`score` INTEGER NOT NULL, " +
                        "`initialScore` INTEGER NOT NULL, " +
                        "FOREIGN KEY(`gameId`) REFERENCES `games`(`id`) " +
                        "ON UPDATE NO ACTION ON DELETE CASCADE )"
                )
                db.execSQL(
                    "INSERT INTO `game_players_new` " +
                        "(`id`, `gameId`, `profileId`, `name`, `colorHex`, `avatarResId`, " +
                        "`customAvatarUri`, `score`, `initialScore`) " +
                        "SELECT `id`, `gameId`, `profileId`, `name`, `colorHex`, `avatarResId`, " +
                        "`customAvatarUri`, `score`, `initialScore` FROM `game_players`"
                )
                db.execSQL("DROP TABLE `game_players`")
                db.execSQL("ALTER TABLE `game_players_new` RENAME TO `game_players`")
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_game_players_gameId` " +
                        "ON `game_players` (`gameId`)"
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `games` ADD COLUMN `startedAt` INTEGER")
                db.execSQL(
                    "CREATE TABLE `game_players_new` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`gameId` INTEGER NOT NULL, " +
                        "`name` TEXT NOT NULL, " +
                        "`colorHex` TEXT NOT NULL, " +
                        "`avatarResId` INTEGER NOT NULL, " +
                        "`customAvatarUri` TEXT, " +
                        "`score` INTEGER NOT NULL, " +
                        "`initialScore` INTEGER NOT NULL, " +
                        "FOREIGN KEY(`gameId`) REFERENCES `games`(`id`) " +
                        "ON UPDATE NO ACTION ON DELETE CASCADE )"
                )
                db.execSQL(
                    "INSERT INTO `game_players_new` " +
                        "(`id`, `gameId`, `name`, `colorHex`, `avatarResId`, " +
                        "`customAvatarUri`, `score`, `initialScore`) " +
                        "SELECT `id`, `gameId`, `name`, `colorHex`, `avatarResId`, " +
                        "`customAvatarUri`, `score`, `initialScore` FROM `game_players`"
                )
                db.execSQL("DROP TABLE `game_players`")
                db.execSQL("ALTER TABLE `game_players_new` RENAME TO `game_players`")
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_game_players_gameId` " +
                        "ON `game_players` (`gameId`)"
                )
                db.execSQL("DROP TABLE IF EXISTS `player_profiles`")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE game_players ADD COLUMN isActive INTEGER NOT NULL DEFAULT 1"
                )
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE games ADD COLUMN initialScore INTEGER NOT NULL DEFAULT 0"
                )
                // Для уже существующих игр берём стартовый счёт первого активного
                // игрока, а если активных нет — первого игрока в составе.
                db.execSQL(
                    "UPDATE games SET initialScore = COALESCE(" +
                        "(SELECT gp.initialScore FROM game_players gp " +
                        "WHERE gp.gameId = games.id AND gp.isActive = 1 " +
                        "ORDER BY gp.id LIMIT 1), " +
                        "(SELECT gp.initialScore FROM game_players gp " +
                        "WHERE gp.gameId = games.id ORDER BY gp.id LIMIT 1), " +
                        "0)"
                )
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // NULL означает «шаг ещё не сохранён» — для таких игр
                // продолжает действовать общий шаг из настроек приложения.
                db.execSQL("ALTER TABLE `games` ADD COLUMN `stepSize` INTEGER")
            }
        }
    }
}
