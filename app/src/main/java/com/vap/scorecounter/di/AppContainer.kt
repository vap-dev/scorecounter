package com.vap.scorecounter.di

import android.content.Context
import androidx.room.Room
import com.vap.scorecounter.data.AppDatabase
import com.vap.scorecounter.data.GamePlayerRepository
import com.vap.scorecounter.data.GameRepository
import com.vap.scorecounter.data.HistoryRepository
import com.vap.scorecounter.data.ProfileRepository
import com.vap.scorecounter.data.SettingsRepository
import com.vap.scorecounter.data.dataStore

class AppContainer(context: Context) {
    private val database: AppDatabase by lazy {
        Room.databaseBuilder(context, AppDatabase::class.java, "scorecounter.db")
            // v1 -> v2 без миграций: dev-приложение, база пересоздаётся.
            .fallbackToDestructiveMigration()
            .build()
    }

    val gameRepository: GameRepository by lazy {
        GameRepository(database.gameDao())
    }

    val profileRepository: ProfileRepository by lazy {
        ProfileRepository(database.playerProfileDao())
    }

    val gamePlayerRepository: GamePlayerRepository by lazy {
        GamePlayerRepository(database, database.gamePlayerDao(), database.historyDao(), database.gameDao())
    }

    val historyRepository: HistoryRepository by lazy {
        HistoryRepository(database.historyDao())
    }

    val settingsRepository: SettingsRepository by lazy {
        SettingsRepository(context.dataStore)
    }
}