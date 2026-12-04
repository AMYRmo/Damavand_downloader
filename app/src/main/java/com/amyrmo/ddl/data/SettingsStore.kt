package com.amyrmo.ddl.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.amyrmo.ddl.model.FormatChoice
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "ddl_settings")

/** Small user preferences, kept in DataStore. */
class SettingsStore(private val context: Context) {

    val defaultQuality: Flow<FormatChoice> = context.dataStore.data.map { prefs ->
        when (prefs[KEY_DEFAULT_QUALITY]) {
            "1080" -> FormatChoice.VideoHeight(1080)
            "720" -> FormatChoice.VideoHeight(720)
            "480" -> FormatChoice.VideoHeight(480)
            "360" -> FormatChoice.VideoHeight(360)
            "audio_mp3" -> FormatChoice.Audio("mp3")
            "audio_m4a" -> FormatChoice.Audio("m4a")
            else -> FormatChoice.Best()
        }
    }

    val audioOnlyDefault: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[KEY_AUDIO_ONLY] ?: false
    }

    suspend fun setDefaultQuality(choice: FormatChoice) {
        val value = when (choice) {
            is FormatChoice.Best -> "best"
            is FormatChoice.VideoHeight -> choice.height.toString()
            is FormatChoice.Audio -> "audio_${choice.audioFormat}"
        }
        context.dataStore.edit { it[KEY_DEFAULT_QUALITY] = value }
    }

    suspend fun setAudioOnlyDefault(enabled: Boolean) {
        context.dataStore.edit { it[KEY_AUDIO_ONLY] = enabled }
    }

    companion object {
        private val KEY_DEFAULT_QUALITY = stringPreferencesKey("default_quality")
        private val KEY_AUDIO_ONLY = booleanPreferencesKey("audio_only_default")
    }
}
