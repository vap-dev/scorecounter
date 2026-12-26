package com.vap.scorecounter.di

import android.content.Context
import androidx.room.Room
import com.vap.scorecounter.data.AppDatabase
import com.vap.scorecounter.data.GameRepository

class AppContainer(context: Context) {
    private val database: AppDatabase by lazy {
        Room.databaseBuilder(context, AppDatabase::class.java, "scorecounter.db").build()
    }

    val gameRepository: GameRepository by lazy {
        GameRepository(database.gameDao())
    }
}
