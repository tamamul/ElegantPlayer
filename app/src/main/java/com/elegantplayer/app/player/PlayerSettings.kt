package com.elegantplayer.app.player

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first

private val Context.playerSettingsStore: DataStore<Preferences> by
    preferencesDataStore(name = "player_settings")

data class SavedPlayerSettings(
    val volumePercent: Int = 100,
    val eqEnabled: Boolean = true,
    val presetName: String = "Flat",
    val bandGains: Map<Int, Short> = emptyMap()
)

class PlayerSettings(context: Context) {
    private val store = context.applicationContext.playerSettingsStore

    suspend fun load(): SavedPlayerSettings {
        val preferences = store.data.first()
        val gains = preferences[BAND_GAINS].orEmpty()
            .split(',')
            .mapNotNull { entry ->
                val (frequency, gain) = entry.split(':', limit = 2).takeIf { it.size == 2 }
                    ?: return@mapNotNull null
                val frequencyHz = frequency.toIntOrNull() ?: return@mapNotNull null
                val gainMillibel = gain.toShortOrNull() ?: return@mapNotNull null
                frequencyHz to gainMillibel
            }
            .toMap()
        return SavedPlayerSettings(
            volumePercent = preferences[VOLUME_PERCENT]?.coerceIn(0, 100) ?: 100,
            eqEnabled = preferences[EQ_ENABLED] ?: true,
            presetName = preferences[PRESET_NAME] ?: "Flat",
            bandGains = gains
        )
    }

    suspend fun save(settings: SavedPlayerSettings) {
        store.edit { preferences ->
            preferences[VOLUME_PERCENT] = settings.volumePercent.coerceIn(0, 100)
            preferences[EQ_ENABLED] = settings.eqEnabled
            preferences[PRESET_NAME] = settings.presetName
            preferences[BAND_GAINS] = settings.bandGains.entries
                .sortedBy { it.key }
                .joinToString(",") { "${it.key}:${it.value}" }
        }
    }

    companion object {
        private val VOLUME_PERCENT = intPreferencesKey("volume_percent")
        private val EQ_ENABLED = booleanPreferencesKey("eq_enabled")
        private val PRESET_NAME = stringPreferencesKey("preset_name")
        private val BAND_GAINS = stringPreferencesKey("band_gains")
    }
}
