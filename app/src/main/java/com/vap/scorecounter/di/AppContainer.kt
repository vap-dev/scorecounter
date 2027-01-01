package com.vap.scorecounter.di

import android.content.Context
import androidx.room.Room
import com.vap.scorecounter.data.AppDatabase
import com.vap.scorecounter.data.AvatarRepository
import com.vap.scorecounter.data.GamePlayerRepository
import com.vap.scorecounter.data.GameRepository
import com.vap.scorecounter.data.HistoryRepository
import com.vap.scorecounter.data.SettingsRepository
import com.vap.scorecounter.data.backup.GamesBackupRepository
import com.vap.scorecounter.data.dataStore

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    private val database: AppDatabase by lazy {
        Room.databaseBuilder(appContext, AppDatabase::class.java, "scorecounter.db")
            .addMigrations(
                AppDatabase.MIGRATION_1_2,
                AppDatabase.MIGRATION_2_3,
                AppDatabase.MIGRATION_3_4,
                AppDatabase.MIGRATION_4_5,
                AppDatabase.MIGRATION_5_6,
                AppDatabase.MIGRATION_6_7
            )
            .build()
    }

    val gameRepository: GameRepository by lazy {
        GameRepository(database, database.gameDao(), database.gamePlayerDao())
    }

    val gamePlayerRepository: GamePlayerRepository by lazy {
        GamePlayerRepository(database, database.gamePlayerDao(), database.historyDao(), database.gameDao())
    }

    val historyRepository: HistoryRepository by lazy {
        HistoryRepository(database, database.historyDao())
    }

    val gamesBackupRepository: GamesBackupRepository by lazy {
        GamesBackupRepository(database)
    }

    val settingsRepository: SettingsRepository by lazy {
        SettingsRepository(appContext.dataStore)
    }

    val avatarRepository: AvatarRepository by lazy {
        AvatarRepository(appContext)
    }
}
