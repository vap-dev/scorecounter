package com.vap.scorecounter.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore

/** Единственный инстанс DataStore «settings» на всё приложение (SPEC 3.3). */
val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")
