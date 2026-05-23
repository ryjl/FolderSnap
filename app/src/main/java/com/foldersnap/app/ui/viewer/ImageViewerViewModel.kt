package com.foldersnap.app.ui.viewer

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.foldersnap.app.data.local.SettingsDataStore
import com.foldersnap.app.data.model.AppSettings
import com.foldersnap.app.data.model.PhotoItem
import com.foldersnap.app.data.model.PhotoMetadata
import com.foldersnap.app.data.repository.ProjectRepository
import com.foldersnap.app.data.repository.MetadataRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class ImageViewerViewModel(
    application: Application,
    private val repository: ProjectRepository,
    private val metadataRepository: MetadataRepository,
    private val settingsDataStore: SettingsDataStore,
    val folderRelativePath: String
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(ImageViewerUiState())
    val uiState: StateFlow<ImageViewerUiState> = _uiState.asStateFlow()

    init {
        // Collect settings
        viewModelScope.launch {
            settingsDataStore.settingsFlow.collect { settings ->
                _uiState.update { it.copy(settings = settings) }
            }
        }
        
        loadPhotos()
        loadAvailableTags()
    }

    private fun loadAvailableTags() {
        viewModelScope.launch {
            val tags = metadataRepository.getAllTags()
            _uiState.update { it.copy(availableTags = tags) }
        }
    }

    private fun loadPhotos() {
        _uiState.update { it.copy(isLoading = true) }
        viewModelScope.launch {
            try {
                val photos = repository.getPhotosInFolder(folderRelativePath)
                _uiState.update { it.copy(isLoading = false, photos = photos) }
                loadMetadataForPhotos(photos)
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false, photos = emptyList()) }
            }
        }
    }

    private fun loadMetadataForPhotos(photos: List<PhotoItem>) {
        viewModelScope.launch {
            val map = mutableMapOf<String, PhotoMetadata>()
            for (photo in photos) {
                val meta = metadataRepository.getMetadata(photo.displayName)
                if (meta != null) {
                    map[photo.displayName] = meta
                }
            }
            _uiState.update { it.copy(metadataMap = map) }
        }
    }

    fun savePhotoMetadata(metadata: PhotoMetadata) {
        viewModelScope.launch {
            metadataRepository.saveMetadata(metadata)
            _uiState.update { state ->
                val newMap = state.metadataMap.toMutableMap()
                newMap[metadata.displayName] = metadata
                state.copy(metadataMap = newMap)
            }
            loadAvailableTags()
        }
    }

    fun renamePhoto(photo: PhotoItem, newCustomName: String, onRenameResult: (Boolean, String?) -> Unit) {
        viewModelScope.launch {
            val success = repository.renamePhoto(photo, newCustomName)
            if (success) {
                val subPath = repository.getSubPathFromRelativePath(photo.relativePath)
                val prefix = com.foldersnap.app.util.FileUtils.generateFilePrefix(subPath)
                val extension = photo.displayName.substringAfterLast('.', "jpg")
                val newDisplayName = "${prefix}_${newCustomName.trim()}.${extension}"

                _uiState.update { state ->
                    val newList = state.photos.map { p ->
                        if (p.uri == photo.uri) {
                            p.copy(displayName = newDisplayName)
                        } else {
                            p
                        }
                    }
                    val newMap = state.metadataMap.toMutableMap()
                    val oldMeta = newMap.remove(photo.displayName)
                    if (oldMeta != null) {
                        newMap[newDisplayName] = oldMeta.copy(displayName = newDisplayName)
                    }
                    state.copy(photos = newList, metadataMap = newMap)
                }
                onRenameResult(true, newDisplayName)
            } else {
                onRenameResult(false, null)
            }
        }
    }

    fun deletePhoto(photo: PhotoItem, onDeleted: () -> Unit) {
        viewModelScope.launch {
            val success = repository.deletePhotos(listOf(photo.uri))
            if (success) {
                // Also clean up metadata from repository and local UI state
                metadataRepository.deleteMetadata(photo.displayName)
                _uiState.update { state ->
                    val newList = state.photos.toMutableList()
                    newList.remove(photo)
                    val newMap = state.metadataMap.toMutableMap()
                    newMap.remove(photo.displayName)
                    state.copy(photos = newList, metadataMap = newMap)
                }
                onDeleted()
                loadAvailableTags()
            }
        }
    }
}

data class ImageViewerUiState(
    val photos: List<PhotoItem> = emptyList(),
    val metadataMap: Map<String, PhotoMetadata> = emptyMap(),
    val isLoading: Boolean = true,
    val settings: AppSettings = AppSettings(),
    val availableTags: Set<String> = emptySet()
)

class ImageViewerViewModelFactory(
    private val application: Application,
    private val repository: ProjectRepository,
    private val metadataRepository: MetadataRepository,
    private val settingsDataStore: SettingsDataStore,
    private val folderRelativePath: String
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        return ImageViewerViewModel(
            application = application,
            repository = repository,
            metadataRepository = metadataRepository,
            settingsDataStore = settingsDataStore,
            folderRelativePath = folderRelativePath
        ) as T
    }
}
