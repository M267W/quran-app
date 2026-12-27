package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.EqualizerPreset
import com.example.ui.i18n.StorageMode
import com.example.ui.i18n.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.tilawaDataStore: DataStore<Preferences> by preferencesDataStore(name = "tilawa_prefs")

data class UserSettings(
    val language: AppLanguage = AppLanguage.ARABIC,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val storageMode: StorageMode = StorageMode.INTERNAL,
    val safTreeUri: String? = null,
    val safFolderName: String? = null,
    val equalizerPreset: EqualizerPreset = EqualizerPreset.OFF
)

class UserPreferences(private val context: Context) {
    private object Keys {
        val LANGUAGE = stringPreferencesKey("language")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val STORAGE_MODE = stringPreferencesKey("storage_mode")
        val SAF_TREE_URI = stringPreferencesKey("saf_tree_uri")
        val SAF_FOLDER_NAME = stringPreferencesKey("saf_folder_name")
        val EQUALIZER_PRESET = stringPreferencesKey("equalizer_preset")
        val AUDIO_PURGE_V4_DONE = booleanPreferencesKey("audio_purge_v4_done")
        val MAHER_ARCHIVE_MIGRATION_DONE = booleanPreferencesKey("maher_archive_migration_v1_done")
    }

    val settings: Flow<UserSettings> = context.tilawaDataStore.data.map { prefs ->
        UserSettings(
            language = AppLanguage.fromCode(prefs[Keys.LANGUAGE]),
            themeMode = ThemeMode.fromCode(prefs[Keys.THEME_MODE]),
            storageMode = StorageMode.fromCode(prefs[Keys.STORAGE_MODE]),
            safTreeUri = prefs[Keys.SAF_TREE_URI],
            safFolderName = prefs[Keys.SAF_FOLDER_NAME],
            equalizerPreset = EqualizerPreset.fromCode(prefs[Keys.EQUALIZER_PRESET])
        )
    }

    suspend fun isAudioPurgeV4Done(): Boolean =
        context.tilawaDataStore.data.first()[Keys.AUDIO_PURGE_V4_DONE] == true

    suspend fun markAudioPurgeV4Done() {
        context.tilawaDataStore.edit { it[Keys.AUDIO_PURGE_V4_DONE] = true }
    }

    suspend fun isMaherArchiveMigrationDone(): Boolean =
        context.tilawaDataStore.data.first()[Keys.MAHER_ARCHIVE_MIGRATION_DONE] == true

    suspend fun markMaherArchiveMigrationDone() {
        context.tilawaDataStore.edit { it[Keys.MAHER_ARCHIVE_MIGRATION_DONE] = true }
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.tilawaDataStore.edit { it[Keys.LANGUAGE] = language.code }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.tilawaDataStore.edit { it[Keys.THEME_MODE] = mode.code }
    }

    suspend fun setStorageMode(mode: StorageMode) {
        context.tilawaDataStore.edit { it[Keys.STORAGE_MODE] = mode.code }
    }

    suspend fun setEqualizerPreset(preset: EqualizerPreset) {
        context.tilawaDataStore.edit { it[Keys.EQUALIZER_PRESET] = preset.code }
    }

    suspend fun setSafFolder(uri: String, displayName: String) {
        context.tilawaDataStore.edit {
            it[Keys.SAF_TREE_URI] = uri
            it[Keys.SAF_FOLDER_NAME] = displayName
            it[Keys.STORAGE_MODE] = StorageMode.SAF.code
        }
    }

    suspend fun clearSafFolder() {
        context.tilawaDataStore.edit {
            it.remove(Keys.SAF_TREE_URI)
            it.remove(Keys.SAF_FOLDER_NAME)
            it[Keys.STORAGE_MODE] = StorageMode.INTERNAL.code
        }
    }
}
