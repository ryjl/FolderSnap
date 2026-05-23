package com.foldersnap.app.ui.camera

import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.foldersnap.app.data.local.SettingsDataStore
import com.foldersnap.app.data.model.AppSettings
import com.foldersnap.app.data.repository.ImageSaver
import com.foldersnap.app.data.repository.ProjectRepository
import com.foldersnap.app.util.PermissionHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.Executor

class CameraViewModel(
    application: Application,
    private val repository: ProjectRepository,
    private val settingsDataStore: SettingsDataStore,
    val folderSubPath: String
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(CameraUiState())
    val uiState: StateFlow<CameraUiState> = _uiState.asStateFlow()

    private val imageSaver = ImageSaver(application, repository)

    init {
        // Collect settings
        viewModelScope.launch {
            settingsDataStore.settingsFlow.collect { settings ->
                _uiState.update { it.copy(settings = settings) }
            }
        }
    }

    /**
     * Executes photo capture and saves it into MediaStore under folderSubPath.
     */
    fun capturePhoto(
        imageCapture: androidx.camera.core.ImageCapture,
        executor: Executor,
        onSuccess: (Uri) -> Unit,
        onError: (Exception) -> Unit
    ) {
        val context = getApplication<Application>()
        val gpsLocation = if (_uiState.value.settings.geotagging) {
            getLastKnownLocation(context)
        } else null

        _uiState.update { it.copy(isCapturing = true) }

        imageSaver.savePhoto(
            imageCapture = imageCapture,
            folderSubPath = folderSubPath,
            executor = executor,
            gpsLocation = gpsLocation,
            callback = object : ImageSaver.Callback {
                override fun onSuccess(uri: Uri) {
                    _uiState.update { state ->
                        state.copy(
                            isCapturing = false,
                            sessionPhotoCount = state.sessionPhotoCount + 1,
                            lastPhotoUri = uri
                        )
                    }
                    onSuccess(uri)
                }

                override fun onError(exception: Exception) {
                    _uiState.update { it.copy(isCapturing = false) }
                    onError(exception)
                }
            }
        )
    }

    @SuppressLint("MissingPermission")
    private fun getLastKnownLocation(context: Context): Location? {
        if (!PermissionHelper.hasLocationPermission(context)) return null
        val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        return try {
            val providers = locationManager.getProviders(true)
            var bestLocation: Location? = null
            for (provider in providers) {
                val loc = locationManager.getLastKnownLocation(provider) ?: continue
                if (bestLocation == null || loc.accuracy < bestLocation.accuracy) {
                    bestLocation = loc
                }
            }
            bestLocation
        } catch (e: Exception) {
            null
        }
    }
}

data class CameraUiState(
    val sessionPhotoCount: Int = 0,
    val lastPhotoUri: Uri? = null,
    val isCapturing: Boolean = false,
    val settings: AppSettings = AppSettings()
)

class CameraViewModelFactory(
    private val application: Application,
    private val repository: ProjectRepository,
    private val settingsDataStore: SettingsDataStore,
    private val folderSubPath: String
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        return CameraViewModel(application, repository, settingsDataStore, folderSubPath) as T
    }
}
