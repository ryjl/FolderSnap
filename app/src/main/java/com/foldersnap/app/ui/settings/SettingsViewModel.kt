package com.foldersnap.app.ui.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.foldersnap.app.data.local.SettingsDataStore
import com.foldersnap.app.data.model.AppSettings
import com.foldersnap.app.data.model.SortOption
import com.foldersnap.app.data.repository.ProjectRepository
import com.foldersnap.app.data.repository.MetadataRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class SettingsViewModel(
    application: Application,
    private val repository: ProjectRepository,
    private val settingsDataStore: SettingsDataStore,
    private val metadataRepository: MetadataRepository = MetadataRepository(
        com.foldersnap.app.data.local.AppDatabase.getInstance(application).metadataDao()
    )
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        // Collect live app settings
        viewModelScope.launch {
            settingsDataStore.settingsFlow.collect { settings ->
                _uiState.update { it.copy(settings = settings) }
            }
        }
        
        loadStorageStats()
    }

    fun loadStorageStats() {
        viewModelScope.launch {
            try {
                val stats = repository.getStorageStats()
                _uiState.update {
                    it.copy(
                        totalPhotosSize = stats.totalSize,
                        photosCount = stats.photoCount,
                        foldersCount = stats.folderCount,
                        baseStoragePath = stats.basePath
                    )
                }
            } catch (e: Exception) {
                // Ignore stats load error
            }
        }
    }

    fun updateDefaultCamera(camera: String) {
        viewModelScope.launch {
            settingsDataStore.updateDefaultCamera(camera)
        }
    }

    fun updateShowGrid(show: Boolean) {
        viewModelScope.launch {
            settingsDataStore.updateShowGrid(show)
        }
    }

    fun updateShutterSound(enabled: Boolean) {
        viewModelScope.launch {
            settingsDataStore.updateShutterSound(enabled)
        }
    }

    fun updateGeotagging(enabled: Boolean) {
        viewModelScope.launch {
            settingsDataStore.updateGeotagging(enabled)
        }
    }

    fun updateThemeMode(theme: String) {
        viewModelScope.launch {
            settingsDataStore.updateThemeMode(theme)
        }
    }

    fun updateGridColumns(cols: Int) {
        viewModelScope.launch {
            settingsDataStore.updateGridColumns(cols)
        }
    }

    fun updateDefaultSort(sort: SortOption) {
        viewModelScope.launch {
            settingsDataStore.updateDefaultSort(sort)
        }
    }

    fun updateShowFilename(show: Boolean) {
        viewModelScope.launch {
            settingsDataStore.updateShowFilename(show)
        }
    }

    fun updateDeleteConfirmation(enabled: Boolean) {
        viewModelScope.launch {
            settingsDataStore.updateDeleteConfirmation(enabled)
        }
    }

    fun updateHapticFeedback(enabled: Boolean) {
        viewModelScope.launch {
            settingsDataStore.updateHapticFeedback(enabled)
        }
    }

    fun updateCameraResolution(resolution: String) {
        viewModelScope.launch {
            settingsDataStore.updateCameraResolution(resolution)
        }
    }

    suspend fun exportMetadata(): String {
        return metadataRepository.exportToJson()
    }

    suspend fun importMetadata(json: String): Int {
        return metadataRepository.importFromJson(json)
    }
}

data class SettingsUiState(
    val settings: AppSettings = AppSettings(),
    val totalPhotosSize: Long = 0L,
    val photosCount: Int = 0,
    val foldersCount: Int = 0,
    val baseStoragePath: String = ""
)

class SettingsViewModelFactory(
    private val application: Application,
    private val repository: ProjectRepository,
    private val settingsDataStore: SettingsDataStore
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        return SettingsViewModel(application, repository, settingsDataStore) as T
    }
}
