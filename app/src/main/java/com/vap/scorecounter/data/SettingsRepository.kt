package com.vap.scorecounter.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Настройки приложения в DataStore (SPEC 3.3): значения по умолчанию для
 * шага изменения очков и стартового счёта. Значения по умолчанию: 1 и 0.
 * Шаг конкретной игры хранится в GameEntity.stepSize; глобальный шаг
 * используется только для игр, у которых он ещё не сохранён.
 */
class SettingsRepository(private val dataStore: DataStore<Preferences>) {

    private companion object {
        val KEY_STEP_SIZE = intPreferencesKey("step_size")
        val KEY_INITIAL_SCORE = intPreferencesKey("initial_score")
        const val DEFAULT_STEP_SIZE = 1
        const val DEFAULT_INITIAL_SCORE = 0
    }

    val stepSize: Flow<Int> = dataStore.data.map { it[KEY_STEP_SIZE] ?: DEFAULT_STEP_SIZE }

    val initialScore: Flow<Int> = dataStore.data.map { it[KEY_INITIAL_SCORE] ?: DEFAULT_INITIAL_SCORE }

    suspend fun setStepSize(value: Int) {
        dataStore.edit { it[KEY_STEP_SIZE] = value }
    }

    suspend fun setInitialScore(value: Int) {
        dataStore.edit { it[KEY_INITIAL_SCORE] = value }
    }
}
