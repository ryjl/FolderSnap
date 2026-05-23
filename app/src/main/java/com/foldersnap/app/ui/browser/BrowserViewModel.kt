package com.foldersnap.app.ui.browser

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.foldersnap.app.data.local.SettingsDataStore
import com.foldersnap.app.data.model.AppSettings
import com.foldersnap.app.data.model.BrowserItem
import com.foldersnap.app.data.model.SortOption
import com.foldersnap.app.data.model.PhotoMetadata
import com.foldersnap.app.data.model.MetadataFilter
import com.foldersnap.app.data.repository.ProjectRepository
import com.foldersnap.app.data.repository.MetadataRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class BrowserViewModel(
    application: Application,
    private val repository: ProjectRepository,
    private val metadataRepository: MetadataRepository,
    private val settingsDataStore: SettingsDataStore,
    val relativePath: String
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(BrowserUiState())
    val uiState: StateFlow<BrowserUiState> = _uiState.asStateFlow()

    init {
        // Observe settings changes
        viewModelScope.launch {
            settingsDataStore.settingsFlow.collect { settings ->
                _uiState.update { it.copy(settings = settings) }
                refresh()
            }
        }
    }

    fun refresh() {
        _uiState.update { it.copy(isLoading = true) }
        viewModelScope.launch {
            try {
                val contents = repository.getContents(relativePath)
                
                // Load metadata for photos and available tags
                val photos = contents.filterIsInstance<BrowserItem.ImageItem>().map { it.photo }
                val metaMap = mutableMapOf<String, PhotoMetadata>()
                for (photo in photos) {
                    val meta = metadataRepository.getMetadata(photo.displayName)
                    if (meta != null) {
                        metaMap[photo.displayName] = meta
                    }
                }

                val availableTags = metadataRepository.getAllTags()

                // Apply active filtering if any
                var filteredContents = contents
                val activeFilter = _uiState.value.filter
                if (activeFilter.isActive) {
                    val matchingNames = metadataRepository.getFilteredDisplayNames(activeFilter)
                    if (matchingNames != null) {
                        filteredContents = contents.filter { item ->
                            when (item) {
                                is BrowserItem.FolderItem -> true
                                is BrowserItem.ImageItem -> matchingNames.contains(item.photo.displayName)
                            }
                        }
                    }
                }

                _uiState.update { 
                    it.copy(
                        availableTags = availableTags,
                        metadataMap = metaMap
                    )
                }
                
                sortAndEmit(filteredContents, _uiState.value.settings.defaultSort)
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false, items = emptyList()) }
            }
        }
    }

    fun updateFilter(filter: MetadataFilter) {
        _uiState.update { it.copy(filter = filter) }
        refresh()
    }

    fun clearFilter() {
        _uiState.update { it.copy(filter = MetadataFilter()) }
        refresh()
    }

    private fun sortAndEmit(contents: List<BrowserItem>, sort: SortOption) {
        val sorted = when (sort) {
            SortOption.NAME_ASC -> contents.sortedWith(compareBy({ it is BrowserItem.ImageItem }, { getItemName(it).lowercase() }))
            SortOption.NAME_DESC -> contents.sortedWith(compareBy<BrowserItem>({ it is BrowserItem.ImageItem }, { getItemName(it).lowercase() }).reversed())
            SortOption.DATE_NEWEST -> contents.sortedWith(compareBy({ it is BrowserItem.FolderItem }, { -getItemDate(it) }))
            SortOption.DATE_OLDEST -> contents.sortedWith(compareBy({ it is BrowserItem.FolderItem }, { getItemDate(it) }))
            SortOption.SIZE_LARGEST -> contents.sortedWith(compareBy({ it is BrowserItem.FolderItem }, { -getItemSize(it) }))
            SortOption.SIZE_SMALLEST -> contents.sortedWith(compareBy({ it is BrowserItem.FolderItem }, { getItemSize(it) }))
        }
        _uiState.update { it.copy(isLoading = false, items = sorted) }
    }

    private fun getItemName(item: BrowserItem): String = when (item) {
        is BrowserItem.FolderItem -> item.folder.name
        is BrowserItem.ImageItem -> item.photo.displayName
    }

    private fun getItemDate(item: BrowserItem): Long = when (item) {
        is BrowserItem.FolderItem -> 0L // Keep folders at top
        is BrowserItem.ImageItem -> item.photo.dateTaken
    }

    private fun getItemSize(item: BrowserItem): Long = when (item) {
        is BrowserItem.FolderItem -> 0L
        is BrowserItem.ImageItem -> item.photo.size
    }

    fun updateSortOption(sort: SortOption) {
        viewModelScope.launch {
            settingsDataStore.updateDefaultSort(sort)
        }
    }

    fun createFolder(name: String) {
        viewModelScope.launch {
            val success = repository.createFolder(relativePath, name)
            if (success) refresh()
        }
    }

    fun renameFolder(folderRelativePath: String, newName: String) {
        viewModelScope.launch {
            val success = repository.renameFolder(folderRelativePath, newName)
            if (success) refresh()
        }
    }

    fun deleteFolder(folderRelativePath: String) {
        viewModelScope.launch {
            val success = repository.deleteFolder(folderRelativePath)
            if (success) refresh()
        }
    }

    fun deleteSelectedItems() {
        val selected = _uiState.value.selectedItems
        if (selected.isEmpty()) return

        viewModelScope.launch {
            // Separate photos (URIs) from folders (relative paths)
            val uris = selected.filter { it.startsWith("content://") }.map { android.net.Uri.parse(it) }
            val folders = selected.filter { !it.startsWith("content://") }

            if (uris.isNotEmpty()) {
                repository.deletePhotos(uris)
            }
            folders.forEach { folderPath ->
                repository.deleteFolder(folderPath)
            }

            clearSelection()
            refresh()
        }
    }

    // Selection management
    fun toggleSelectItem(itemIdentifier: String) {
        _uiState.update { state ->
            val newSelected = state.selectedItems.toMutableSet()
            if (newSelected.contains(itemIdentifier)) {
                newSelected.remove(itemIdentifier)
            } else {
                newSelected.add(itemIdentifier)
            }
            state.copy(
                selectedItems = newSelected,
                isSelectionMode = newSelected.isNotEmpty()
            )
        }
    }

    fun clearSelection() {
        _uiState.update {
            it.copy(selectedItems = emptySet(), isSelectionMode = false)
        }
    }

    fun selectAll() {
        val allIdentifiers = _uiState.value.items.map { item ->
            when (item) {
                is BrowserItem.FolderItem -> item.folder.relativePath
                is BrowserItem.ImageItem -> item.photo.uri.toString()
            }
        }.toSet()
        _uiState.update {
            it.copy(selectedItems = allIdentifiers, isSelectionMode = true)
        }
    }
}

data class BrowserUiState(
    val items: List<BrowserItem> = emptyList(),
    val availableTags: Set<String> = emptySet(),
    val metadataMap: Map<String, PhotoMetadata> = emptyMap(),
    val filter: MetadataFilter = MetadataFilter(),
    val isLoading: Boolean = true,
    val isSelectionMode: Boolean = false,
    val selectedItems: Set<String> = emptySet(), // holds image uris or folder paths
    val settings: AppSettings = AppSettings()
)

class BrowserViewModelFactory(
    private val application: Application,
    private val repository: ProjectRepository,
    private val metadataRepository: MetadataRepository,
    private val settingsDataStore: SettingsDataStore,
    private val relativePath: String
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        return BrowserViewModel(
            application = application,
            repository = repository,
            metadataRepository = metadataRepository,
            settingsDataStore = settingsDataStore,
            relativePath = relativePath
        ) as T
    }
}
