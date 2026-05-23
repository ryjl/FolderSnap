package com.foldersnap.app.ui.move

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.foldersnap.app.data.model.FolderNode
import com.foldersnap.app.data.repository.ProjectRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class MovePickerViewModel(
    application: Application,
    private val repository: ProjectRepository,
    val sourceItems: List<String>
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(MovePickerUiState())
    val uiState: StateFlow<MovePickerUiState> = _uiState.asStateFlow()

    init {
        loadFolderTree()
    }

    private fun loadFolderTree() {
        _uiState.update { it.copy(isLoading = true) }
        viewModelScope.launch {
            try {
                val rawTree = repository.getFolderTree()
                // Mark invalid targets to prevent loops
                val validatedTree = rawTree.map { node ->
                    val isInvalid = isInvalidTarget(node.relativePath)
                    node.copy(lastModified = if (isInvalid) 1L else 0L) // Reuse lastModified as invalid target flag for simplicity
                }
                _uiState.update { it.copy(isLoading = false, folders = validatedTree) }
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false, folders = emptyList()) }
            }
        }
    }

    /**
     * Target path is invalid if:
     * 1. It is the direct parent of the folder itself (moving to same directory is redundant)
     * 2. It is the folder itself
     * 3. It is a sub-folder of the folder being moved (prevents recursion cycle)
     */
    private fun isInvalidTarget(targetPath: String): Boolean {
        val cleanTarget = targetPath.trim('/')
        sourceItems.forEach { item ->
            if (!item.startsWith("content://")) {
                val cleanSource = item.trim('/')
                if (cleanTarget == cleanSource || cleanTarget.startsWith("$cleanSource/")) {
                    return true
                }
            }
        }
        return false
    }

    fun selectTargetFolder(path: String) {
        _uiState.update { it.copy(selectedTargetPath = path) }
    }

    fun createFolder(parentPath: String, name: String) {
        viewModelScope.launch {
            val success = repository.createFolder(parentPath, name)
            if (success) {
                loadFolderTree()
                // Auto select new folder
                selectTargetFolder(if (parentPath.isEmpty()) name else "$parentPath/$name")
            }
        }
    }

    fun executeMove(onComplete: (Boolean) -> Unit) {
        val target = _uiState.value.selectedTargetPath ?: return
        _uiState.update { it.copy(isMoving = true) }
        
        viewModelScope.launch {
            try {
                val success = repository.moveItems(sourceItems, target)
                _uiState.update { it.copy(isMoving = false) }
                onComplete(success)
            } catch (e: Exception) {
                _uiState.update { it.copy(isMoving = false) }
                onComplete(false)
            }
        }
    }
}

data class MovePickerUiState(
    val folders: List<FolderNode> = emptyList(),
    val isLoading: Boolean = true,
    val selectedTargetPath: String? = null,
    val isMoving: Boolean = false
)

class MovePickerViewModelFactory(
    private val application: Application,
    private val repository: ProjectRepository,
    private val sourceItems: List<String>
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        return MovePickerViewModel(application, repository, sourceItems) as T
    }
}
