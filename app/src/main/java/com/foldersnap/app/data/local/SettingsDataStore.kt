package com.foldersnap.app.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.foldersnap.app.data.model.AppSettings
import com.foldersnap.app.data.model.SortOption
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

class SettingsDataStore(private val context: Context) {

    companion object {
        private val KEY_DEFAULT_CAMERA = stringPreferencesKey("default_camera")
        private val KEY_SHOW_GRID = booleanPreferencesKey("show_grid")
        private val KEY_SHUTTER_SOUND = booleanPreferencesKey("shutter_sound")
        private val KEY_GEOTAGGING = booleanPreferencesKey("geotagging")
        private val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        private val KEY_GRID_COLUMNS = intPreferencesKey("grid_columns")
        private val KEY_DEFAULT_SORT = stringPreferencesKey("default_sort")
        private val KEY_SHOW_FILENAME = booleanPreferencesKey("show_filename")
        private val KEY_DELETE_CONFIRM = booleanPreferencesKey("delete_confirm")
        private val KEY_HAPTIC_FEEDBACK = booleanPreferencesKey("haptic_feedback")
        private val KEY_CAMERA_RESOLUTION = stringPreferencesKey("camera_resolution")
        private val KEY_CAMERA_ASPECT_RATIO = stringPreferencesKey("camera_aspect_ratio")
    }

    val settingsFlow: Flow<AppSettings> = context.dataFlow()

    private fun Context.dataFlow(): Flow<AppSettings> = dataStore.data.map { preferences ->
        AppSettings(
            defaultCamera = preferences[KEY_DEFAULT_CAMERA] ?: "BACK",
            showGrid = preferences[KEY_SHOW_GRID] ?: false,
            shutterSound = preferences[KEY_SHUTTER_SOUND] ?: true,
            geotagging = preferences[KEY_GEOTAGGING] ?: false,
            themeMode = preferences[KEY_THEME_MODE] ?: "SYSTEM",
            gridColumns = preferences[KEY_GRID_COLUMNS] ?: 3,
            defaultSort = SortOption.valueOf(
                preferences[KEY_DEFAULT_SORT] ?: SortOption.DATE_NEWEST.name
            ),
            showFilename = preferences[KEY_SHOW_FILENAME] ?: false,
            deleteConfirmation = preferences[KEY_DELETE_CONFIRM] ?: true,
            hapticFeedback = preferences[KEY_HAPTIC_FEEDBACK] ?: true,
            cameraResolution = preferences[KEY_CAMERA_RESOLUTION] ?: "HIGH",
            cameraAspectRatio = preferences[KEY_CAMERA_ASPECT_RATIO] ?: "4_3"
        )
    }

    suspend fun updateDefaultCamera(camera: String) {
        context.dataStore.edit { preferences ->
            preferences[KEY_DEFAULT_CAMERA] = camera
        }
    }

    suspend fun updateShowGrid(show: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[KEY_SHOW_GRID] = show
        }
    }

    suspend fun updateShutterSound(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[KEY_SHUTTER_SOUND] = enabled
        }
    }

    suspend fun updateGeotagging(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[KEY_GEOTAGGING] = enabled
        }
    }

    suspend fun updateThemeMode(theme: String) {
        context.dataStore.edit { preferences ->
            preferences[KEY_THEME_MODE] = theme
        }
    }

    suspend fun updateGridColumns(cols: Int) {
        context.dataStore.edit { preferences ->
            preferences[KEY_GRID_COLUMNS] = cols
        }
    }

    suspend fun updateDefaultSort(sort: SortOption) {
        context.dataStore.edit { preferences ->
            preferences[KEY_DEFAULT_SORT] = sort.name
        }
    }

    suspend fun updateShowFilename(show: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[KEY_SHOW_FILENAME] = show
        }
    }

    suspend fun updateDeleteConfirmation(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[KEY_DELETE_CONFIRM] = enabled
        }
    }

    suspend fun updateHapticFeedback(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[KEY_HAPTIC_FEEDBACK] = enabled
        }
    }

    suspend fun updateCameraResolution(resolution: String) {
        context.dataStore.edit { preferences ->
            preferences[KEY_CAMERA_RESOLUTION] = resolution
        }
    }

    suspend fun updateCameraAspectRatio(ratio: String) {
        context.dataStore.edit { preferences ->
            preferences[KEY_CAMERA_ASPECT_RATIO] = ratio
        }
    }
}
