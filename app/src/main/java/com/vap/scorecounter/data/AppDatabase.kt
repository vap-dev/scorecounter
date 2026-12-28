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
 * v7: в game_players добавлен isDeleted — мягкое удаление игрока; история
 * привязывается к игроку по playerId.
 * Полная цепочка миграций 1→2→3→4→5→6→7 сохраняет данные установленных сборок.
 */
@Database(
    entities = [GameEntity::class, GamePlayerEntity::class, HistoryEntity::class],
    version = 7,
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

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `game_players` ADD COLUMN `isDeleted` INTEGER NOT NULL DEFAULT 0"
                )
                backfillHistoryPlayerIds(db)
            }
        }

        /**
         * Старые снимки истории не содержали playerId. Привязываем их к игрокам
         * по игре и имени, если совпадение однозначно; для привязанных записей
         * удаляем дублирующие поля профиля, оставляя в JSON только playerId и счёт.
         */
        private fun backfillHistoryPlayerIds(db: SupportSQLiteDatabase) {
            data class LegacyHistoryRow(
                val historyId: Long,
                val gameId: Long,
                val playersJson: String
            )

            val rows = mutableListOf<LegacyHistoryRow>()
            db.query("SELECT `id`, `gameId`, `playersJson` FROM `history`").use { cursor ->
                while (cursor.moveToNext()) {
                    rows += LegacyHistoryRow(
                        historyId = cursor.getLong(0),
                        gameId = cursor.getLong(1),
                        playersJson = cursor.getString(2)
                    )
                }
            }

            val updates = mutableListOf<Pair<Long, String>>()
            rows.forEach { row ->
                val players = runCatching {
                    HistoryJson.decodeFromString(
                        kotlinx.serialization.builtins.ListSerializer(HistoryPlayer.serializer()),
                        row.playersJson
                    )
                }.getOrNull() ?: return@forEach

                val currentPlayers = mutableListOf<GamePlayerEntity>()
                db.query(
                    "SELECT `id`, `gameId`, `name`, `colorHex`, `avatarResId`, " +
                        "`customAvatarUri`, `score`, `initialScore`, `isActive`, `isDeleted` " +
                        "FROM `game_players` WHERE `gameId` = ?",
                    arrayOf(row.gameId)
                ).use { playerCursor ->
                    while (playerCursor.moveToNext()) {
                        currentPlayers += GamePlayerEntity(
                            id = playerCursor.getLong(0),
                            gameId = playerCursor.getLong(1),
                            name = playerCursor.getString(2),
                            colorHex = playerCursor.getString(3),
                            avatarResId = playerCursor.getInt(4),
                            customAvatarUri = if (playerCursor.isNull(5)) null else playerCursor.getString(5),
                            score = playerCursor.getInt(6),
                            initialScore = playerCursor.getInt(7),
                            isActive = playerCursor.getInt(8) != 0,
                            isDeleted = playerCursor.getInt(9) != 0
                        )
                    }
                }

                val resolved = players.map { historyPlayer ->
                    if (historyPlayer.playerId != null) {
                        historyPlayer
                    } else {
                        val byName = currentPlayers.filter { it.name == historyPlayer.name }
                        val match = when {
                            byName.size == 1 -> byName.single()
                            byName.size > 1 -> byName.singleOrNull {
                                it.colorHex == historyPlayer.colorHex &&
                                    it.avatarResId == historyPlayer.avatarResId
                            }
                            else -> null
                        }
                        if (match != null) {
                            HistoryPlayer(playerId = match.id, score = historyPlayer.score)
                        } else {
                            historyPlayer
                        }
                    }
                }

                if (resolved != players) {
                    updates += row.historyId to HistoryJson.encodeToString(
                        kotlinx.serialization.builtins.ListSerializer(HistoryPlayer.serializer()),
                        resolved
                    )
                }
            }

            updates.forEach { (historyId, json) ->
                db.execSQL(
                    "UPDATE `history` SET `playersJson` = ? WHERE `id` = ?",
                    arrayOf(json, historyId)
                )
            }
        }
    }
}
