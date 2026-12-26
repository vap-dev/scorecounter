package com.vap.scorecounter

import android.app.Application
import com.vap.scorecounter.di.AppContainer

class ScoreCounterApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
