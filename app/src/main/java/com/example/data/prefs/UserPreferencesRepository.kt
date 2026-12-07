package com.example.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.OpenAiModelPreset
import com.example.data.model.ThemePreference
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.userPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "smart_conversations_prefs"
)

data class AppPreferences(
    val selectedModel: OpenAiModelPreset = OpenAiModelPreset.GPT_4O,
    val themePreference: ThemePreference = ThemePreference.SYSTEM,
    val autoReadResponses: Boolean = false
)

class UserPreferencesRepository(context: Context) {
    private val dataStore = context.applicationContext.userPreferencesDataStore

    val preferencesFlow: Flow<AppPreferences> = dataStore.data.map { prefs ->
        AppPreferences(
            selectedModel = OpenAiModelPreset.fromId(prefs[KEY_MODEL_ID]),
            themePreference = ThemePreference.fromStorage(prefs[KEY_THEME]),
            autoReadResponses = prefs[KEY_AUTO_READ] ?: false
        )
    }

    suspend fun setSelectedModel(preset: OpenAiModelPreset) {
        dataStore.edit { it[KEY_MODEL_ID] = preset.modelId }
    }

    suspend fun setThemePreference(theme: ThemePreference) {
        dataStore.edit { it[KEY_THEME] = theme.storageValue }
    }

    suspend fun setAutoReadResponses(enabled: Boolean) {
        dataStore.edit { it[KEY_AUTO_READ] = enabled }
    }

    private companion object {
        val KEY_MODEL_ID = stringPreferencesKey("selected_model_id")
        val KEY_THEME = stringPreferencesKey("theme_preference")
        val KEY_AUTO_READ = booleanPreferencesKey("auto_read_responses")
    }
}
